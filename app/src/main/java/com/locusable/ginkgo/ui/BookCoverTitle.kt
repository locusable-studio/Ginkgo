package com.locusable.ginkgo.ui

import java.text.BreakIterator
import java.util.Locale

internal fun bookTitlePreview(name: String): String {
    val title = name.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ').trim()
    val breaks = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(title) }
    var end = breaks.first()
    repeat(15) {
        val next = breaks.next()
        if (next == BreakIterator.DONE) return title
        end = next
    }
    return if (end == title.length) title else title.substring(0, end) + "…"
}

private val volumeSuffix = Regex("""第[0-9０-９一二三四五六七八九十百千零〇两]{1,8}[卷册部]$""")

internal fun volumeTitle(title: String): Pair<String, String>? {
    val match = volumeSuffix.find(title.trimEnd()) ?: return null
    val series = title.substring(0, match.range.first).trimEnd { it.isWhitespace() || it in "-—–－·" }
    return if (series.isEmpty()) null else series to match.value
}
