package com.locusable.ginkgo.shelf

import com.locusable.ginkgo.shelf.local.FolderContents
import com.locusable.ginkgo.shelf.local.FolderItem
import com.locusable.ginkgo.shelf.local.FolderLocation
import org.junit.Assert.assertEquals
import org.junit.Test

class ShelfSearchTest {
    private fun item(path: String, directory: Boolean = false) =
        FolderItem(FolderLocation(path, path.substringAfterLast('/')), directory, 0, 0)

    @Test fun findsNestedBooksByDisplayTitleWithoutMatchingFoldersOrFileExtensions() {
        val group = item("Books/atlas", true)
        val nested = item("Books/atlas/地图", true)
        val rootBook = item("Books/Atlas.pdf")
        val deepBook = item("Books/atlas/地图/ATLAS 第二卷.epub")
        val shelf = mapOf(null to listOf(group, rootBook), group.location to listOf(nested), nested.location to listOf(deepBook))
        fun matches(term: String) = matchingLocalBooks(term) { FolderContents.Items(shelf.getValue(it)) }.map { it.item }
        assertEquals(listOf(rootBook, deepBook), matches("atlas"))
        assertEquals(listOf(deepBook), matches("第二"))
        assertEquals(emptyList<FolderItem>(), matches("epub"))
        assertEquals(emptyList<FolderItem>(), matches("地图"))
    }

    @Test fun matchingKeepsLiteralSymbolsAndIgnoresVolumeSeparators() {
        val book = item("Books/远行手札 - 第02卷.epub")
        fun search(term: String) = matchingLocalBooks(term) { FolderContents.Items(listOf(book)) }.map { it.item }
        assertEquals(listOf(book), search("远行手札第02卷"))
        assertEquals(listOf(book), search("远行手札　—　第02卷"))
        assertEquals(listOf(book), search("-"))
        assertEquals(emptyList<FolderItem>(), search("—"))
        assertEquals(false, ShelfTitleQuery("C++").matches("C语言"))
    }

    @Test fun editingTheDraftDoesNotReplaceTheFieldOnRefresh() {
        assertEquals(true, canKeepShelfDraft("白塔", "白塔", StringBuilder("白塔以")))
        assertEquals(true, canKeepShelfDraft("白塔", "", StringBuilder()))
        assertEquals(true, canKeepShelfDraft("白塔", "静水", StringBuilder("静水")))
        assertEquals(false, canKeepShelfDraft("白塔", "", StringBuilder("白塔")))
    }

    @Test fun emptyFilterDoesNotScan() {
        assertEquals(emptyList<ShelfEntry>(), matchingLocalBooks("  ") { error("Unexpected scan") })
    }

    @Test fun folderPreviewKeepsNameOrderForTiesRegardlessOfFilesystemOrder() {
        val a = item("Books/A.epub")
        val b = item("Books/B.epub")
        val c = item("Books/C.epub")
        val books = listOf(c, b, a)
        val opened = mapOf(c.location.id to 10L, b.location.id to 10L)
        assertEquals(listOf(a, b, c), books.orderedBy(ShelfSort.NAME, opened))
        assertEquals(listOf(a, b, c), books.orderedBy(ShelfSort.LAST_OPENED, emptyMap()))
        assertEquals(listOf(b, c, a), books.orderedBy(ShelfSort.LAST_OPENED, opened))
    }
}
