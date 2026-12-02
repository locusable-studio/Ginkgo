package com.locusable.ginkgo.shelf.weread

import org.junit.Assert.*
import org.junit.Test

class ShelfRefreshTest {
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
