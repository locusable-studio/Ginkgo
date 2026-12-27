package com.locusable.ginkgo.wallpaper

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Point
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.ImageView
import android.widget.Toast
import com.locusable.ginkgo.settings.InkPreferences
import com.locusable.ginkgo.shelf.LocalShelfReading
import com.locusable.ginkgo.shelf.ShelfEntry
import com.locusable.ginkgo.shelf.cover.ShelfCovers
import com.locusable.ginkgo.shelf.local.DuokanBookLink
import com.locusable.ginkgo.shelf.local.FolderAccess
import com.locusable.ginkgo.shelf.recentShelfBooks
import com.locusable.ginkgo.shelf.weread.WeReadController
import com.locusable.ginkgo.shelf.weread.WeReadCovers
import com.locusable.ginkgo.shelf.weread.WeReadEntry
import com.locusable.ginkgo.shelf.weread.WeReadOpenHistory
import com.locusable.ginkgo.ui.PaperDialogHeader
import com.locusable.ginkgo.ui.dp
import com.locusable.ginkgo.ui.paperDialog
import com.locusable.ginkgo.ui.paperDialogPanel
import com.locusable.ginkgo.ui.presentPaperDialog
import com.locusable.ginkgo.ui.showPaperDialog
import java.lang.ref.WeakReference
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** Owns the Settings export lifecycle without changing how ShelfWallpaper lays out covers. */
internal class WallpaperExport(
    private val activity: Activity,
    private val prefs: InkPreferences,
    private val weRead: WeReadController,
    private val history: WeReadOpenHistory,
    private val localCovers: ShelfCovers,
    private val onlineCovers: WeReadCovers,
    private val isSettingsActive: () -> Boolean,
    private val refreshLocalReading: ((LocalShelfReading?) -> Unit) -> Unit,
) {
    companion object {
        const val WRITE_PERMISSION_REQUEST = 112
    }

    private val work = Handler(Looper.getMainLooper()).let { handler -> WallpaperWork(Executor { handler.post(it) }) }
    private var dialog: Dialog? = null
    private var awaitingCache = false
    private var generation = 0
    private var resumePending = false
    private var closed = false

    private val active: Boolean get() = !closed && !activity.isFinishing && !activity.isDestroyed && isSettingsActive()

    @Suppress("DEPRECATION")
    fun request() {
        if (!active || dialog != null || awaitingCache || work.saving) return
        val sources = prefs.shelfSources
        if (!sources.local && !sources.weRead) {
            activity.showPaperDialog("未开启书架来源", "请先开启本地书架或微信读书。")
            return
        }
        if (Build.VERSION.SDK_INT < 29 && activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), WRITE_PERMISSION_REQUEST)
            return
        }
        if (!sources.weRead) return compose()
        val request = ++generation
        awaitingCache = true
        weRead.whenLoaded {
            if (request != generation) return@whenLoaded
            awaitingCache = false
            if (active) compose()
        }
    }

    fun onPermissionResult(granted: Boolean) {
        if (granted) {
            if (active) request() else resumePending = true
        } else {
            Toast.makeText(activity, "允许存储权限后才能导出壁纸", Toast.LENGTH_SHORT).show()
        }
    }

    fun resume() {
        if (!resumePending) return
        resumePending = false
        request()
    }

    fun pause() = cancel()

    fun leaveSettings() {
        resumePending = false
        cancel()
    }

    fun close() {
        closed = true
        leaveSettings()
        work.close()
    }

    @Suppress("DEPRECATION") // Use the full display, not the current app viewport.
    private fun compose() {
        val size = Point().also { activity.windowManager.defaultDisplay.getRealSize(it) }
        val sources = prefs.shelfSources
        val snapshot = weRead.snapshot.takeIf { sources.weRead }
        val hidden = prefs.hiddenBooks(snapshot?.account)
        val onlineOpened = history.times(snapshot?.account)
        val onlineCover = onlineCovers.wallpaperSource(snapshot?.account, snapshot?.session)
        val progress = activity.paperDialog()
        progress.setContentView(activity.paperDialogPanel().apply {
            addView(PaperDialogHeader(activity, "正在生成壁纸…", "取消生成壁纸", ::cancel))
        })
        dialog = progress
        progress.setOnDismissListener { if (dialog === progress) cancel() }
        activity.presentPaperDialog(progress)
        fun showing() = dialog === progress && progress.isShowing && active
        fun present(result: Result<Bitmap?>, localUnavailable: Boolean) {
            dialog = null
            progress.dismiss()
            result.fold(
                onSuccess = { image ->
                    when {
                        image != null -> showPreview(image)
                        localUnavailable -> activity.showPaperDialog("未能读取本地阅读记录", "请稍后重试。")
                        else -> activity.showPaperDialog("没有可用封面", "最近打开的书里没有可用封面。")
                    }
                },
                onFailure = { activity.showPaperDialog("未能生成壁纸", "请稍后重试。") },
            )
        }
        fun generate(local: LocalShelfReading?) {
            if (!showing()) return
            work.compose<Bitmap?>(
                progressShowing = ::showing,
                discard = { it?.recycle() },
                generate = {
                    val layout = ShelfWallpaper.layout(size.x, size.y)
                    val recent = recentShelfBooks(local?.books.orEmpty().filter { it.coverFormat != null }, snapshot?.shelf?.books.orEmpty(),
                        local?.opened.orEmpty(), onlineOpened, hidden, Int.MAX_VALUE)
                    val deadline = SystemClock.elapsedRealtime() + 15_000
                    ShelfWallpaper.composeRecent(layout, recent) { entry ->
                        when (entry) {
                            is ShelfEntry.Local -> FolderAccess.book(entry.item.location)?.takeIf { DuokanBookLink.idFor(it) == entry.item.bookId }
                                ?.let { localCovers.wallpaperCover(entry.item, layout.coverEdge) }
                            is ShelfEntry.Online -> (entry.entry as? WeReadEntry.Book)?.let { onlineCover(it, deadline) }
                        }
                    }
                },
                present = { present(it, localUnavailable = local == null) },
            )
        }
        if (sources.local) refreshLocalReading(::generate) else generate(LocalShelfReading())
    }

    private fun showPreview(bitmap: Bitmap) {
        val image = ImageView(activity).apply {
            adjustViewBounds = true
            maxHeight = activity.dp(resources.configuration.screenHeightDp / 2)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "书架壁纸预览"
            setImageBitmap(bitmap)
        }
        val preview = activity.showPaperDialog("壁纸预览", "保存位置：${ShelfWallpaper.saveDirectory}/", "保存", extraContent = image) {
            dialog = null
            save(bitmap)
        }
        dialog = preview
        preview.setOnDismissListener {
            image.setImageDrawable(null)
            if (dialog === preview) dialog = null
        }
    }

    private fun save(bitmap: Bitmap) {
        val context = activity.applicationContext
        val owner = WeakReference(this)
        work.save(write = { ShelfWallpaper.save(context, bitmap) }) {
            val foreground = owner.get()?.takeIf { it.active }
            if (foreground != null) foreground.activity.showPaperDialog("未能保存壁纸", "请检查存储空间后再试。")
            else Toast.makeText(context, "未能保存壁纸，请检查存储空间后再试。", Toast.LENGTH_LONG).show()
        }
    }

    private fun cancel() {
        generation++
        awaitingCache = false
        val oldDialog = dialog
        dialog = null
        work.cancelComposition()
        oldDialog?.dismiss()
    }
}

/** Main-thread controls. A preview belongs to its progress dialog; a confirmed write must drain on close. */
internal class WallpaperWork(
    private val main: Executor,
    private val worker: ExecutorService = Executors.newSingleThreadExecutor(),
) {
    private var composition: Future<*>? = null
    var saving = false
        private set

    fun <T> compose(progressShowing: () -> Boolean, discard: (T) -> Unit, generate: () -> T, present: (Result<T>) -> Unit) {
        composition = worker.submit {
            val result = runCatching(generate)
            main.execute {
                if (progressShowing()) {
                    composition = null
                    present(result)
                } else result.onSuccess(discard)
            }
        }
    }

    fun save(write: () -> Unit, onFailure: () -> Unit) {
        if (saving) return
        saving = true
        worker.execute {
            val failed = runCatching(write).isFailure
            main.execute {
                saving = false
                if (failed) onFailure()
            }
        }
    }

    fun cancelComposition() {
        composition?.cancel(true)
        composition = null
    }

    fun close() {
        cancelComposition()
        worker.shutdown() // Do not interrupt or remove a confirmed save, even if it hasn't started.
    }
}
