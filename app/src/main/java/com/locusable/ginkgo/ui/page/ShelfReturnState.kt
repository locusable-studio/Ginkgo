package com.locusable.ginkgo.ui.page

import android.os.Bundle
import com.locusable.ginkgo.ui.TileScroll
import com.locusable.ginkgo.shelf.weread.WeReadSnapshot

internal fun TileScroll.toSavedScroll() = Bundle().apply {
    putInt("row", row)
    putInt("offset", offset)
    putString("key", key)
}

internal fun Bundle?.savedScroll() = TileScroll(this?.getInt("row") ?: 0, this?.getInt("offset") ?: 0, this?.getString("key"))

internal data class ShelfReturnFolder(
    val paths: List<String>, val group: String?, val account: String?, val scroll: Map<String, TileScroll>,
) {
    fun groupIn(snapshot: WeReadSnapshot): String? = group?.takeIf { id -> account != null && account == snapshot.account &&
        snapshot.shelf?.groups?.any { it.id == id } == true }

    fun toBundle() = Bundle().apply {
        putStringArrayList("paths", ArrayList(paths))
        putString("group", group)
        putString("account", account)
        putBundle("scroll", Bundle().apply { scroll.forEach { (id, pos) -> putBundle(id, pos.toSavedScroll()) } })
    }

    companion object {
        fun fromBundle(bundle: Bundle): ShelfReturnFolder {
            val scroll = bundle.getBundle("scroll")
            return ShelfReturnFolder(bundle.getStringArrayList("paths").orEmpty(), bundle.getString("group"), bundle.getString("account"),
                scroll?.keySet().orEmpty().associateWith { scroll?.getBundle(it).savedScroll() })
        }
    }
}
