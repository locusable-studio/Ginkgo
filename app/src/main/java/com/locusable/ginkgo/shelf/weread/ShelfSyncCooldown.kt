package com.locusable.ginkgo.shelf.weread

/** For automatic page/resume refreshes only; login always fetches the newly authorized shelf. */
internal class ShelfSyncCooldown {
    private var next = 0L
    fun ready(elapsedMillis: Long) = elapsedMillis >= next
    fun completed(elapsedMillis: Long, failed: Boolean) {
        next = elapsedMillis + if (failed) 15_000L else 60_000L
    }
}
