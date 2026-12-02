package com.locusable.ginkgo.shelf

import com.locusable.ginkgo.shelf.local.FolderItem
import com.locusable.ginkgo.shelf.local.FolderLocation
import com.locusable.ginkgo.shelf.weread.WeReadEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class ShelfPositionsTest {
    private fun book(id: String) = ShelfEntry.Online(WeReadEntry.Book(id, id, 0, null, null))

    @Test fun pinAndSinkOverrideRecencyButPreserveOrderWithinEachGroup() {
        val books = listOf("A", "B", "C", "D", "E", "F").map(::book)
        val times = books.mapIndexed { i, b -> b.id to i.toLong() }.toMap()
        val positions = ShelfPositions(HiddenBooks(emptySet(), setOf("D", "F")), emptySet(), setOf("A", "E"))
        val sorted = books.orderedOnShelf(ShelfSort.LAST_OPENED, emptyMap(), times, positions)
        assertEquals(listOf("E", "A", "C", "B", "F", "D"), sorted.map { it.id })
        val byName = books.orderedOnShelf(ShelfSort.NAME, emptyMap(), times, positions)
        assertEquals(listOf("A", "E", "B", "C", "D", "F"), byName.map { it.id })
    }

    @Test fun collidingSourceIdsRemainSeparateAndFoldersNeverMove() {
        val local = FolderItem(FolderLocation("shared", "local.epub"), false, 0, 1)
        val positions = ShelfPositions(HiddenBooks(emptySet(), setOf("shared")), setOf("shared"), emptySet())
        assertEquals(ShelfPosition.PINNED, positions[ShelfEntry.Local(local)])
        assertEquals(ShelfPosition.SUNK, positions[book("shared")])
        assertEquals(ShelfPosition.NORMAL, positions[ShelfEntry.Local(local.copy(isDirectory = true))])
    }
}
