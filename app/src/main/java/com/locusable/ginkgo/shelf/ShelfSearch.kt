package com.locusable.ginkgo.shelf

import com.locusable.ginkgo.shelf.local.FolderAccess
import com.locusable.ginkgo.shelf.local.FolderContents
import com.locusable.ginkgo.shelf.local.FolderLocation
import java.util.ArrayDeque

internal fun canKeepShelfDraft(renderedQuery: String, query: String, draft: CharSequence?) =
    renderedQuery == query || (draft != null && query.contentEquals(draft))

internal class ShelfTitleQuery(private val term: String) {
    private val compact = term.withoutSeparators()

    fun matches(title: String): Boolean = title.contains(term, ignoreCase = true) ||
        (compact.isNotEmpty() && title.withoutSeparators().contains(compact, ignoreCase = true))

    private fun String.withoutSeparators() = filterNot { it.isWhitespace() || it in "-—–－·" }
}

internal fun matchingLocalBooks(
    term: String, contents: (FolderLocation?) -> FolderContents = FolderAccess::contents,
): List<ShelfEntry.Local> {
    if (term.isBlank()) return emptyList()
    val query = ShelfTitleQuery(term)
    val matches = mutableListOf<ShelfEntry.Local>()
    val folders = ArrayDeque<FolderLocation>()
    var current: FolderLocation? = null
    do {
        if (Thread.currentThread().isInterrupted) return emptyList()
        for (item in (contents(current) as? FolderContents.Items)?.entries.orEmpty()) {
            if (item.isDirectory) folders.add(item.location) else {
                val book = ShelfEntry.Local(item)
                if (query.matches(book.displayTitle)) matches.add(book)
            }
        }
        current = folders.pollFirst()
    } while (current != null)
    return matches
}
