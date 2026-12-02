package com.locusable.ginkgo.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/** Created on first visit to Apps. Package changes invalidate the list even while the page is hidden. */
internal class AppListCache(
    private val context: Context, private val catalog: AppCatalog,
    private val visible: () -> Boolean, private val changed: () -> Unit,
) {
    var entries: List<AppEntry>? = null
        private set
    var unavailable = false
        private set
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var dirty = true
    private var loading = false
    private var closed = false
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            dirty = true
            refresh()
        }
    }

    init {
        // Only protected system broadcasts, including on Android 14+.
        context.registerReceiver(receiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        })
    }

    fun refresh() {
        if (closed || !visible() || loading || !dirty) return
        dirty = false
        loading = true
        worker.execute {
            val result = try { catalog.apps() } catch (_: RuntimeException) { null }
            main.post {
                if (closed) return@post
                loading = false
                if (dirty || !visible()) {
                    dirty = true
                    refresh()
                    return@post
                }
                unavailable = result == null
                if (result != null) entries = result else dirty = true // Retry on next visit, not in a loop.
                changed() // A package may have changed only its icon.
            }
        }
    }

    fun close() {
        closed = true
        context.unregisterReceiver(receiver)
        worker.shutdownNow()
    }
}
