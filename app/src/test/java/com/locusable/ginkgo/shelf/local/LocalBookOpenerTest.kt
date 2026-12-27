package com.locusable.ginkgo.shelf.local

import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.SECONDS
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalBookOpenerTest {
    @get:Rule val temp = TemporaryFolder()
    private val worker = Executors.newSingleThreadExecutor()
    private val main = LinkedBlockingQueue<Runnable>()
    private val reads = mutableListOf<String>()
    private val opener = LocalBookOpener(worker, { main.add(it) }) {
        reads += it.name
        File(it.id)
    }

    @After fun close() { worker.shutdownNow() }

    private fun book(name: String): FolderItem {
        val file = temp.newFile(name).apply { writeText(name) }
        return FolderItem(FolderLocation(file.path, name), false, file.lastModified(), file.length())
    }

    private fun nextResult() = checkNotNull(main.poll(5, SECONDS))

    @Test fun replacedFileCannotOpenFromThePreviousCover() {
        val file = temp.newFile("book.epub").apply { writeText("first") }
        val stamp = checkNotNull(file.bookStamp())
        val item = FolderItem(FolderLocation(file.path, file.name), false, file.lastModified(), file.length(), stamp = stamp)
        val newFile = temp.newFile("other.epub").apply { writeText("other") }
        Files.setLastModifiedTime(newFile.toPath(), stamp.modified)
        Files.move(newFile.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        val results = mutableListOf<String?>()
        opener.open(item, null) { id, _ -> results += id }
        nextResult().run()
        opener.open(item.copy(stamp = file.bookStamp()), null) { id, _ -> results += id }
        nextResult().run()
        assertEquals(listOf(null, DuokanBookLink.idFor(file)), results)
    }

    @Test fun cancellingAQueuedOpenSkipsTheFileRead() {
        val gate = CountDownLatch(1)
        worker.execute { gate.await() }
        opener.open(book("old.txt"), null) { _, _ -> fail() }
        opener.cancel()
        gate.countDown()
        worker.submit {}.get(5, SECONDS)
        assertTrue(reads.isEmpty())
        assertTrue(main.isEmpty())
    }

    @Test fun closingDialogAfterVerificationDropsItsQueuedLaunch() {
        val dialog = Any()
        opener.open(book("old.txt"), dialog) { _, _ -> fail() }
        val launch = nextResult()
        opener.cancel(dialog)
        launch.run()
    }

    @Test fun repeatedTapAndLateDismissalOfOlderDialogOnlyLaunchLatestBookOnce() {
        val oldDialog = Any()
        val current = Any()
        val item = book("new.txt")
        val launched = mutableListOf<String?>()
        opener.open(book("old.txt"), oldDialog) { _, _ -> fail() }
        val stale = nextResult()
        repeat(2) { opener.open(item, current) { id, _ -> launched += id } }
        opener.cancel(oldDialog)
        stale.run()
        nextResult().run()
        assertEquals(listOf("old.txt", "new.txt"), reads)
        assertEquals(listOf(DuokanBookLink.idFor(File(item.location.id))), launched)
    }
}
