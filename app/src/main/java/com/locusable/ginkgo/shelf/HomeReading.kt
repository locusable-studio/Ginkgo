package com.locusable.ginkgo.shelf

import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.locusable.ginkgo.settings.InkPreferences
import com.locusable.ginkgo.settings.ShelfSources
import com.locusable.ginkgo.shelf.local.BookFileStamp
import com.locusable.ginkgo.shelf.local.DuokanBookLink
import com.locusable.ginkgo.shelf.local.FolderAccess
import com.locusable.ginkgo.shelf.local.FolderItem
import com.locusable.ginkgo.shelf.local.FolderLocation
import com.locusable.ginkgo.shelf.local.bookStamp
import com.locusable.ginkgo.shelf.weread.WeReadEntry
import com.locusable.ginkgo.shelf.weread.WeReadOpenHistory
import com.locusable.ginkgo.shelf.weread.WeReadShelf
import com.locusable.ginkgo.shelf.weread.WeReadSnapshot
import java.io.File
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.Future

internal data class HomeReadingModel(val featured: ShelfEntry?, val calendar: ReadingCalendar)
internal data class HomeReadingSource<T>(val books: List<T>, val opened: Map<String, Long>, val dailyCounts: List<Int>?)
internal data class DayBook(val title: String, val entry: ShelfEntry?)
// The dialog can outlive a shelf sync. Resolve by identity, never by the displayed historical title.
internal fun DayBook.openTarget(account: String?, current: WeReadSnapshot, sources: ShelfSources): ShelfEntry? = when (val book = entry) {
    is ShelfEntry.Local -> book.takeIf { sources.local }
    is ShelfEntry.Online -> if (sources.weRead && account != null && current.account == account) {
        current.shelf?.booksById?.get(book.id)?.let(ShelfEntry::Online)
    } else null
    null -> null
}

internal data class DayBooks(val books: List<DayBook?>, val recordedCount: Int)

internal fun WeReadSnapshot.matchesDayRequest(current: WeReadSnapshot, sources: ShelfSources, currentSources: ShelfSources) =
    sources == currentSources && account == current.account && (!sources.weRead || shelf === current.shelf)

internal fun CalendarDay.details(entryFor: (BookOwner, CalendarBook) -> ShelfEntry?): DayBooks? {
    val resolved = books.map { (owner, book) ->
        if (Thread.currentThread().isInterrupted) return null
        val entry = entryFor(owner, book)
        (book.title ?: entry?.displayTitle)?.let { DayBook(it, entry) }
    }
    return if (Thread.currentThread().isInterrupted) null else DayBooks(resolved, recordedCount)
}

internal fun onlineCalendarChanges(books: List<CalendarBook>, shelf: WeReadShelf?): List<CalendarBook> {
    if (shelf == null || books.isEmpty()) return emptyList()
    return books.mapNotNull { book ->
        val entry = shelf.booksById[book.id]
        book.copy(title = book.title ?: entry?.name, visible = entry != null).takeUnless { it == book }
    }
}

private fun FolderLocation.item(file: File) = FolderItem(this, false, file.lastModified(), file.length())

private data class CachedBookId(val stamp: BookFileStamp, val id: String)

/** Size and mtime alone cannot distinguish an in-place replacement with preserved timestamps. */
internal class LocalBookIds(private val readId: (File) -> String? = DuokanBookLink::idFor) {
    private val cache = object : LinkedHashMap<String, CachedBookId>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedBookId>?) = size > 512
    }
    fun id(file: File): String? {
        val stamp = file.bookStamp()?.takeIf { it.changed.toInstant().nano != 0 }
        if (stamp != null) cache[file.path]?.takeIf { it.stamp == stamp }?.let { return it.id }
        return readId(file)?.also { if (stamp != null) cache[file.path] = CachedBookId(stamp, it) }
    }
}

internal data class LocalOpen(val book: CalendarBook, val at: Long)
internal data class LocalReadingRecords(val opens: List<LocalOpen>, val legacy: Map<String, Long>)
internal data class LegacyRecencyAdoption(val opens: List<LocalOpen>, val processed: Set<String>)
internal data class LocalReadingResult(
    val changes: List<CalendarBook>, val verified: Map<FolderItem, Long>, val absent: Set<String>,
)
internal data class LocalShelfReading(
    val books: List<FolderItem> = emptyList(), val opened: Map<String, Long> = emptyMap(), val directories: Map<String, Long> = emptyMap(),
)

internal fun adoptLegacyLocalOpens(
    records: LocalReadingRecords, bookFile: (FolderLocation) -> File?, readId: (File) -> String?,
    retryMissing: (FolderLocation) -> Boolean,
): LegacyRecencyAdoption {
    val known = records.opens.mapTo(HashSet()) { it.book.id }
    val processed = mutableSetOf<String>()
    val opens = mutableListOf<LocalOpen>()
    for ((path, at) in records.legacy.entries.sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })) {
        if (Thread.currentThread().isInterrupted) break
        val location = FolderLocation(path, File(path).name)
        val file = bookFile(location)
        if (file == null) {
            if (!retryMissing(location)) processed += path
            continue
        }
        val size = file.length()
        if (size > DuokanBookLink.supportedSizes.last) {
            processed += path
            continue
        }
        val id = readId(file)?.takeIf { size == file.length() } ?: continue
        processed += path
        if (known.add(id)) opens += LocalOpen(CalendarBook(id, ShelfEntry.Local(location.item(file)).displayTitle, path, size = size), at)
    }
    return LegacyRecencyAdoption(opens, processed)
}

