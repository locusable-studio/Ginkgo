package com.locusable.ginkgo.settings

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.locusable.ginkgo.shelf.BookOwner
import com.locusable.ginkgo.shelf.ReadingHistory
import com.locusable.ginkgo.shelf.HiddenBooks
import com.locusable.ginkgo.shelf.ShelfEntry
import com.locusable.ginkgo.shelf.ShelfPosition
import com.locusable.ginkgo.shelf.ShelfPositionOverrides
import com.locusable.ginkgo.shelf.ShelfPositions
import com.locusable.ginkgo.shelf.local.FolderLocation

internal data class ShelfSources(val local: Boolean, val weRead: Boolean)

internal class InkPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("ink", Context.MODE_PRIVATE)
    val calendar by lazy { ReadingHistory.get(context) }

    init {
        if (prefs.contains("recent_files") || prefs.contains("recent_expanded")) {
            prefs.edit().remove("recent_files").remove("recent_expanded").apply()
        }
        // The shelf no longer uses the former custom directory or its persisted tree grant.
        prefs.getString("folder_uri", null)?.let { old ->
            val uri = Uri.parse(old)
            if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
                try {
                    context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: SecurityException) {
                    // The old grant may already have been revoked.
                }
            }
            prefs.edit().remove("folder_uri").remove("folder_name").apply()
        }
    }

    var showAppsTab: Boolean
        get() = prefs.getBoolean("show_apps_tab", false)
        set(value) { prefs.edit().putBoolean("show_apps_tab", value).apply() }

    var showShelfTab: Boolean
        get() = prefs.getBoolean("show_shelf_tab",
            prefs.getBoolean("show_folder_tab", true) || prefs.getBoolean("show_weread_tab", true))
        set(value) { prefs.edit().putBoolean("show_shelf_tab", value).apply() }

    var shelfSources: ShelfSources
        get() = ShelfSources(prefs.getBoolean("shelf_source_local", true), prefs.getBoolean("shelf_source_weread", true))
        set(value) {
            prefs.edit().putBoolean("shelf_source_local", value.local).putBoolean("shelf_source_weread", value.weRead).apply()
        }

    var showAboutTab: Boolean
        get() = prefs.getBoolean("show_about_tab", true)
        set(value) { prefs.edit().putBoolean("show_about_tab", value).apply() }

    fun recordBookOpen(location: FolderLocation, bookId: String, title: String, size: Long) {
        calendar.record(BookOwner.local, bookId, title, location.id, System.currentTimeMillis(), size)
    }

    fun hiddenBooks(account: String?) = HiddenBooks(
        prefs.getStringSet("home_hidden_local", null).orEmpty(),
        account?.let { prefs.getStringSet(onlineHiddenKey(it), null) }.orEmpty(),
    )

    fun shelfPositions(account: String?): ShelfPositions {
        fun overrides(local: Boolean, folder: Boolean): ShelfPositionOverrides {
            val (pinned, sunk) = shelfPositionKeys(local, folder, account) ?: return ShelfPositionOverrides()
            return ShelfPositionOverrides(prefs.getStringSet(pinned, null).orEmpty(), prefs.getStringSet(sunk, null).orEmpty())
        }
        return ShelfPositions(
            localBooks = overrides(local = true, folder = false), onlineBooks = overrides(local = false, folder = false),
            localFolders = overrides(local = true, folder = true), onlineFolders = overrides(local = false, folder = true),
        )
    }

    fun setShelfPosition(entry: ShelfEntry, account: String?, position: ShelfPosition) {
        val (pinnedKey, sunkKey) = shelfPositionKeys(entry is ShelfEntry.Local, entry.directory, account) ?: return
        val editor = prefs.edit()
        fun set(key: String, enabled: Boolean) {
            val before = prefs.getStringSet(key, null).orEmpty()
            if ((entry.id in before) == enabled) return
            val after = if (enabled) before + entry.id else before - entry.id
            if (after.isEmpty()) editor.remove(key) else editor.putStringSet(key, after)
        }
        set(pinnedKey, position == ShelfPosition.PINNED)
        set(sunkKey, position == ShelfPosition.SUNK)
        editor.apply()
    }

    private fun shelfPositionKeys(local: Boolean, folder: Boolean, account: String?): Pair<String, String>? = when {
        local && folder -> "shelf_pinned_local_folder" to "shelf_sunk_local_folder"
        local -> "shelf_pinned_local" to "home_hidden_local"
        account == null -> null
        folder -> "shelf_pinned_weread_folder:$account" to "shelf_sunk_weread_folder:$account"
        else -> "shelf_pinned_weread:$account" to onlineHiddenKey(account)
    }

    private fun onlineHiddenKey(account: String) = "home_hidden_weread:$account"

    fun pinned() = prefs.getString("pins", "").orEmpty().lineSequence().filter { it.isNotEmpty() }.toList()

    fun savePins(keys: List<String>) = prefs.edit().putString("pins", keys.joinToString("\n")).apply()
}
