package com.locusable.ginkgo.ui.page

import com.locusable.ginkgo.settings.ShelfSources
import com.locusable.ginkgo.ui.volumeTitle
import com.locusable.ginkgo.shelf.matchesDayRequest
import com.locusable.ginkgo.shelf.weread.WeReadController.Notice
import com.locusable.ginkgo.shelf.weread.WeReadController.State
import com.locusable.ginkgo.shelf.weread.WeReadShelf
import com.locusable.ginkgo.shelf.weread.WeReadSnapshot
import org.junit.Assert.*
import org.junit.Test

class ReadingInteractionTest {
    private val shelf = WeReadShelf(emptyList(), listOf(WeReadShelf.Archive("1", "分组", emptyList())))
    private val original = WeReadSnapshot("A", null, shelf)

    @Test fun restoreNeverOpensTheSameGroupIdForAnotherAccount() {
        val saved = ShelfReturnFolder(emptyList(), "1", "A", emptyMap())
        assertEquals("1", saved.groupIn(original))
        assertNull(saved.groupIn(WeReadSnapshot("B", null, shelf)))
        assertNull(saved.groupIn(WeReadSnapshot("A", null, WeReadShelf(emptyList(), null))))
        assertNull(saved.groupIn(WeReadSnapshot()))
    }

    @Test fun openDayRejectsResultsFromBeforeShelfReconciliationButNotACookieOnlyRefresh() {
        val both = ShelfSources(true, true)
        val local = ShelfSources(true, false)
        val changed = WeReadSnapshot("A", null, WeReadShelf(emptyList(), null))
        assertFalse(original.matchesDayRequest(changed, both, both))
        assertTrue(original.matchesDayRequest(WeReadSnapshot("A", null, shelf), both, both))
        assertFalse(original.matchesDayRequest(WeReadSnapshot("B", null, shelf), both, both))
        assertFalse(original.matchesDayRequest(original, both, local))
        assertTrue(original.matchesDayRequest(changed, local, local))
    }

    @Test fun volumeNumbersRemainDistinctAfterTruncatingTheSeriesTitle() {
        assertEquals("远行手札" to "第02卷", volumeTitle("远行手札 - 第02卷"))
        assertEquals("远行手札" to "第二册", volumeTitle("远行手札　— 第二册 "))
        assertNull(volumeTitle("第02卷"))
        assertNull(volumeTitle("远行手札 第二卷 后记"))
    }

    @Test fun accountStatusDistinguishesExpiredCacheFromFreshLoginAndUnsavedSession() {
        fun status(signedIn: Boolean, cached: Boolean, failed: Boolean = false) =
            accountRow(State.IDLE, null, signedIn, false, false, null, cached, failed)
        assertEquals("扫码登录", status(false, false).detail)
        assertTrue(status(false, true).detail.contains("失效"))
        assertEquals("已登录", status(true, true).detail)
        assertTrue(status(true, true, true).retrySync)
        assertFalse(status(false, true, true).retrySync)
    }

    @Test fun busyAccountIsNotActionableAndSyncFailureAllowsRetryWithoutHidingLogout() {
        val busy = accountRow(State.SYNCING, null, true, false, false, null)
        assertFalse(busy.enabled)
        assertTrue(busy.title.contains("同步中"))
        val failed = accountRow(State.IDLE, Notice.SYNC_FAILED, true, false, false, null)
        assertTrue(failed.enabled && failed.retrySync)
        assertFalse(accountRow(State.IDLE, Notice.SYNC_FAILED, false, false, false, null).retrySync)
    }

    @Test fun failedForgetShowsRetryInsteadOfImplyingThatTheSessionWasCleared() {
        assertFalse(accountRow(State.SAVING, null, true, true, false, null).enabled)
        val signedIn = accountRow(State.IDLE, null, true, false, true, null)
        assertTrue(signedIn.enabled && signedIn.title.contains("退出失败"))
        assertTrue(accountRow(State.IDLE, null, false, false, true, null).title.contains("清除失败"))
    }
}
