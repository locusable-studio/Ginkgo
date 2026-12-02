package com.locusable.ginkgo.shelf

import android.os.Environment
import android.os.Handler
import android.os.Looper
import com.locusable.ginkgo.settings.InkPreferences
import com.locusable.ginkgo.settings.ShelfSources
import com.locusable.ginkgo.shelf.local.DuokanBookLink
import com.locusable.ginkgo.shelf.local.FolderAccess
import com.locusable.ginkgo.shelf.local.FolderItem
import com.locusable.ginkgo.shelf.local.FolderLocation
import com.locusable.ginkgo.shelf.weread.WeReadEntry
import com.locusable.ginkgo.shelf.weread.WeReadOpenHistory
import com.locusable.ginkgo.shelf.weread.WeReadShelf
import com.locusable.ginkgo.shelf.weread.WeReadSnapshot
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.util.concurrent.Future

internal data class HomeReadingModel(val featured: ShelfEntry?, val calendar: ReadingCalendar)
internal data class HomeReadingSource<T>(val books: List<T>, val opened: Map<String, Long>, val dailyCounts: List<Int>?)
internal data class DayBook(val title: String, val entry: ShelfEntry?)
internal data class DayBooks(val books: List<DayBook?>, val recordedCount: Int)

internal fun CalendarDay.details(entryFor: (BookOwner, CalendarBook) -> ShelfEntry?) = DayBooks(books.map { (owner, book) ->
    val entry = entryFor(owner, book)
    (book.title ?: entry?.displayTitle)?.let { DayBook(it, entry) }
}, recordedCount)

internal fun onlineCalendarChanges(books: List<CalendarBook>, shelf: WeReadShelf?): List<CalendarBook> {
    if (shelf == null || books.isEmpty()) return emptyList()
    val entries = shelf.books.associateBy { it.id }
    return books.mapNotNull { book ->
        val entry = entries[book.id]
        book.copy(title = book.title ?: entry?.name, visible = entry != null).takeUnless { it == book }
    }
}

private fun FolderLocation.item(file: File) = FolderItem(this, false, file.lastModified(), file.length())

private data class FileStamp(val size: Long, val modified: Long, val id: String)

/** Accessed only by the calendar worker. Keep good fingerprints, never transient read failures. */
internal class LocalBookIds(private val readId: (File) -> String? = DuokanBookLink::idFor) {
    private val cache = object : LinkedHashMap<String, FileStamp>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FileStamp>?) = size > 512
    }
    fun id(file: File): String? {
        val size = file.length()
        val modified = file.lastModified()
        cache.get(file.path)?.takeIf { it.size == size && it.modified == modified }?.let { return it.id }
        return readId(file)?.also { cache.put(file.path, FileStamp(size, modified, it)) }
    }
    fun forget(path: String) { cache.remove(path) }
}

internal fun localCalendarChanges(
    books: List<CalendarBook>, openedPaths: Set<String>, bookFile: (FolderLocation) -> File? = FolderAccess::book,
    readId: (File) -> String? = DuokanBookLink::idFor, forget: (String) -> Unit = {},
): List<CalendarBook> {
    val ids = books.mapTo(HashSet()) { it.id }
    val paths = books.mapNotNullTo(linkedSetOf()) { it.path }
    // Only old records without an ID-to-path association need the other previously opened files.
    if (books.any { it.path == null }) paths += openedPaths
    val entries = mutableMapOf<String, ShelfEntry.Local>()
    val checked = mutableSetOf<String>()
    for (path in paths) {
        if (Thread.currentThread().isInterrupted) return emptyList()
        val location = FolderLocation(path, File(path).name)
        val file = bookFile(location)
        if (file == null) {
            // Unlike !exists, notExists is false if the filesystem cannot determine existence.
            forget(path)
            if (Files.notExists(File(path).toPath())) checked += path
        } else {
            val id = readId(file) ?: continue // Unreadable or changing; not proof of absence.
            checked += path
            if (id in ids) entries[id] = ShelfEntry.Local(location.item(file))
        }
    }
    val allChecked = paths.isNotEmpty() && checked.size == paths.size
    return books.mapNotNull { book ->
        val entry = entries[book.id]
        when {
            entry != null -> book.copy(visible = true, path = entry.id, title = book.title ?: entry.displayTitle)
            book.path?.let { it in checked } ?: allChecked -> book.copy(visible = false)
            else -> book
        }.takeUnless { it == book }
    }
}

