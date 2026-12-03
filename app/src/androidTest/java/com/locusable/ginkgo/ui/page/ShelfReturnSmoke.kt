package com.locusable.ginkgo.ui.page

import android.os.Bundle
import android.os.Parcel
import com.locusable.ginkgo.ui.TileScroll

internal fun verifyShelfReturnState() {
    val paths = listOf("/Books/小说", "/Books/小说/历史")
    val search = TileScroll(27, -9, "local:/Books/结果.txt")
    for (folder in listOf(
        ShelfReturnFolder(paths, null, null, paths.associateWith { TileScroll(3, -4, "local:$it/A.txt") }),
        ShelfReturnFolder(emptyList(), "group", "account-A", mapOf("group" to TileScroll(7, -1, "weread:A"))),
    )) {
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(Bundle().apply {
                putBundle("folder", folder.toBundle())
                putBundle("search", search.toSavedScroll())
            })
            parcel.setDataPosition(0)
            val restored = checkNotNull(parcel.readBundle(ShelfReturnFolder::class.java.classLoader))
            check(folder == ShelfReturnFolder.fromBundle(checkNotNull(restored.getBundle("folder"))))
            check(search == restored.getBundle("search").savedScroll())
        } finally { parcel.recycle() }
    }
}
