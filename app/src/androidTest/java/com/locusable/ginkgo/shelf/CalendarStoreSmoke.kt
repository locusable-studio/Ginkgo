package com.locusable.ginkgo.shelf

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import com.locusable.ginkgo.settings.ShelfSources
import java.time.LocalDate
import java.util.UUID

/** Run after installing the androidTest APK:
 * adb shell am instrument -w com.locusable.ginkgo.test/com.locusable.ginkgo.shelf.CalendarStoreSmoke
 * Uses only uniquely named test files; never opens or modifies the launcher's actual history.
 */
class CalendarStoreSmoke : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val prefix = "calendar-test-${UUID.randomUUID()}-"
        val isolated = object : ContextWrapper(targetContext) {
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences(prefix + name, mode)
        }
        val name = prefix + "reading-calendar.db"
        val result = runCatching { verifyStore(isolated, name) }
        targetContext.deleteDatabase(name)
        for (name in listOf("folder_open_times", "weread_open_times")) targetContext.deleteSharedPreferences(prefix + name)
        finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED, Bundle().apply {
            putString("stream", result.exceptionOrNull()?.stackTraceToString() ?: "Calendar migration, reconciliation and recording passed.\n")
        })
    }

    private fun verifyStore(context: Context, databaseName: String) {
        val today = LocalDate.of(2026, 12, 1)
        val day = today.toEpochDay()
        val past = day - 1
        val local = BookOwner.local
        val a = BookOwner.weRead("A")
        val b = BookOwner.weRead("B")
        val both = ShelfSources(true, true)
        val localOnly = ShelfSources(true, false)
        val old = context.getSharedPreferences("folder_open_times", Context.MODE_PRIVATE)
        check(old.edit().putStringSet("read-day:$day", setOf("shared", "unknown"))
            .putStringSet("read-day:$past", setOf("shared")).putString("book-path:shared", "/Books/local.epub")
            .putString("read-title:$past:shared", "Yesterday").putString("read-title:$day:shared", "Today").commit())
        check(context.getSharedPreferences("weread_open_times", Context.MODE_PRIVATE).edit().putString("account", "A")
            .putStringSet("read-day:$day", setOf("shared")).putString("read-title:$day:shared", "WeRead").commit())
        CalendarDatabase(context, databaseName).use { db ->
            check(db.day(today, both, "A") == CalendarDay(emptyList(), 3)) // migration is not evidence of membership
            val migrated = db.books(local, past)
            check(migrated.size == 2 && migrated.single { it.id == "unknown" }.title == null)
            val original = migrated.single { it.id == "shared" }
            check(original.path == "/Books/local.epub")
            db.updateBooks(local, listOf(original.copy(visible = true)))
            check(db.day(today.minusDays(1), localOnly, null).books.single().second.title == "Yesterday")
            val cloud = db.books(a, past).single()
            db.updateBooks(a, listOf(cloud.copy(visible = true)))
            db.record(b, CalendarBook("shared", "Account B", null), day)
            db.record(b, CalendarBook("shared", "Account B", null), day) // same-day opens count once
            check(db.day(today, both, "A").books.map { it.second.title } == listOf("Today", "WeRead"))
            check(db.day(today, both, "B").books.map { it.second.title } == listOf("Today", "Account B"))
            db.updateBooks(local, listOf(original.copy(visible = false)))
            check(db.counts(local, today).sum() == 0 && db.counts(a, today).last() == 1 && db.counts(b, today).last() == 1)
            check(db.day(today, localOnly, null) == CalendarDay(emptyList(), 2))
        }
        // Opening the database again must not replay the preferences and overwrite the last trusted state.
        CalendarDatabase(context, databaseName).use { db ->
            check(db.counts(a, today).last() == 1 && db.counts(local, today).sum() == 0)
            val book = db.books(local, past).single { it.id == "shared" }
            db.record(local, book.copy(visible = true), day)
            check(db.counts(local, today).takeLast(2) == listOf(1, 1))
            check(db.day(today, localOnly, null).recordedCount == 2)
            db.forgetWeRead("A")
            check(db.counts(a, today).sum() == 0 && db.counts(b, today).last() == 1)
            check(db.counts(local, today).takeLast(2) == listOf(1, 1))
            check(old.getStringSet("read-day:$day", null) == setOf("shared", "unknown"))
        }
    }
}
