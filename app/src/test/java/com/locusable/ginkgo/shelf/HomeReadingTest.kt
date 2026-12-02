package com.locusable.ginkgo.shelf

import com.locusable.ginkgo.settings.ShelfSources
import com.locusable.ginkgo.shelf.local.FolderItem
import com.locusable.ginkgo.shelf.local.FolderLocation
import com.locusable.ginkgo.shelf.weread.WeReadEntry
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

    @Test fun dayDetailsKeepRecordedNamesAndRecoverOnlyKnownLegacyTitles() {
        val entry = ShelfEntry.Online(onlineBook)
        val records = mapOf("online" to null, "removed" to "已下架的书", "unknown" to null)
        assertEquals(listOf(DayBook("Online", entry), DayBook("已下架的书", null), null),
            dayBooks(records, mapOf(onlineBook.id to entry)))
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

    @Test fun matchingTitlesNeverBorrowAnotherBooksCover() {
        val entry = ShelfEntry.Local(localBook)
        val records = mapOf("id-1" to "同名书", "id-2" to "同名书")
        assertEquals(listOf(DayBook("同名书", entry), DayBook("同名书", null)), dayBooks(records, mapOf("id-1" to entry)))
    }

    private fun counts(last: Int) = List(135) { if (it == 134) last else 0 }

    private fun assertCalendarWindow(calendar: ReadingCalendar) {
        assertEquals(LocalDate.of(2026, 7, 20), calendar.firstDay)
        assertEquals(135, calendar.counts.size)
        assertEquals(today, calendar.dayAt(calendar.counts.lastIndex))
    }
}
