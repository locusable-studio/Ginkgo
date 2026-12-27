package com.locusable.ginkgo.shelf.weread

import org.junit.Assert.*
import org.junit.Test
import com.locusable.ginkgo.shelf.BookReading

class ShelfRefreshTest {
    @Test fun partialProgressPreservesMissingFieldsAndExplicitZeroWins() {
        val previous = BookReading(54, 300L)
        assertEquals(BookReading(54, 360L), BookReading(null, 360L).withFallback(previous))
        assertEquals(BookReading(0, 300L), BookReading(0, null).withFallback(previous))
        assertEquals(BookReading(12, 0L), BookReading(12, 0L).withFallback(previous))
        assertEquals(BookReading(12, null), BookReading(12, null).withFallback(null))
    }

    @Test fun oldProgressResponseCannotOverwriteNewerShelfVersionOrRemovedBook() {
        val book = WeReadEntry.Book("one", "title", 12L, null, null)
        val snapshot = WeReadSnapshot("account", null, WeReadShelf(listOf(book), null))
        assertTrue(snapshot.hasReadingVersion(book.copy(name = "renamed")))
        assertFalse(snapshot.hasReadingVersion(book.copy(readAt = 10L)))
        assertFalse(snapshot.hasReadingVersion(book.copy(id = "other")))
        assertFalse(WeReadSnapshot().hasReadingVersion(book))
    }

    @Test fun automaticSyncIsImmediateThenCoolsDownFromCompletion() {
        val cooldown = ShelfSyncCooldown()
        assertTrue(cooldown.ready(0))
        cooldown.completed(10_000, failed = false)
        assertFalse(cooldown.ready(69_999))
        assertTrue(cooldown.ready(70_000))
        cooldown.completed(71_000, failed = true)
        assertFalse(cooldown.ready(85_999))
        assertTrue(cooldown.ready(86_000))
    }

    @Test fun unchangedResponseReusesSnapshotButRenewedSessionAndChangedBooksAreRetained() {
        val session = WeReadWeb.Session("reader", emptyMap())
        val book = WeReadEntry.Book("1", "First", 0, null, null)
        val shelf = WeReadShelf(listOf(book), null)
        val before = WeReadSnapshot(session.account, session, shelf)
        assertSame(before, before.synced(session, shelf.copy(books = listOf(book.copy()))))
        val renewed = WeReadWeb.Session("reader", mapOf("key" to "new"))
        val rotated = before.synced(renewed, shelf.copy())
        assertNotSame(before, rotated)
        assertSame(renewed, rotated.session)
        assertSame(shelf, rotated.shelf)
        val changed = shelf.copy(books = listOf(book.copy(readAt = 1)))
        assertSame(changed, rotated.synced(renewed, changed).shelf)
    }
}
