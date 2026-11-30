package com.locusable.ginkgo.shelf.weread

import android.content.Context
import com.locusable.ginkgo.shelf.DailyBookOpens
import java.time.LocalDate

/** Local open history for the current WeRead account. */
internal class WeReadOpenHistory(context: Context) {
    private val prefs = context.getSharedPreferences("weread_open_times", Context.MODE_PRIVATE)
    private val dailyOpens = DailyBookOpens(prefs)

    fun times(account: String?): Map<String, Long> {
        if (account == null || prefs.getString("account", null) != account) return emptyMap()
        return prefs.all.mapNotNull { (key, time) ->
            if (key.startsWith("book:")) (time as? Long)?.let { key.removePrefix("book:") to it } else null
        }.toMap()
    }

    fun dailyBookCounts(account: String?, today: LocalDate): List<Int>? =
        if (account != null && prefs.getString("account", null) == account) dailyOpens.counts(today) else null

    fun record(account: String, bookId: String, requestedAt: Long) {
        val edit = prefs.edit()
        val changedAccount = prefs.getString("account", null) != account
        if (changedAccount) edit.clear().putString("account", account)
        dailyOpens.request(edit, bookId, requestedAt, reset = changedAccount)
        edit.putLong("book:$bookId", requestedAt).apply()
    }

    fun confirm(account: String, books: List<WeReadEntry.Book>) {
        if (prefs.getString("account", null) != account) return
        dailyOpens.confirm(books.associate { it.id to it.readAtMillis }, System.currentTimeMillis())
    }

    fun clear() = prefs.edit().clear().apply()
}
