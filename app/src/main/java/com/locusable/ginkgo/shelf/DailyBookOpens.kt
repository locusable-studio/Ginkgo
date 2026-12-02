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
