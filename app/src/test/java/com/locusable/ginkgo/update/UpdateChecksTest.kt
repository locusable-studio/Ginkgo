package com.locusable.ginkgo.update

import org.junit.Assert.*
import org.junit.Test
import java.net.URI
import java.time.LocalDate
import java.util.concurrent.Executor

class UpdateChecksTest {
    private val tasks = ArrayDeque<Runnable>()
    private val worker = Executor { tasks.addLast(it) }
    private fun finish() { while (!tasks.isEmpty()) tasks.removeFirst().run() }
    private val update = CheckedRelease(ReleaseUpdate(2, "2", "notes", URI("https://example.invalid/a"), 1, "digest"), true, null)
    private var date = LocalDate.of(2026, 12, 2)
    private var calls = 0
    private var fail = false
    private val store = object : CheckStore {
        var dates = emptySet<String>()
        var saved: CheckedRelease? = null
        override fun days() = dates
        override fun finish(days: Set<String>, result: Result<CheckedRelease?>) {
            dates = days
            if (result.isSuccess) saved = result.getOrNull()?.takeIf { it.newer }
        }
        override fun restore() = saved
        override fun consume() { saved = null }
    }
    private fun flow() = UpdateChecks(store, { calls++; if (fail) error("offline"); update }, worker, Executor { it.run() }) { date }

    @Test fun manualTapSharesDailyRequestAndLeavingDoesNotDiscardOffer() {
        val service = flow()
        val listener: CheckCallback = { error("Detached activity was notified") }
        service.check(); service.check(listener); service.unsubscribe(listener, cancelled = false)
        finish()
        assertEquals(1, calls)
        assertNull(service.takeOffer(false))
        val restarted = flow(); restarted.check(); finish()
        assertEquals(1, calls)
        assertEquals(update, restarted.takeOffer(true)); finish()
        assertNull(store.saved)
        assertNull(restarted.takeOffer(true))
    }

    @Test fun failureIsRateLimitedAcrossRestartAndClockRollbackButManualCanRetry() {
        fail = true
        val service = flow(); service.check(); finish()
        assertNull(service.takeOffer(true))
        flow().check(); finish(); assertEquals(1, calls)
        date = date.plusDays(1); service.check(); finish(); assertEquals(2, calls)
        date = date.minusDays(1); service.check(); finish(); assertEquals(2, calls)
        var errorShown = false
        service.check { errorShown = it.isFailure }; finish()
        assertTrue(errorShown); assertEquals(3, calls)
    }

    @Test fun manualTapDuringCacheOnlyResumeStillMakesExactlyOneFreshRequest() {
        val service = flow(); service.check(); finish()
        var notified = false
        service.check(); service.check { notified = it.getOrNull() == update }; finish()
        assertTrue(notified); assertEquals(2, calls)
    }

    @Test fun cancellingAnInteractiveCheckDoesNotOpenAnotherWindow() {
        val service = flow(); val listener: CheckCallback = { error("Cancelled") }
        service.check(listener); service.unsubscribe(listener, cancelled = true); finish()
        assertNull(service.takeOffer(true)); assertNull(store.saved)
    }

    @Test fun overnightPendingIsNotDeliveredTwiceOrMistakenForProgress() {
        val service = flow(); service.check(); finish()
        date = date.plusDays(1); fail = true; service.check()
        assertNull(service.takeOffer(true)); finish()
        assertEquals(update, service.takeOffer(true)); assertNull(service.takeOffer(true))
    }

    @Test fun currentOrMissingReleaseNeverOffersAnUpdate() {
        for (result in listOf(update.copy(newer = false), null)) {
            val service = UpdateChecks(store, { result }, worker, Executor { it.run() }) { date }
            date = date.plusDays(1); service.check(); finish(); assertNull(service.takeOffer(true)); assertNull(store.saved)
        }
    }
}
