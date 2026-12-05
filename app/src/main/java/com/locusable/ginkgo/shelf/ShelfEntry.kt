package com.locusable.ginkgo.shelf

import com.locusable.ginkgo.shelf.local.FolderItem
import com.locusable.ginkgo.shelf.weread.WeReadEntry
import java.text.Collator

internal sealed interface ShelfEntry {
    val name: String
    val id: String
    val directory: Boolean

    data class Local(val item: FolderItem) : ShelfEntry {
        override val name get() = item.location.name
        override val id get() = item.location.id
        override val directory get() = item.isDirectory
    }

    data class Online(val entry: WeReadEntry) : ShelfEntry {
        override val name get() = entry.name
        override val id get() = entry.id
        override val directory get() = entry is WeReadEntry.Group
    }

    fun openedAt(local: Map<String, Long>, online: Map<String, Long>, directories: Map<String, Long> = emptyMap()): Long = when (this) {
        is Local -> (if (directory) directories else local)[id] ?: 0L
        is Online -> when (val value = entry) {
            is WeReadEntry.Book -> value.openedAt(online)
            is WeReadEntry.Group -> value.books.maxOfOrNull { it.openedAt(online) } ?: 0L
        }
    }
}

/** Strip a local book's file suffix when displaying its title. */
internal val ShelfEntry.displayTitle: String
    get() {
        val local = (this as? ShelfEntry.Local)?.item ?: return name
        if (local.isDirectory) return name
        val stem = name.substringBeforeLast('.')
        val hasSuffix = local.extension.length in 1..8 && local.extension.all { it in 'a'..'z' || it in '0'..'9' }
        return if (stem.isNotBlank() && hasSuffix) stem else name
    }

private fun WeReadEntry.Book.openedAt(opened: Map<String, Long>): Long = maxOf(readAtMillis, opened[id] ?: 0L)

private fun shelfNameOrder() = compareBy<ShelfEntry, String>(Collator.getInstance()) { it.name }
    .thenBy { it.name }.thenBy { it.id }

internal fun <T : ShelfEntry> List<T>.orderedOnShelf(
    sort: ShelfSort, local: Map<String, Long>, online: Map<String, Long>, positions: ShelfPositions? = null,
    directories: Map<String, Long> = emptyMap(),
): List<T> {
    val byName = shelfNameOrder()
    val ordered = if (sort == ShelfSort.NAME) sortedWith(byName) else map { it to it.openedAt(local, online, directories) }
        .sortedWith(compareByDescending<Pair<T, Long>> { it.second }.then { a, b ->
            byName.compare(a.first, b.first)
        }).map { it.first }
    if (positions == null || positions.isDefault) return ordered
    return ordered.sortedBy { positions[it] }
}

internal enum class ShelfPosition { PINNED, NORMAL, SUNK }

internal data class ShelfPositionOverrides(val pinned: Set<String> = emptySet(), val sunk: Set<String> = emptySet()) {
    val isDefault get() = pinned.isEmpty() && sunk.isEmpty()

    operator fun get(id: String): ShelfPosition = when (id) {
        in sunk -> ShelfPosition.SUNK
        in pinned -> ShelfPosition.PINNED
        else -> ShelfPosition.NORMAL
    }
}

internal data class ShelfPositions(
    val localBooks: ShelfPositionOverrides, val onlineBooks: ShelfPositionOverrides,
    val localFolders: ShelfPositionOverrides = ShelfPositionOverrides(),
    val onlineFolders: ShelfPositionOverrides = ShelfPositionOverrides(),
) {
    val isDefault get() = localBooks.isDefault && onlineBooks.isDefault && localFolders.isDefault && onlineFolders.isDefault

    operator fun get(entry: ShelfEntry): ShelfPosition = when (entry) {
        is ShelfEntry.Local -> if (entry.directory) localFolders else localBooks
        is ShelfEntry.Online -> if (entry.directory) onlineFolders else onlineBooks
    }[entry.id]
}

internal data class HiddenBooks(val local: Set<String>, val online: Set<String>) {
    operator fun contains(entry: ShelfEntry): Boolean = when (entry) {
        is ShelfEntry.Local -> !entry.directory && entry.id in local
        is ShelfEntry.Online -> !entry.directory && entry.id in online
    }
}

internal fun recentShelfBooks(
    localBooks: List<FolderItem>, onlineBooks: List<WeReadEntry.Book>,
    local: Map<String, Long>, online: Map<String, Long>, hidden: HiddenBooks, limit: Int,
): List<ShelfEntry> = (localBooks.map(ShelfEntry::Local) + onlineBooks.map(ShelfEntry::Online))
    .filter { !it.directory && it !in hidden && it.openedAt(local, online) > 0 }
    .orderedOnShelf(ShelfSort.LAST_OPENED, local, online).take(limit)

/** Same first book as recentShelfBooks, without copying or sorting the entire shelf on Home. */
internal fun mostRecentShelfBook(
    localBooks: List<FolderItem>, onlineBooks: List<WeReadEntry.Book>,
    local: Map<String, Long>, online: Map<String, Long>, hidden: HiddenBooks,
): ShelfEntry? {
    var newest: ShelfEntry? = null
    var newestTime = 0L
    val byName by lazy(LazyThreadSafetyMode.NONE) { shelfNameOrder() }
    fun consider(book: ShelfEntry, time: Long) {
        val previous = newest
        if (previous == null || time > newestTime || (time == newestTime && byName.compare(book, previous) < 0)) {
            newest = book
            newestTime = time
        }
    }
    for (book in localBooks) {
        val id = book.location.id
        val time = local[id] ?: continue
        if (time > 0 && time >= newestTime && !book.isDirectory && id !in hidden.local) consider(ShelfEntry.Local(book), time)
    }
    for (book in onlineBooks) {
        val time = book.openedAt(online)
        if (time > 0 && time >= newestTime && book.id !in hidden.online) consider(ShelfEntry.Online(book), time)
    }
    return newest
}
