package com.locusable.ginkgo.update

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.time.LocalDate
import java.util.concurrent.Executor
import java.util.concurrent.Executors

internal data class CheckedRelease(val release: ReleaseUpdate, val newer: Boolean, val apk: File?)
internal typealias CheckCallback = (Result<CheckedRelease?>) -> Unit

internal interface CheckStore {
    fun days(): Set<String>
    fun finish(days: Set<String>, result: Result<CheckedRelease?>)
    fun restore(): CheckedRelease?
    fun consume()
}

/** Only the UI thread manages subscribers; the serial worker owns the store and all release I/O. */
internal class UpdateChecks(
    private val store: CheckStore, private val latest: () -> CheckedRelease?,
    private val worker: Executor, private val main: Executor, private val today: () -> LocalDate = LocalDate::now,
) {
    private var pending: CheckedRelease? = null
    private var restore = true
    private var running = false
    private var suppressOffer = false
    var onAvailable: (() -> Unit)? = null
    private var onManualResult: CheckCallback? = null

    fun check(callback: CheckCallback? = null) {
        if (callback != null) { onManualResult = callback; suppressOffer = false }
        if (running) return
        running = true
        suppressOffer = false
        val manualRequest = callback != null
        worker.execute {
            val saved = if (restore) try { store.restore() } catch (_: Exception) { null } else null
            restore = false
            val date = today()
            val days = store.days()
            val attempt = if (!manualRequest && date.toString() in days) null else {
                val result = try { Result.success(latest()) } catch (e: Exception) { Result.failure(e) }
                store.finish(recentCheckDays(days, date), result)
                result
            }
            main.execute {
                running = false
                if (saved != null) pending = saved
                val manual = onManualResult
                // A manual tap may join a resume that only read the already-checked date.
                if (attempt == null && manual != null) { check(manual); return@execute }
                onManualResult = null
                if (attempt?.isSuccess == true) pending = attempt.getOrNull()?.takeIf { it.newer }
                if (suppressOffer && pending != null) {
                    pending = null
                    worker.execute(store::consume)
                }
                if (attempt != null) manual?.invoke(attempt)
                onAvailable?.invoke()
            }
        }
    }

    fun unsubscribe(callback: CheckCallback, cancelled: Boolean) {
        if (onManualResult !== callback) return
        onManualResult = null
        if (cancelled) suppressOffer = true
    }

    fun takeOffer(ready: Boolean): CheckedRelease? {
        if (!ready || running) return null
        val offer = pending ?: return null
        pending = null
        worker.execute(store::consume)
        return offer
    }

    companion object {
        private var instance: UpdateChecks? = null
        fun get(context: Context): UpdateChecks = instance ?: run {
            val app = context.applicationContext
            val client = ReleaseUpdateClient(app)
            fun verify(release: ReleaseUpdate): CheckedRelease {
                val newer = release.versionCode > client.installedCode()
                return CheckedRelease(release, newer, if (newer) client.verifiedCachedApk(release) else null)
            }
            val handler = Handler(Looper.getMainLooper())
            UpdateChecks(SavedChecks(app, ::verify), { client.latest()?.let(::verify) },
                Executors.newSingleThreadExecutor(), Executor { handler.post(it) }).also { instance = it }
        }
    }
}

private class SavedChecks(context: Context, private val verify: (ReleaseUpdate) -> CheckedRelease) : CheckStore {
    private val prefs by lazy { context.getSharedPreferences("update_checks", Context.MODE_PRIVATE) }
    override fun days(): Set<String> = prefs.getStringSet("days", emptySet()).orEmpty()

    override fun finish(days: Set<String>, result: Result<CheckedRelease?>) {
        val edit = prefs.edit().putStringSet("days", days)
        if (result.isSuccess) {
            val r = result.getOrNull()?.takeIf { it.newer }?.release
            if (r == null) edit.remove("pending") else edit.putString("pending", JSONObject()
                .put("code", r.versionCode).put("name", r.versionName).put("notes", r.notes)
                .put("url", r.apkUrl.toString()).put("size", r.apkBytes).put("sha", r.sha256).toString())
        }
        edit.apply()
    }

    override fun restore(): CheckedRelease? {
        val json = prefs.getString("pending", null)?.let(::JSONObject) ?: return null
        return verify(ReleaseUpdate(json.getLong("code"), json.getString("name"), json.getString("notes"),
            URI(json.getString("url")), json.getLong("size"), json.getString("sha"))).takeIf { it.newer }
    }

    override fun consume() { prefs.edit().remove("pending").apply() }
}

internal fun recentCheckDays(previous: Set<String>, today: LocalDate): Set<String> {
    val first = today.minusDays(7).toString()
    val last = today.plusDays(7).toString()
    return (previous + today.toString()).filterTo(mutableSetOf()) { it in first..last }
}
