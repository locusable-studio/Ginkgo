package com.locusable.ginkgo.wallpaper

import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.SECONDS

class WallpaperWorkTest {
    private val main = LinkedBlockingQueue<Runnable>()
    private val worker = Executors.newSingleThreadExecutor()
    private val work = WallpaperWork(Executor { main.add(it) }, worker)
    private fun nextDelivery() = checkNotNull(main.poll(5, SECONDS)) { "No UI result posted" }

    @After fun stopWorker() { worker.shutdownNow() }

    @Test fun closingDrainsAConfirmedSaveEvenBeforeItStarts() {
        val release = CountDownLatch(1)
        worker.execute { release.await() }
        var writes = 0
        work.save({ writes++ }) { fail("Unexpected save failure") }
        work.close()
        release.countDown()
        nextDelivery().run()
        assertEquals(1, writes)
        assertFalse(work.saving)
    }

    @Test fun closingDoesNotInterruptAnActiveWriteOrSuppressItsFailure() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        var reachedStorageFailure = false
        var failures = 0
        work.save({
            started.countDown()
            release.await()
            reachedStorageFailure = true
            throw IOException("Storage full")
        }) { failures++ }
        assertTrue(started.await(5, SECONDS))
        work.close()
        release.countDown()
        nextDelivery().run()
        assertTrue(reachedStorageFailure)
        assertEquals(1, failures)
    }

    @Test fun hiddenProgressDropsQueuedPreviewEmptyAndErrorBeforeDismissListenerRuns() {
        for (outcome in listOf<Result<String?>>(Result.success("bitmap"), Result.success(null), Result.failure(IOException()))) {
            var showing = true
            val discarded = mutableListOf<String?>()
            work.compose<String?>({ showing }, { discarded.add(it) }, { outcome.getOrThrow() }) {
                fail("Presented a result after progress was dismissed")
            }
            val delivery = nextDelivery()
            showing = false // System Back/outside has hidden the window; OnDismiss hasn't cancelled work yet.
            delivery.run()
            assertEquals(if (outcome.isSuccess) listOf(outcome.getOrNull()) else emptyList(), discarded)
            work.cancelComposition()
        }
    }
}
