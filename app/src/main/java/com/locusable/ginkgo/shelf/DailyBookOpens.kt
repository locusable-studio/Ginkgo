package com.locusable.ginkgo.shelf

import android.content.SharedPreferences
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal const val READING_CALENDAR_WEEKS = 20

private fun LocalDate.readingWindowStart() = minusDays((READING_CALENDAR_WEEKS - 1) * 7L + dayOfWeek.value - 1)

internal fun LocalDate.readingWindowDays() = (toEpochDay() - readingWindowStart().toEpochDay() + 1).toInt()

internal data class ReadingCalendar(val today: LocalDate, val counts: List<Int>) {
    val firstDay = today.readingWindowStart()

    fun dayAt(index: Int): LocalDate = firstDay.plusDays(index.toLong())

    fun indexAt(week: Int, weekday: Int): Int? = (week * 7 + weekday).takeIf {
        week in 0 until READING_CALENDAR_WEEKS && weekday in 0..6 && it in counts.indices
    }
}

internal class DailyBookOpens(private val prefs: SharedPreferences) {
    fun counts(today: LocalDate): List<Int> {
        val stored = prefs.all
        val first = today.readingWindowStart().toEpochDay()
        return List(today.readingWindowDays()) { (stored[key(first + it)] as? Set<*>)?.size ?: 0 }
    }

    fun titles(date: LocalDate): Map<String, String?> {
        val day = date.toEpochDay()
        return prefs.getStringSet(key(day), null).orEmpty().associateWith { prefs.getString("$TITLE_PREFIX$day:$it", null) }
    }

    fun record(edit: SharedPreferences.Editor, id: String, title: String, time: Long, reset: Boolean = false) {
        val date = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()
        val day = date.toEpochDay()
        val dayKey = key(day)
        val books = if (reset) emptySet() else prefs.getStringSet(dayKey, null).orEmpty()
        edit.putString("$TITLE_PREFIX$day:$id", title)
        if (id in books) return
        edit.putStringSet(dayKey, books + id)
        if (reset) return
        val first = date.readingWindowStart().toEpochDay()
        for (stored in prefs.all.keys) {
            val storedDay = when {
                stored.startsWith(DAY_PREFIX) -> stored.removePrefix(DAY_PREFIX)
                stored.startsWith(TITLE_PREFIX) -> stored.removePrefix(TITLE_PREFIX).substringBefore(':')
                else -> continue
            }
            if (storedDay.toLong() < first) edit.remove(stored)
        }
    }

    private fun key(day: Long) = "$DAY_PREFIX$day"

    private companion object {
        const val DAY_PREFIX = "read-day:"
        const val TITLE_PREFIX = "read-title:"
    }
}
