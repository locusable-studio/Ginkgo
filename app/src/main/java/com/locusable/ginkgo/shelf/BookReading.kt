package com.locusable.ginkgo.shelf

internal data class BookReading(val percent: Int?, val seconds: Long?) {
    fun withFallback(previous: BookReading?): BookReading =
        if (previous == null) this else BookReading(percent ?: previous.percent, seconds ?: previous.seconds)
}

internal fun Double.readingPercent(): Int? = takeIf { it in 0.0..100.0 }?.toInt()