internal fun homeReadingModel(
    today: LocalDate,
    sources: ShelfSources,
    hidden: HiddenBooks,
    local: () -> HomeReadingSource<FolderItem>,
    weRead: () -> HomeReadingSource<WeReadEntry.Book>,
): HomeReadingModel {
    val duokan = if (sources.local) local() else null
    val online = if (sources.weRead) weRead() else null
    val featured = mostRecentShelfBook(duokan?.books.orEmpty(), online?.books.orEmpty(),
        duokan?.opened.orEmpty(), online?.opened.orEmpty(), hidden)
    val counts = List(today.readingWindowDays()) { day ->
        (duokan?.dailyCounts?.getOrNull(day) ?: 0) + (online?.dailyCounts?.getOrNull(day) ?: 0)
    }
    return HomeReadingModel(featured, ReadingCalendar(today, counts))
}

private fun storageMounted() = Environment.getExternalStorageState().let {
    it == Environment.MEDIA_MOUNTED || it == Environment.MEDIA_MOUNTED_READ_ONLY
}

/** Activity-scoped view of the shared calendar. File checks and all SQLite access run on its serial worker. */
internal class HomeReading(private val prefs: InkPreferences, private val history: WeReadOpenHistory) {
    private val main = Handler(Looper.getMainLooper())
    private val localIds = LocalBookIds()
    private var localBooks = emptyList<FolderItem>()
    private var loadedDay: LocalDate? = null
    private var localCounts: List<Int>? = null
    private var onlineCounts: List<Int>? = null
    private var loadedAccount: String? = null
    private var generation = 0
    private var load: Future<*>? = null

    fun model(snapshot: WeReadSnapshot, canReadLocal: Boolean): HomeReadingModel {
        val today = LocalDate.now()
        val account = snapshot.account
        return homeReadingModel(today, prefs.shelfSources, prefs.hiddenBooks(account),
            local = {
                HomeReadingSource(if (canReadLocal) localBooks else emptyList(),
                    if (canReadLocal) prefs.folderOpenTimes() else emptyMap(), localCounts.takeIf { loadedDay == today })
            },
            weRead = {
                HomeReadingSource(snapshot.shelf?.books.orEmpty(), history.times(account),
                    onlineCounts.takeIf { loadedDay == today && loadedAccount == account })
            },
        )
    }

    fun booksOnDay(date: LocalDate, snapshot: WeReadSnapshot, sources: ShelfSources, canReadLocal: Boolean, ready: (DayBooks?) -> Unit): Future<*> =
        prefs.calendar.submit(onFailure = { main.post { ready(null) } }) { db ->
            val day = db.day(date, sources, snapshot.account)
            val onlineIds = day.books.mapNotNullTo(HashSet()) { (owner, book) -> book.id.takeIf { owner != BookOwner.local } }
            val entries = snapshot.shelf?.books.orEmpty().asSequence().filter { it.id in onlineIds }.associateBy { it.id }
            val details = day.details { owner, book ->
                if (owner != BookOwner.local) entries[book.id]?.let(ShelfEntry::Online)
                else book.path?.takeIf { canReadLocal }?.let { path ->
                    val location = FolderLocation(path, File(path).name)
                    // A replacement between refresh and tap must not supply the original book's cover.
                    FolderAccess.book(location)?.takeIf { localIds.id(it) == book.id }?.let { ShelfEntry.Local(location.item(it)) }
                }
            }
            main.post { ready(details) }
        }

    fun reload(snapshot: WeReadSnapshot, canReadLocal: () -> Boolean, changed: () -> Unit) {
        load?.cancel(true)
        val request = ++generation
        val sources = prefs.shelfSources
        val today = LocalDate.now()
        val first = today.readingWindowStart().toEpochDay()
        load = prefs.calendar.submit { db ->
            val opened = if (sources.local && canReadLocal() && storageMounted()) prefs.folderOpenTimes() else emptyMap()
            val books = FolderAccess.recentBooks(opened - prefs.hiddenBooks(null).local, limit = 1)
            val local = if (sources.local) {
                if (canReadLocal() && storageMounted()) {
                    val changes = localCalendarChanges(db.books(BookOwner.local, first), opened.keys,
                        readId = localIds::id, forget = localIds::forget)
                    if (!Thread.currentThread().isInterrupted && canReadLocal() && storageMounted()) db.updateBooks(BookOwner.local, changes)
                }
                db.counts(BookOwner.local, today)
            } else null
            if (Thread.currentThread().isInterrupted) return@submit
            val online = snapshot.account?.takeIf { sources.weRead }?.let(BookOwner::weRead)?.let { owner ->
                snapshot.shelf?.let { db.updateBooks(owner, onlineCalendarChanges(db.books(owner, first), it)) }
                db.counts(owner, today)
            }
            main.post {
                if (request != generation || prefs.shelfSources != sources) return@post
                localBooks = books
                loadedDay = today
                loadedAccount = snapshot.account
                localCounts = local
                onlineCounts = online
                changed()
            }
        }
    }

    fun cancelLoad() {
        generation++
        load?.cancel(true)
        main.removeCallbacksAndMessages(null)
    }
}
