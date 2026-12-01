package com.locusable.ginkgo.wallpaper

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import com.locusable.ginkgo.settings.InkPreferences
import com.locusable.ginkgo.shelf.ShelfEntry
import com.locusable.ginkgo.shelf.cover.ShelfCovers
import com.locusable.ginkgo.shelf.local.FolderAccess
import com.locusable.ginkgo.shelf.recentShelfBooks
import com.locusable.ginkgo.shelf.weread.WeReadController
import com.locusable.ginkgo.shelf.weread.WeReadCovers
import com.locusable.ginkgo.shelf.weread.WeReadEntry
import com.locusable.ginkgo.shelf.weread.WeReadOpenHistory
import com.locusable.ginkgo.ui.DIALOG_TITLE_SP
import com.locusable.ginkgo.ui.SECTION_GAP_DP
import com.locusable.ginkgo.ui.dp
import com.locusable.ginkgo.ui.gap
import com.locusable.ginkgo.ui.label
import com.locusable.ginkgo.ui.paperButton
import com.locusable.ginkgo.ui.paperDialog
import com.locusable.ginkgo.ui.paperDialogPanel
import com.locusable.ginkgo.ui.presentPaperDialog
import com.locusable.ginkgo.ui.showPaperDialog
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
    private val canReadLocalBooks: () -> Boolean,
) {
    companion object {
        const val WRITE_PERMISSION_REQUEST = 112
    }

    private val worker = Executors.newSingleThreadExecutor()
    private var dialog: Dialog? = null
    private var composition: Future<*>? = null
    private var saving = false
    private var awaitingCache = false
    private var generation = 0
    private var resumePending = false
    private var closed = false

    private val active: Boolean get() = !closed && !activity.isDestroyed && isSettingsActive()

    @Suppress("DEPRECATION")
    fun request() {
        if (!active || dialog != null || awaitingCache || saving) return
        if (Build.VERSION.SDK_INT < 29 && activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), WRITE_PERMISSION_REQUEST)
            return
        }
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
        worker.shutdownNow()
    }

    @Suppress("DEPRECATION") // Use the full display, not the current app viewport.
    private fun compose() {
        val size = Point().also { activity.windowManager.defaultDisplay.getRealSize(it) }
        val snapshot = weRead.snapshot
        val hidden = prefs.hiddenBooks(snapshot.account)
        val localOpened = if (canReadLocalBooks()) prefs.folderOpenTimes() - hidden.local else emptyMap()
        val onlineOpened = history.times(snapshot.account)
        val onlineCover = onlineCovers.wallpaperSource(snapshot.account, snapshot.session)
        val progress = activity.paperDialog()
        progress.setContentView(activity.paperDialogPanel().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(activity.label("正在生成壁纸…", DIALOG_TITLE_SP, face = Typeface.DEFAULT_BOLD).apply { gravity = Gravity.CENTER })
            gap(SECTION_GAP_DP)
            addView(activity.paperButton("取消", primary = false, click = ::cancel),
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        })
        dialog = progress
        progress.setOnDismissListener { if (dialog === progress) cancel() }
        activity.presentPaperDialog(progress)
        composition = worker.submit {
            val result = runCatching {
                val layout = ShelfWallpaper.layout(size.x, size.y)
                val localBooks = FolderAccess.recentBooks(localOpened, Int.MAX_VALUE).filter { it.coverFormat != null }
                val recent = recentShelfBooks(localBooks, snapshot.shelf?.books.orEmpty(),
                    localOpened, onlineOpened, hidden, Int.MAX_VALUE)
                val deadline = SystemClock.elapsedRealtime() + 15_000
                ShelfWallpaper.composeRecent(layout, recent) { entry ->
                    when (entry) {
                        is ShelfEntry.Local -> localCovers.wallpaperCover(entry.item, layout.coverEdge)
                        is ShelfEntry.Online -> (entry.entry as? WeReadEntry.Book)?.let { onlineCover(it, deadline) }
                    }
                }
            }
            activity.runOnUiThread {
                if (dialog !== progress || !active) {
                    result.getOrNull()?.recycle()
                    return@runOnUiThread
                }
                dialog = null
                composition = null
                progress.dismiss()
                result.fold(
                    onSuccess = { image ->
                        if (image == null) activity.showPaperDialog("没有可用封面", "最近打开的书里没有可用封面。", "知道了")
                        else showPreview(image)
                    },
                    onFailure = { activity.showPaperDialog("未能生成壁纸", "请稍后重试。", "知道了") },
                )
            }
        }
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
        if (saving) return
        saving = true
        val context = activity.applicationContext
        worker.execute {
            val failed = runCatching { ShelfWallpaper.save(context, bitmap) }.isFailure
            activity.runOnUiThread {
                saving = false
                if (failed && active) {
                    activity.showPaperDialog("未能保存壁纸", "请检查存储空间后再试。", "知道了")
                }
            }
        }
    }

    private fun cancel() {
        generation++
        awaitingCache = false
        val oldDialog = dialog
        dialog = null
        composition?.cancel(true)
        composition = null
        oldDialog?.dismiss()
    }
}
