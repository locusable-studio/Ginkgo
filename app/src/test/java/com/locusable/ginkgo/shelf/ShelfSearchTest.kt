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

    @Test fun editingTheDraftDoesNotReplaceTheFieldOnRefresh() {
        assertEquals(true, canKeepShelfDraft("白塔", "白塔", StringBuilder("白塔以")))
        assertEquals(true, canKeepShelfDraft("白塔", "", StringBuilder()))
        assertEquals(true, canKeepShelfDraft("白塔", "静水", StringBuilder("静水")))
        assertEquals(false, canKeepShelfDraft("白塔", "", StringBuilder("白塔")))
    }

    @Test fun emptyFilterDoesNotScan() {
        assertEquals(emptyList<ShelfEntry>(), matchingLocalBooks("  ") { error("Unexpected scan") })
    }
}