internal fun resolveLocalReading(
    opens: List<LocalOpen>, bookFile: (FolderLocation) -> File?, readId: (File) -> String?,
    skipSearch: Set<String> = emptySet(), visitBooks: ((File, Long) -> Boolean) -> Boolean,
): LocalReadingResult {
    val originalPaths = opens.associate { it.book.id to it.book.path }
    val missing = originalPaths.keys.toHashSet()
    val found = mutableMapOf<String, FolderItem>()
    val checked = mutableSetOf<String>()
    val uncertainSizes = mutableSetOf<Long>()
    fun inspect(file: File, size: Long): String? {
        if (!checked.add(file.path) || size !in DuokanBookLink.supportedSizes) return null
        val id = readId(file)
        val actualSize = file.length()
        if (id == null || size != actualSize) {
            uncertainSizes += size
            uncertainSizes += actualSize
        } else if (missing.remove(id) || originalPaths[id] == file.path) {
            found[id] = FolderItem(FolderLocation(file.path, file.name), false, file.lastModified(), size, id)
            return id
        }
        return null
    }
    for ((book) in opens) {
        if (Thread.currentThread().isInterrupted) return LocalReadingResult(emptyList(), emptyMap(), emptySet())
        val path = book.path ?: continue
        if (path !in checked) bookFile(FolderLocation(path, File(path).name))?.let { inspect(it, it.length()) }
    }
    val toSearch = opens.filter { it.book.id in missing && it.book.id !in skipSearch }
    val pending = toSearch.mapTo(HashSet()) { it.book.id }
    val sizes = toSearch.mapTo(HashSet()) { it.book.size }
    val complete = toSearch.isNotEmpty() && visitBooks { file, size ->
        if (null in sizes || size in sizes) inspect(file, size)?.let(pending::remove)
        pending.isNotEmpty()
    }
    if (Thread.currentThread().isInterrupted) return LocalReadingResult(emptyList(), emptyMap(), emptySet())
    val absent = if (complete) toSearch.mapNotNullTo(HashSet()) { (book) ->
        book.id.takeIf { it in missing && (book.size?.let { size -> size !in uncertainSizes } ?: uncertainSizes.isEmpty()) }
    } else emptySet()
    val verified = mutableMapOf<FolderItem, Long>()
    val changes = opens.mapNotNull { (book, at) ->
        val item = found[book.id]
        if (item == null) return@mapNotNull if (book.visible && book.id in absent) book.copy(visible = false) else null
        verified[item] = at
        book.copy(visible = true, path = item.location.id, title = book.title ?: ShelfEntry.Local(item).displayTitle, size = item.size).takeUnless { it == book }
    }
    return LocalReadingResult(changes, verified, absent)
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

internal class HomeReading(private val prefs: InkPreferences, private val history: WeReadOpenHistory) {
    private val main = Handler(Looper.getMainLooper())
    private val fileWorker = Executors.newSingleThreadExecutor()
    private val localIds = LocalBookIds()
    private val missingSince = mutableMapOf<String, Long>()
    private var scannedDirectories = emptyMap<Path, FileTime>()
    private var localGeneration = 0
    private var localQuery: Future<*>? = null
    private var localScan: Future<*>? = null
    private val localCallbacks = mutableListOf<(LocalShelfReading?) -> Unit>()
    var localShelf = LocalShelfReading()
        private set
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
                val shelf = localShelf.takeIf { canReadLocal }
                HomeReadingSource(shelf?.books.orEmpty(), shelf?.opened.orEmpty(), localCounts.takeIf { loadedDay == today })
            },
            weRead = {
                HomeReadingSource(snapshot.shelf?.books.orEmpty(), history.times(account),
                    onlineCounts.takeIf { loadedDay == today && loadedAccount == account })
            },
        )
    }

    fun refreshLocal(canReadLocal: () -> Boolean, ready: (LocalShelfReading?) -> Unit) {
        if (!canReadLocal() || !storageMounted()) {
            localShelf = LocalShelfReading()
            ready(localShelf)
            return
        }
        localCallbacks += ready
        if (localCallbacks.size == 1) loadLocal(++localGeneration, canReadLocal)
    }

    private fun loadLocal(request: Int, canReadLocal: () -> Boolean) {
        fun complete(shelf: LocalShelfReading?) {
            if (request != localGeneration) return
            if (shelf != null) localShelf = shelf
            localQuery = null
            localScan = null
            val callbacks = localCallbacks.toList()
            localCallbacks.clear()
            callbacks.forEach { it(shelf) }
        }
        fun failed() { main.post { complete(null) } }
        localQuery = prefs.calendar.submit(onFailure = ::failed) { db ->
            val before = db.localReadingRecords()
            main.post start@{
                if (request != localGeneration) return@start
                localScan = fileWorker.submit scan@{
                    if (!canReadLocal() || !storageMounted()) {
                        main.post { complete(LocalShelfReading()) }
                        return@scan
                    }
                    val imported = adoptLegacyLocalOpens(before, FolderAccess::book, localIds::id, FolderAccess::retryLegacyBook)
                    val now = SystemClock.elapsedRealtime()
                    // A directory change invalidates misses immediately; recheck occasionally for in-place replacements.
                    missingSince.values.removeAll { now - it >= 10 * 60_000L }
                    if (missingSince.isNotEmpty() && !FolderAccess.directoriesUnchanged(scannedDirectories)) missingSince.clear()
                    val skip = before.opens.filter { !it.book.visible && it.book.id in missingSince }.mapTo(HashSet()) { it.book.id }
                    val visited = mutableMapOf<Path, FileTime>()
                    val result = resolveLocalReading(before.opens + imported.opens, FolderAccess::book, localIds::id, skip) { visit ->
                        FolderAccess.visitBooks(visit, visited)
                    }
                    if (Thread.currentThread().isInterrupted) return@scan
                    if (result.absent.isNotEmpty()) {
                        if (visited != scannedDirectories) missingSince.clear()
                        scannedDirectories = visited
                        val checkedAt = SystemClock.elapsedRealtime()
                        result.absent.forEach { missingSince[it] = checkedAt }
                    }
                    result.verified.keys.forEach { missingSince.remove(it.bookId) }
                    val opened = result.verified.mapKeys { it.key.location.id }
                    val shelf = LocalShelfReading(result.verified.keys.toList(), opened, FolderAccess.directoryOpenTimes(opened))
                    main.post save@{
                        if (request != localGeneration) return@save
                        if (!canReadLocal() || !storageMounted()) {
                            complete(LocalShelfReading())
                            return@save
                        }
                        localQuery = prefs.calendar.submit(onFailure = ::failed) { database ->
                            val saved = database.reconcileLocal(before, imported, result.changes)
                            main.post finish@{
                                if (request != localGeneration) return@finish
                                if (saved) complete(shelf) else loadLocal(request, canReadLocal)
                            }
                        }
                    }
                }
            }
        }
    }

    fun booksOnDay(
        date: LocalDate, snapshot: WeReadSnapshot, sources: ShelfSources, canReadLocal: Boolean, ready: (DayBooks?) -> Unit,
    ): () -> Unit {
        var cancelled = false
        var scan: Future<*>? = null
        val query = prefs.calendar.submit(onFailure = { main.post { if (!cancelled) ready(null) } }) { db ->
            val day = db.day(date, sources, snapshot.account)
            fun resolve() {
                val details = day.details { owner, book ->
                    if (owner != BookOwner.local) snapshot.shelf?.booksById?.get(book.id)?.let(ShelfEntry::Online)
                    else book.path?.takeIf { canReadLocal }?.let { path ->
                        val location = FolderLocation(path, File(path).name)
                        FolderAccess.book(location)?.takeIf { localIds.id(it) == book.id }
                            ?.let { ShelfEntry.Local(location.item(it).copy(bookId = book.id)) }
                    }
                } ?: return
                main.post { if (!cancelled) ready(details) }
            }
            // Keep file checks off the shared history queue and localIds confined to fileWorker.
            if (canReadLocal && day.books.any { it.first == BookOwner.local }) {
                main.post {
                    if (!cancelled && !fileWorker.isShutdown) scan = fileWorker.submit(::resolve)
                }
            } else resolve()
        }
        return {
            cancelled = true
            query.cancel(true)
            scan?.cancel(true)
        }
    }

    fun reload(snapshot: WeReadSnapshot, changed: () -> Unit) {
        load?.cancel(true)
        val request = ++generation
        val sources = prefs.shelfSources
        val today = LocalDate.now()
        val first = today.readingWindowStart().toEpochDay()
        load = prefs.calendar.submit { db ->
            val local = if (sources.local) db.counts(BookOwner.local, today) else null
            if (Thread.currentThread().isInterrupted) return@submit
            val online = snapshot.account?.takeIf { sources.weRead }?.let(BookOwner::weRead)?.let { owner ->
                snapshot.shelf?.let { db.updateBooks(owner, onlineCalendarChanges(db.books(owner, first), it)) }
                db.counts(owner, today)
            }
            main.post {
                if (request != generation || prefs.shelfSources != sources) return@post
                loadedDay = today
                loadedAccount = snapshot.account
                localCounts = local
                onlineCounts = online
                changed()
            }
        }
    }

    fun cancelCounts() {
        generation++
        load?.cancel(true)
    }

    fun cancelLoad() {
        cancelCounts()
        localGeneration++
        localScan?.cancel(true)
        localQuery?.cancel(true)
        localScan = null
        localQuery = null
        localCallbacks.clear()
        main.removeCallbacksAndMessages(null)
    }

    fun close() {
        cancelLoad()
        fileWorker.shutdownNow()
    }
}
