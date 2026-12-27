package com.locusable.ginkgo.shelf

import com.locusable.ginkgo.shelf.local.FolderItem
import java.text.Collator

internal enum class ShelfSort {
    NAME, LAST_OPENED,
}

// Sort only the books needed for a folder preview. Shelf and search results already have their own ordering.
internal fun List<FolderItem>.orderedBy(sort: ShelfSort, times: Map<String, Long>): List<FolderItem> {
    if (size < 2) return this
    val byName = compareBy<FolderItem, String>(Collator.getInstance()) { it.location.name }.thenBy { it.location.name }
    val order = if (sort == ShelfSort.NAME || times.isEmpty()) byName
        else compareByDescending<FolderItem> { times[it.location.id] ?: Long.MIN_VALUE }.then(byName)
    return sortedWith(order)
}
