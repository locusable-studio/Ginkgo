package com.locusable.ginkgo.shelf.weread

import android.content.Context
import com.locusable.ginkgo.shelf.BookOwner
import com.locusable.ginkgo.shelf.ReadingHistory

/** Recency is separate from the calendar; never change the old preference file used for migration. */
internal class WeReadOpenHistory(context: Context) {
    private val recent by lazy {
        context.getSharedPreferences("weread_recency", Context.MODE_PRIVATE).also { recent ->
            synchronized(recent) {
                if (!recent.contains("initialized")) {
                    val edit = recent.edit()
                    val old = context.getSharedPreferences("weread_open_times", Context.MODE_PRIVATE).all
                    (old["account"] as? String)?.let { edit.putString("account", it) }
                    old.forEach { (key, time) -> if (key.startsWith("book:") && time is Long) edit.putLong(key, time) }
                    edit.putBoolean("initialized", true).apply()
                }
            }
        }
    }
    private val calendar by lazy { ReadingHistory.get(context) }

    fun times(account: String?): Map<String, Long> {
        if (account == null || recent.getString("account", null) != account) return emptyMap()
        return recent.all.mapNotNull { (key, time) ->
            if (key.startsWith("book:")) (time as? Long)?.let { key.removePrefix("book:") to it } else null
        }.toMap()
    }

    fun record(account: String, bookId: String, title: String, requestedAt: Long) {
        calendar.record(BookOwner.weRead(account), bookId, title, null, requestedAt)
        val edit = recent.edit()
        if (recent.getString("account", null) != account) edit.clear()
        edit.putBoolean("initialized", true).putString("account", account).putLong("book:$bookId", requestedAt).apply()
    }

    fun clearRecency() = recent.edit().clear().putBoolean("initialized", true).apply()

    fun forget(account: String?) {
        clearRecency()
        if (account != null) calendar.submit { it.forgetWeRead(account) }
    }
}
