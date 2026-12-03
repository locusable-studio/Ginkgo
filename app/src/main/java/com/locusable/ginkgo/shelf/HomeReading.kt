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

internal fun WeReadSnapshot.matchesDayRequest(current: WeReadSnapshot, sources: ShelfSources, currentSources: ShelfSources) =
    sources == currentSources && account == current.account && (!sources.weRead || shelf === current.shelf)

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

private data class FileStamp(val attributes: Map<String, Any>, val id: String)

/** Size and mtime alone cannot distinguish an in-place replacement with preserved timestamps. */
internal class LocalBookIds(private val readId: (File) -> String? = DuokanBookLink::idFor) {
    private val cache = object : LinkedHashMap<String, FileStamp>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FileStamp>?) = size > 512
    }
    fun id(file: File): String? {
        val attributes = try {
            Files.readAttributes(file.toPath(), "unix:dev,ino,ctime,size,lastModifiedTime").takeIf { attrs ->
                val ctime = attrs["ctime"] as? java.nio.file.attribute.FileTime
                ctime != null && ctime.toInstant().nano != 0
            }
        } catch (_: java.io.IOException) { null } catch (_: UnsupportedOperationException) { null }
        catch (_: IllegalArgumentException) { null } catch (_: SecurityException) { null }
        if (attributes != null) cache[file.path]?.takeIf { it.attributes == attributes }?.let { return it.id }
        return readId(file)?.also { if (attributes != null) cache[file.path] = FileStamp(attributes, it) }
    }
}

internal data class LocalOpen(val book: CalendarBook, val at: Long)
internal data class LocalReadingResult(val changes: List<CalendarBook>, val recent: Pair<FolderItem, Long>?)

internal fun resolveLocalReading(
    opens: List<LocalOpen>, hidden: Set<String>, bookFile: (FolderLocation) -> File?, readId: (File) -> String?,
    visitBooks: ((File, Long) -> Boolean) -> Boolean,
): LocalReadingResult {
    val missing = opens.mapTo(HashSet()) { it.book.id }
    val found = mutableMapOf<String, FolderItem>()
    val checked = mutableSetOf<String>()
    var complete = true
    fun inspect(file: File, size: Long) {
        if (!checked.add(file.path) || size !in DuokanBookLink.supportedSizes) return
        val id = readId(file)
        if (id == null || size != file.length()) complete = false
        else if (missing.remove(id)) found[id] = FolderItem(FolderLocation(file.path, file.name), false, file.lastModified(), size, id)
    }
    for ((book) in opens) {
        if (Thread.currentThread().isInterrupted) return LocalReadingResult(emptyList(), null)
        val path = book.path ?: continue
        if (path !in checked) bookFile(FolderLocation(path, File(path).name))?.let { inspect(it, it.length()) }
    }
    if (missing.isNotEmpty()) {
        // Duokan's ID includes the file length, so only same-size candidates need fingerprinting.
        val sizes = opens.filter { it.book.id in missing }.mapTo(HashSet()) { it.book.size }
        val finished = visitBooks { file, size ->
            if (null in sizes || size in sizes) inspect(file, size)
            missing.isNotEmpty()
        }
        complete = complete && finished
    }
    if (Thread.currentThread().isInterrupted) return LocalReadingResult(emptyList(), null)
    var recent: Pair<FolderItem, Long>? = null
    val changes = opens.mapNotNull { (book, at) ->
        val item = found[book.id]
        if (item == null) return@mapNotNull if (complete && book.visible) book.copy(visible = false) else null
        val previous = recent
        if (item.location.id !in hidden && at > 0 && (previous == null || at > previous.second ||
                (at == previous.second && item.location.id < previous.first.location.id))) recent = item to at
        book.copy(visible = true, path = item.location.id, title = book.title ?: ShelfEntry.Local(item).displayTitle, size = item.size).takeUnless { it == book }
    }
    return LocalReadingResult(changes, recent)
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
    private var localRecent: Pair<FolderItem, Long>? = null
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
                val recent = localRecent.takeIf { canReadLocal }
                HomeReadingSource(listOfNotNull(recent?.first), recent?.let { mapOf(it.first.location.id to it.second) }.orEmpty(),
                    localCounts.takeIf { loadedDay == today })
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
            var recent: Pair<FolderItem, Long>? = null
            val local = if (sources.local) {
                if (canReadLocal() && storageMounted()) {
                    val result = resolveLocalReading(db.localOpens(), prefs.hiddenBooks(null).local,
                        FolderAccess::book, localIds::id, FolderAccess::visitBooks)
                    if (!Thread.currentThread().isInterrupted && canReadLocal() && storageMounted()) {
                        db.updateBooks(BookOwner.local, result.changes)
                        recent = result.recent
                    }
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
                localRecent = recent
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
