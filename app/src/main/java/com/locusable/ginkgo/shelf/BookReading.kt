package com.locusable.ginkgo.shelf

internal data class BookReading(val percent: Int?, val seconds: Long?)

internal fun Double.readingPercent(): Int? = takeIf { it in 0.0..100.0 }?.toInt()
