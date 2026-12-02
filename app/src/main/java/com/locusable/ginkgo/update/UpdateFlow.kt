package com.locusable.ginkgo.update

import android.app.Activity
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.AndroidRuntimeException
import android.view.View
import com.locusable.ginkgo.ui.showPaperDialog
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.Future

internal class UpdateFlow(private val activity: Activity) {
    private val client = ReleaseUpdateClient(activity.applicationContext)
    private val worker = Executors.newSingleThreadExecutor()
    private var job: Future<*>? = null
    private var dialog: Dialog? = null
    private val checks = UpdateChecks.get(activity)
    private var foreground = false
    var awaitingPermission: String? = null

    private val manualResult: CheckCallback = { result ->
        val progress = dialog
        if (progress != null && !progress.isShowing) {
            // The close tap can reach the window before its queued OnDismissListener runs.
            checks.takeOffer(true)
        } else if (progress != null) {
            dialog = null
            progress.dismiss()
            when {
                result.isFailure -> message("无法检查更新", "请检查网络连接后重试。")
                result.getOrNull() == null -> message("暂时无法检查更新", "当前正式发布尚未提供应用内更新信息。")
                result.getOrNull()?.newer == false -> message("已是最新版本", "当前没有可用的正式更新。")
            }
        }
    }
    private val available: () -> Unit = { showPendingOffer() }

    fun check() {
        dismissInteractive()
        val progress = activity.showPaperDialog("正在检查更新", "正在读取 GitHub 上的正式发布。", closeLabel = "关闭并取消检查")
        dialog = progress
        progress.setOnDismissListener {
            if (dialog === progress) {
                dialog = null
                checks.unsubscribe(manualResult, cancelled = true)
            }
        }
        checks.check(manualResult)
    }

    fun showPendingOffer() {
        val ready = foreground && activity.hasWindowFocus() && !activity.isFinishing && !activity.isDestroyed && dialog?.isShowing != true
        checks.takeOffer(ready)?.let { offer(it.release, it.apk) }
    }

    private fun offer(release: ReleaseUpdate, cachedApk: File?) {
        val notes = release.notes.lineSequence().map { it.trimEnd() }
            .filterNot { it.startsWith("# ") || it.startsWith("## ") }
            .joinToString("\n") { if (it.startsWith("- ")) "• ${it.removePrefix("- ")}" else it }
            .replace("**", "").trim()
        val version = "${release.versionName} (${release.versionCode})"
        val action = if (cachedApk == null) "下载更新" else "安装更新"
        dialog = activity.showPaperDialog("发现新版本", version, action, scrollableDetails = notes) {
            if (cachedApk == null) download(release) else requestInstall(cachedApk)
        }
    }

    private fun download(release: ReleaseUpdate) {
        val progress = UpdateDownloadProgress(activity)
        task("下载更新", "完成校验后将打开系统安装界面。", "无法下载更新", "下载或校验失败，请稍后重试。",
            extraContent = progress,
            work = { activeDialog ->
                client.download(release) { percent ->
                    activity.runOnUiThread {
                        if (dialog === activeDialog && activeDialog.isShowing) progress.show(percent)
                    }
                }
            },
            onResult = ::requestInstall,
        )
    }

    private fun requestInstall(apk: File) {
        if (!apk.isFile) {
            message("无法安装更新", "下载的 APK 已不可用，请重新检查更新。")
            return
        }
        if (activity.packageManager.canRequestPackageInstalls()) {
            install(apk)
            return
        }
        dialog = activity.showPaperDialog("允许安装更新", "请在系统设置中允许 Ginkgo 安装应用，返回后即可继续。", "前往设置") {
            awaitingPermission = apk.name
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", activity.packageName, null))
            if (launchError(intent) != null) {
                awaitingPermission = null
                install(apk, afterSettingsFailure = true)
            }
        }
    }

    fun resume() {
        foreground = true
        checks.onAvailable = available
        val name = awaitingPermission
        if (name == null) {
            checks.check()
            return
        }
        awaitingPermission = null
        if (!activity.packageManager.canRequestPackageInstalls()) return
        val apk = UpdateApks.file(activity, name)
        if (apk == null) message("无法安装更新", "下载的 APK 已不可用，请重新检查更新。") else install(apk)
    }

    private fun install(apk: File, afterSettingsFailure: Boolean = false) {
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(UpdateApks.uri(activity, apk), UPDATE_APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        @Suppress("DEPRECATION")
        val installer = activity.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY)
            .firstOrNull()?.activityInfo
        val error = if (installer == null) {
            "系统安装器不可用。"
        } else {
            intent.component = ComponentName(installer.packageName, installer.name)
            launchError(intent)
        }
        if (error != null) {
            val hint = if (afterSettingsFailure) "请在系统设置中手动授权，或安装官方发布的 APK。" else ""
            message("无法安装更新", error + hint)
        }
    }

    private fun launchError(intent: Intent): String? = try {
        activity.startActivity(intent)
        null
    } catch (_: ActivityNotFoundException) {
        "系统安装界面不可用。"
    } catch (_: SecurityException) {
        "系统没有允许 Ginkgo 安装应用。"
    } catch (_: AndroidRuntimeException) {
        "系统安装界面不可用。"
    }

    private fun message(title: String, text: String) {
        dialog = activity.showPaperDialog(title, text)
    }

    private fun <T> task(
        title: String,
        text: String,
        errorTitle: String,
        errorText: String,
        extraContent: View? = null,
        work: (Dialog) -> T,
        onResult: (T) -> Unit,
    ) {
        cancelInteractive()
        val progress = activity.showPaperDialog(title, text, extraContent = extraContent, closeLabel = "关闭并取消任务")
        dialog = progress
        progress.setOnDismissListener { if (dialog === progress) cancelInteractive() }
        job = worker.submit {
            val result = try { Result.success(work(progress)) } catch (e: Exception) { Result.failure(e) }
            activity.runOnUiThread {
                if (dialog === progress && progress.isShowing) {
                    job = null
                    dialog = null
                    progress.dismiss()
                    result.fold(onResult) { message(errorTitle, errorText) }
                }
            }
        }
    }

    fun pause() {
        foreground = false
        if (checks.onAvailable === available) checks.onAvailable = null
        dismissInteractive()
    }

    fun dismissInteractive() {
        checks.unsubscribe(manualResult, cancelled = false)
        cancelInteractive()
    }

    private fun cancelInteractive() {
        job?.cancel(true)
        job = null
        val previous = dialog
        dialog = null
        previous?.dismiss()
    }

    fun close() {
        pause()
        worker.shutdownNow()
    }
}
