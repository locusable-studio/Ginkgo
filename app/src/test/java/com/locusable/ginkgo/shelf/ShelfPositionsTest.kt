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
        val positions = ShelfPositions(ShelfPositionOverrides(), ShelfPositionOverrides(pinned = setOf("A", "E"), sunk = setOf("D", "F")))
        val sorted = books.orderedOnShelf(ShelfSort.LAST_OPENED, emptyMap(), times, positions)
        assertEquals(listOf("E", "A", "C", "B", "F", "D"), sorted.map { it.id })
        val byName = books.orderedOnShelf(ShelfSort.NAME, emptyMap(), times, positions)
        assertEquals(listOf("A", "E", "B", "C", "D", "F"), byName.map { it.id })
    }

    @Test fun positionsSeparateBooksFoldersAndSourcesEvenWithTheSameId() {
        val local = FolderItem(FolderLocation("shared", "local.epub"), false, 0, 1)
        val pinned = ShelfPositionOverrides(pinned = setOf("shared"))
        val sunk = ShelfPositionOverrides(sunk = setOf("shared"))
        val positions = ShelfPositions(pinned, sunk, sunk, pinned)
        assertEquals(ShelfPosition.PINNED, positions[ShelfEntry.Local(local)])
        assertEquals(ShelfPosition.SUNK, positions[book("shared")])
        assertEquals(ShelfPosition.SUNK, positions[ShelfEntry.Local(local.copy(isDirectory = true))])
        assertEquals(ShelfPosition.PINNED, positions[ShelfEntry.Online(WeReadEntry.Group("shared", "分组", emptyList()))])
    }

    @Test fun folderPositionsOverrideNameAndRecencyAlongsideBooks() {
        val pinnedFolder = ShelfEntry.Local(FolderItem(FolderLocation("/Books/Z", "Z"), true, 0, 0))
        val sunkGroup = ShelfEntry.Online(WeReadEntry.Group("A", "A", emptyList()))
        val entries = listOf(sunkGroup, book("B"), pinnedFolder, book("C"))
        val positions = ShelfPositions(
            localBooks = ShelfPositionOverrides(), onlineBooks = ShelfPositionOverrides(),
            localFolders = ShelfPositionOverrides(pinned = setOf(pinnedFolder.id)),
            onlineFolders = ShelfPositionOverrides(sunk = setOf(sunkGroup.id)),
        )
        val recency = mapOf("B" to 1L, "C" to 2L)
        val byName = entries.orderedOnShelf(ShelfSort.NAME, emptyMap(), recency, positions)
        assertEquals(listOf(pinnedFolder, book("B"), book("C"), sunkGroup), byName)
        val byRecency = entries.orderedOnShelf(ShelfSort.LAST_OPENED, emptyMap(), recency, positions)
        assertEquals(listOf(pinnedFolder, book("C"), book("B"), sunkGroup), byRecency)
    }
}
