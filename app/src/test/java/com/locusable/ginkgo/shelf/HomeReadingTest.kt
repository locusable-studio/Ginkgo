package com.locusable.ginkgo.shelf

import com.locusable.ginkgo.settings.ShelfSources
import com.locusable.ginkgo.shelf.local.FolderItem
import com.locusable.ginkgo.shelf.local.FolderLocation
import com.locusable.ginkgo.shelf.weread.WeReadEntry
import com.locusable.ginkgo.shelf.weread.WeReadShelf
import com.locusable.ginkgo.shelf.weread.WeReadSnapshot
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeReadingTest {
    private val today = LocalDate.of(2026, 12, 1) // Tuesday; the last week is partial.
    private val localBook = FolderItem(FolderLocation("/Books/local.epub", "local.epub"), false, 0, 1)
    private val onlineBook = WeReadEntry.Book("online", "Online", 0, null, null)
    private val local = HomeReadingSource(listOf(localBook), mapOf(localBook.location.id to 100L), counts(2))
    private val online = HomeReadingSource(listOf(onlineBook), mapOf(onlineBook.id to 200L), counts(3))
    private val hidden = HiddenBooks(emptySet(), emptySet())

    @Test fun bothEnabledSelectsNewestBookAndCombinesDailyCounts() {
        val model = homeReadingModel(today, ShelfSources(true, true), hidden, { local }, { online })
        assertEquals(ShelfEntry.Online(onlineBook), model.featured)
        assertEquals(counts(5), model.calendar.counts)
        assertCalendarWindow(model.calendar)
    }

    @Test fun disablingWeReadFallsBackToLocalAndReenablingRestoresItsHistory() {
        val localOnly = homeReadingModel(today, ShelfSources(true, false), hidden, { local }) {
            error("Disabled WeRead source was read")
        }
        assertEquals(ShelfEntry.Local(localBook), localOnly.featured)
        assertEquals(counts(2), localOnly.calendar.counts)

        val restored = homeReadingModel(today, ShelfSources(true, true), hidden, { local }, { online })
        assertEquals(ShelfEntry.Online(onlineBook), restored.featured)
        assertEquals(counts(5), restored.calendar.counts)
    }

    @Test fun disablingLocalUsesOnlyWeRead() {
        val model = homeReadingModel(today, ShelfSources(false, true), hidden,
            { error("Disabled local source was read") }, { online })
        assertEquals(ShelfEntry.Online(onlineBook), model.featured)
        assertEquals(counts(3), model.calendar.counts)
    }

    @Test fun disablingBothLeavesAnEmptyFullCalendarAndNoFeaturedBook() {
        val model = homeReadingModel(today, ShelfSources(false, false), hidden,
            { error("Disabled local source was read") }, { error("Disabled WeRead source was read") })
        assertNull(model.featured)
        assertTrue(model.calendar.counts.all { it == 0 })
        assertCalendarWindow(model.calendar)
    }

    @Test fun sinkingABookExcludesItFromContinueReadingButNotFromDailyCounts() {
        val model = homeReadingModel(today, ShelfSources(true, true), hidden.copy(online = setOf(onlineBook.id)),
            { local }, { online })
        assertEquals(ShelfEntry.Local(localBook), model.featured)
        assertEquals(counts(5), model.calendar.counts)
    }

    @Test fun WeReadCanResumeFromSyncedRecencyWithoutCountingItAsAnOpenFromGinkgo() {
        val syncedBook = onlineBook.copy(readAt = 200)
        val model = homeReadingModel(today, ShelfSources(false, true), hidden,
            { error("Disabled local source was read") }, { HomeReadingSource(listOf(syncedBook), emptyMap(), null) })
        assertEquals(ShelfEntry.Online(syncedBook), model.featured)
        assertEquals(counts(0), model.calendar.counts)
    }

    @Test fun singlePassWinnerMatchesShelfOrderIncludingTiesAndHiddenBooks() {
        val items = listOf(localBook.copy(isDirectory = true), localBook)
        val books = listOf("Z", "a", "A", "A", "unopened").mapIndexed { i, name ->
            onlineBook.copy(id = "$i", name = name)
        }
        val opened = books.dropLast(1).associate { it.id to 100L }
        for (exclude in listOf(emptySet(), setOf("2"), setOf("1", "2", "3"), opened.keys)) {
            val hiddenBooks = hidden.copy(online = exclude)
            val expected = recentShelfBooks(items, books, local.opened, opened, hiddenBooks, 1).firstOrNull()
            assertEquals(expected, mostRecentShelfBook(items, books.reversed(), local.opened, opened, hiddenBooks))
        }
    }

    @Test fun onlineVisibilityChangesOnlyWithACompleteShelfAndCanRecover() {
        val previous = CalendarBook(onlineBook.id, "旧书名", null)
        val absent = previous.copy(visible = false)
        assertEquals(listOf(absent), onlineCalendarChanges(listOf(previous), WeReadShelf(emptyList(), null)))
        assertEquals(emptyList<CalendarBook>(), onlineCalendarChanges(listOf(previous, absent), null))
        assertEquals(listOf(previous), onlineCalendarChanges(listOf(absent), WeReadShelf(listOf(onlineBook), null)))
    }

    @Test fun localReconciliationVerifiesIdentityAndRetainsLastStateOnReadFailures() {
        val root = Files.createTempDirectory("calendar-books").toFile()
        try {
            val file = File(root, "书.epub").apply { writeText("old") }
            val original = CalendarBook("old", "原书名", file.path, size = file.length())
            fun changes(book: CalendarBook, readable: Boolean = true) = resolveLocalReading(listOf(LocalOpen(book, 1L)),
                bookFile = { file.takeIf { readable && it.isFile } }, readId = { it.readText() }) { visit ->
                if (readable && file.isFile) visit(file, file.length())
                readable
            }.changes
            assertTrue(changes(original).isEmpty())
            assertTrue(changes(original, readable = false).isEmpty())
            file.writeText("replacement")
            val hidden = original.copy(visible = false)
            assertEquals(listOf(hidden), changes(original))
            assertTrue(changes(hidden, readable = false).isEmpty())
            file.delete()
            assertEquals(listOf(hidden), changes(original))
            file.writeText("old")
            assertEquals(listOf(original), changes(hidden))
            assertEquals(listOf(original), changes(hidden.copy(path = null)))
        } finally { root.deleteRecursively() }
    }

    @Test fun migrationReadsOnlyActualDaySetsAndRetainsMissingTitlesWithoutAssumingVisibility() {
        val old = mapOf("read-day:25" to setOf("CB_x:y", "unknown"), "read-title:25:CB_x:y" to "原书名",
            "book-path:CB_x:y" to "/Books/x.epub", "read-title:25:orphan" to "孤立标题", "/Books/other.epub" to 5L)
        val rows = legacyCalendarOpens(old, local = true).toList()
        assertEquals(listOf(LegacyOpen(CalendarBook("CB_x:y", "原书名", "/Books/x.epub", false), 25),
            LegacyOpen(CalendarBook("unknown", null, null, false), 25)), rows)
        assertNull(legacyCalendarOpens(old, local = false).first().book.path)
    }

    @Test fun unchangedFileReusesFingerprintButChangeAndDisappearanceInvalidateIt() {
        val file = Files.createTempFile("calendar-id", ".epub").toFile()
        try {
            var reads = 0
            val cache = LocalBookIds { reads++; it.readText() }
            file.writeText("one")
            assertEquals("one", cache.id(file))
            assertEquals("one", cache.id(file))
            file.writeText("different")
            assertEquals("different", cache.id(file))
            val modified = Files.getLastModifiedTime(file.toPath())
            Files.delete(file.toPath())
            file.writeText("same-size")
            Files.setLastModifiedTime(file.toPath(), modified)
            assertEquals("same-size", cache.id(file))
            assertEquals(3, reads)
        } finally { file.delete() }
    }

    @Test fun calendarCellsMapToDatesButNotFutureDaysOrLabels() {
        val calendar = ReadingCalendar(today, counts(0))
        assertEquals(0, calendar.indexAt(0, 0))
        assertEquals(7, calendar.indexAt(1, 0))
        assertEquals(today, calendar.dayAt(calendar.indexAt(19, 1)!!))
        assertNull(calendar.indexAt(19, 2))
        assertNull(calendar.indexAt(0, 7))
        assertNull(calendar.indexAt(-1, 0))
    }

    @Test fun readingScaleKeepsSmallCountsDistinctWithoutEnoughHistory() {
        val counts = (0..3).toList()
        for (history in listOf(emptyList(), listOf(0, 0), listOf(1, 2, 1000))) {
            assertEquals(counts, counts.map(ReadingScale(history)::level))
        }
    }

    @Test fun readingScaleAdaptsWithoutRecoloringAtTheTenthActiveDay() {
        val history = listOf(1, 2, 3, 4, 6, 7, 9, 9, 1000)
        val counts = listOf(0, 1, 3, 4, 6, 7, 9, 1000)
        val levels = listOf(0, 1, 1, 2, 2, 3, 3, 3)
        assertEquals(levels, counts.map(ReadingScale(history)::level))
        assertEquals(levels, counts.map(ReadingScale(history + 0 + 2)::level))
        assertEquals(levels, counts.map(ReadingScale(history + List(10) { 9 } + 500)::level))
    }

    @Test fun matchingTitlesNeverBorrowAnotherBooksCover() {
        val entry = ShelfEntry.Local(localBook)
        val day = CalendarDay(listOf(BookOwner.local to CalendarBook("id-1", "同名书", null),
            BookOwner.local to CalendarBook("id-2", "同名书", null), BookOwner.local to CalendarBook("id-3", null, null)), 4)
        assertEquals(DayBooks(listOf(DayBook("同名书", entry), DayBook("同名书", null), null), 4),
            day.details { _, book -> entry.takeIf { book.id == "id-1" } })
    }

    @Test fun cancelledDayStopsResolvingBooksAndDoesNotReturnPartialResults() {
        val day = CalendarDay(List(3) { BookOwner.local to CalendarBook("$it", "书 $it", null) }, 3)
        val checked = mutableListOf<String>()
        try {
            val result = day.details { _, book ->
                checked += book.id
                Thread.currentThread().interrupt()
                null
            }
            assertEquals(listOf("0"), checked)
            assertNull(result)
        } finally {
            Thread.interrupted()
        }
    }

    @Test fun dayBookTapUsesTheCurrentAccountsBookByIdNotTitle() {
        val record = DayBook("旧书名", ShelfEntry.Online(onlineBook))
        val updated = onlineBook.copy(name = "新书名")
        val other = onlineBook.copy(id = "other", name = record.title)
        val shelf = WeReadShelf(listOf(other, updated), null)
        val current = WeReadSnapshot("A", null, shelf)
        val both = ShelfSources(true, true)
        assertEquals(ShelfEntry.Online(updated), record.openTarget("A", current, both))
        assertNull(record.openTarget("B", current, both))
        assertNull(record.openTarget("A", current, ShelfSources(true, false)))
        assertNull(record.openTarget("A", WeReadSnapshot("A", null, WeReadShelf(listOf(other), null)), both))
        assertNull(DayBook(record.title, null).openTarget("A", current, both))
    }

    @Test fun localDayBookPassesItsVerifiedIdentityToTheShelfOpenFlow() {
        val verified = ShelfEntry.Local(localBook.copy(bookId = "original"))
        val record = DayBook("旧书名", verified)
        assertEquals(verified, record.openTarget(null, WeReadSnapshot(), ShelfSources(true, false)))
        assertNull(record.openTarget(null, WeReadSnapshot(), ShelfSources(false, true)))
    }

    private fun counts(last: Int) = List(135) { if (it == 134) last else 0 }

    private fun assertCalendarWindow(calendar: ReadingCalendar) {
        assertEquals(LocalDate.of(2026, 7, 20), calendar.firstDay)
        assertEquals(135, calendar.counts.size)
        assertEquals(today, calendar.dayAt(calendar.counts.lastIndex))
    }
}
