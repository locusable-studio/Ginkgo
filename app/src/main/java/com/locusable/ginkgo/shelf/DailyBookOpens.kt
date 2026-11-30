package com.locusable.ginkgo.shelf

import android.content.SharedPreferences
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal const val READING_CALENDAR_WEEKS = 20

private fun LocalDate.readingWindowStart() = minusDays((READING_CALENDAR_WEEKS - 1) * 7L + dayOfWeek.value - 1)

internal data class ReadingCalendar(val today: LocalDate, val counts: List<Int>) {
    val firstDay = today.readingWindowStart()

    fun dayAt(index: Int): LocalDate = firstDay.plusDays(index.toLong())
}

internal class DailyBookOpens(private val prefs: SharedPreferences) {
    private data class Request(val day: Long, val time: Long)

    fun counts(today: LocalDate): List<Int> {
        val stored = prefs.all
        val first = today.readingWindowStart().toEpochDay()
        val days = (today.toEpochDay() - first + 1).toInt()
        return List(days) { (stored[key(first + it)] as? Set<*>)?.size ?: 0 }
    }

    fun record(edit: SharedPreferences.Editor, id: String, time: Long) {
        val date = localDate(time)
        val dayKey = key(date.toEpochDay())
        val books = prefs.getStringSet(dayKey, null).orEmpty()
        if (id in books) return
        edit.putStringSet(dayKey, books + id)
        val first = date.readingWindowStart().toEpochDay()
        for (stored in prefs.all.keys) {
            if (stored.startsWith(DAY_PREFIX) && stored.removePrefix(DAY_PREFIX).toLong() < first) edit.remove(stored)
        }
    }

    fun request(edit: SharedPreferences.Editor, id: String, time: Long, reset: Boolean = false) {
        val day = localDate(time).toEpochDay()
        if (!reset && id in prefs.getStringSet(key(day), null).orEmpty()) return
        val pending = "$PENDING_PREFIX$day:$id"
        if (reset || !prefs.contains(pending)) edit.putLong(pending, time)
    }

    fun confirm(openedAt: Map<String, Long>, now: Long) {
        val first = localDate(now).readingWindowStart().toEpochDay()
        val stored = prefs.all
        val edit = prefs.edit()
        val confirmed = mutableMapOf<String, Request>()
        val days = mutableMapOf<Long, MutableSet<String>>()
        var changed = false
        for ((key, value) in stored) {
            if (key.startsWith(PENDING_PREFIX)) {
                val pending = key.removePrefix(PENDING_PREFIX)
                val day = pending.substringBefore(':').toLong()
                if (day < first) {
                    edit.remove(key)
                    changed = true
                    continue
                }
                val id = pending.substringAfter(':')
                val readerTime = openedAt[id] ?: continue
                val requestedAt = value as Long
                // WeRead may report the open after midnight.
                if (readerTime <= requestedAt || readerTime > now || localDate(readerTime).toEpochDay() !in day..(day + 1)) continue
                if (requestedAt > (confirmed[id]?.time ?: Long.MIN_VALUE)) confirmed[id] = Request(day, requestedAt)
                edit.remove(key)
                changed = true
            } else if (key.startsWith(DAY_PREFIX) && key.removePrefix(DAY_PREFIX).toLong() < first) {
                edit.remove(key)
                changed = true
            }
        }
        for ((id, request) in confirmed) {
            days.getOrPut(request.day) { prefs.getStringSet(key(request.day), null).orEmpty().toMutableSet() }.add(id)
        }
        for ((day, books) in days) edit.putStringSet(key(day), books)
        if (changed) edit.apply()
    }

    private fun localDate(time: Long) = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()

    private fun key(day: Long) = "$DAY_PREFIX$day"

    private companion object {
        const val DAY_PREFIX = "read-day:"
        const val PENDING_PREFIX = "pending-open:"
    }
}
