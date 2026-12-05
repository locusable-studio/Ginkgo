package com.locusable.ginkgo.shelf

import android.content.Context
import android.content.ContextWrapper
import com.locusable.ginkgo.shelf.weread.WeReadSnapshot
import com.locusable.ginkgo.shelf.weread.WeReadStore
import com.locusable.ginkgo.shelf.weread.WeReadWeb
import java.nio.file.Files

internal fun verifyWeReadResetStore(context: Context) {
    val directory = Files.createTempDirectory(context.cacheDir.toPath(), "weread-reset-").toFile()
    val isolated = object : ContextWrapper(context) {
        override fun getNoBackupFilesDir() = directory
    }
    try {
        val account = "test-reader"
        val session = WeReadWeb.Session(account, mapOf("wr_vid" to account, "wr_skey" to "test-token"))
        val readings = mapOf("book" to BookReading(40, null))
        val before = WeReadStore(isolated)
        before.save(WeReadSnapshot(account, session))
        before.saveProfile(account, WeReadWeb.Profile("Reader", null))
        before.saveReadings(account, readings)
        check(before.load().session?.cookies == session.cookies)
        before.saveSignedOut(pendingClearAccount = account)

        val restarted = WeReadStore(isolated)
        val pending = restarted.load()
        check(pending.pendingClearAccount == account && pending.account == null && pending.session == null)
        check(restarted.loadProfile(account)?.name == "Reader" && restarted.loadReadings(account) == readings)
        check("test-token" !in directory.resolve("weread-private/snapshot-v1").readText())

        restarted.clearAccountCaches()
        restarted.saveSignedOut(pendingClearAccount = null)
        val finished = WeReadStore(isolated)
        check(finished.load().pendingClearAccount == null)
        check(finished.loadProfile(account) == null && finished.loadReadings(account).isEmpty())
    } finally {
        directory.deleteRecursively()
    }
}
