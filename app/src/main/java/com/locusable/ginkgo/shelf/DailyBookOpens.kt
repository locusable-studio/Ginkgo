package com.locusable.ginkgo.shelf

import java.time.LocalDate

internal const val READING_CALENDAR_WEEKS = 20

internal fun LocalDate.readingWindowStart() = minusDays((READING_CALENDAR_WEEKS - 1) * 7L + dayOfWeek.value - 1)

internal fun LocalDate.readingWindowDays() = (toEpochDay() - readingWindowStart().toEpochDay() + 1).toInt()

internal data class ReadingCalendar(val today: LocalDate, val counts: List<Int>) {
    val firstDay = today.readingWindowStart()

    fun dayAt(index: Int): LocalDate = firstDay.plusDays(index.toLong())

    fun indexAt(week: Int, weekday: Int): Int? = (week * 7 + weekday).takeIf {
        week in 0 until READING_CALENDAR_WEEKS && weekday in 0..6 && it in counts.indices
    }
}

internal class ReadingScale(counts: List<Int>) {
    private val upper = counts.filter { it > 0 }.sorted().let { active ->
        // Even in a short history, a single busy day must not set the scale for the rest.
        val discarded = maxOf(1, active.size / 10)
        (active.getOrNull(active.lastIndex - discarded) ?: 3).coerceAtLeast(3)
    }
    private val lightMax = upper / 3
    private val mediumMax = (upper * 2L / 3).toInt()

    fun level(count: Int) = when {
        count == 0 -> 0
        count <= lightMax -> 1
        count <= mediumMax -> 2
        else -> 3
    }
}
