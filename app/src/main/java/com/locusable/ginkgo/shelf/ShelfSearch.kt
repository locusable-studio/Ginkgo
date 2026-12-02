package com.locusable.ginkgo.shelf

import com.locusable.ginkgo.shelf.local.FolderAccess
import com.locusable.ginkgo.shelf.local.FolderContents
import com.locusable.ginkgo.shelf.local.FolderLocation
import java.util.ArrayDeque

internal fun canKeepShelfDraft(renderedQuery: String, query: String, draft: CharSequence?) =
    renderedQuery == query || (draft != null && query.contentEquals(draft))

internal fun matchingLocalBooks(
    term: String, contents: (FolderLocation?) -> FolderContents = FolderAccess::contents,
): List<ShelfEntry.Local> {
    if (term.isBlank()) return emptyList()
    val matches = mutableListOf<ShelfEntry.Local>()
    val folders = ArrayDeque<FolderLocation>()
    var current: FolderLocation? = null
    do {
        if (Thread.currentThread().isInterrupted) return emptyList()
        for (item in (contents(current) as? FolderContents.Items)?.entries.orEmpty()) {
            if (item.isDirectory) folders.add(item.location) else {
                val book = ShelfEntry.Local(item)
                if (book.displayTitle.contains(term, ignoreCase = true)) matches.add(book)
            }
        }
        current = folders.pollFirst()
    } while (current != null)
    return matches
}
