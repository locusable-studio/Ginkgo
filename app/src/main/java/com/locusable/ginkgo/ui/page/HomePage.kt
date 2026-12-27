package com.locusable.ginkgo.ui.page

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.locusable.ginkgo.R
import com.locusable.ginkgo.shelf.BookReading
import com.locusable.ginkgo.shelf.ShelfEntry
import com.locusable.ginkgo.shelf.displayTitle
import com.locusable.ginkgo.shelf.weread.WeReadEntry
import com.locusable.ginkgo.ui.InkGlyph
import com.locusable.ginkgo.ui.SOFT_INK
import com.locusable.ginkgo.ui.action
import com.locusable.ginkgo.ui.bookAuthorLabel
import com.locusable.ginkgo.ui.buttonRole
import com.locusable.ginkgo.ui.column
import com.locusable.ginkgo.ui.coverHeight
import com.locusable.ginkgo.ui.dp
import com.locusable.ginkgo.ui.gap
import com.locusable.ginkgo.ui.horizontal
import com.locusable.ginkgo.ui.label
import com.locusable.ginkgo.ui.section
import com.locusable.ginkgo.ui.addBookTitle
import java.time.LocalDate

private const val RESUME_COVER_WIDTH_DP = 140
private const val RESUME_INSET_DP = 4

internal fun LinearLayout.showHome(
    featured: ShelfEntry?, today: LocalDate,
    featuredCover: (ShelfEntry) -> View,
    bindReading: (WeReadEntry.Book, (BookReading?) -> Unit) -> Unit,
    bindAuthor: (ShelfEntry, (String) -> Unit) -> Unit,
    openBook: (ShelfEntry) -> Unit,
) {
    addView(context.horizontal().apply {
        addView(context.ginkgoLeaf(), context.dp(54), context.dp(54))
        addView(context.label(context.getString(R.string.app_name), 55f, face = Typeface.create("serif", Typeface.NORMAL)).apply {
            includeFontPadding = false
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = context.dp(9) })
        val weekday = "一二三四五六日"[today.dayOfWeek.value - 1]
        addView(context.label("${today.monthValue}月${today.dayOfMonth}日  星期$weekday", 17f, tone = SOFT_INK))
    }, LinearLayout.LayoutParams(MATCH_PARENT, context.dp(85)))
    gap(14)
    section("继续阅读", when (featured) {
        is ShelfEntry.Local -> "多看"
        is ShelfEntry.Online -> "微信读书"
        null -> ""
    })
    gap(8)
    if (featured == null) {
        val coverHeightPx = coverHeight(context.dp(RESUME_COVER_WIDTH_DP))
        addView(context.column().apply {
            gravity = Gravity.CENTER
            addView(InkGlyph(context, InkGlyph.Kind.BOOK, 40, SOFT_INK), context.dp(46), context.dp(46))
            gap(9)
            addView(context.label("暂无续读记录", 16f, tone = SOFT_INK).apply { gravity = Gravity.CENTER })
        }, LinearLayout.LayoutParams(MATCH_PARENT, coverHeightPx + 2 * context.dp(RESUME_INSET_DP)))
    } else {
        addView(context.resumeRow(featured, featuredCover(featured),
            { display -> bindAuthor(featured, display) }, bindReading) {
            openBook(featured)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
}

internal fun Context.ginkgoLeaf() = ImageView(this).apply {
    setImageDrawable(applicationInfo.loadIcon(packageManager))
    scaleType = ImageView.ScaleType.FIT_CENTER
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
}

private fun Context.resumeRow(
    book: ShelfEntry, cover: View, bindAuthor: ((String) -> Unit) -> Unit,
    bindReading: (WeReadEntry.Book, (BookReading?) -> Unit) -> Unit, open: () -> Unit,
) = horizontal().apply {
    val title = book.displayTitle
    val online = (book as? ShelfEntry.Online)?.entry as? WeReadEntry.Book
    val source = if (online != null) "微信读书" else "多看"
    val author = bookAuthorLabel().apply { textSize = 15f }
    var reading: BookReading? = null
    fun describe() {
        contentDescription = buildString {
            append("继续阅读，$title")
            if (author.text.isNotEmpty()) append("，作者：${author.text}")
            append("，$source")
            reading?.percent?.let { append("，已读 $it%") }
            reading?.seconds?.let { append("，阅读时长 ${readingDuration(it)}") }
        }
    }
    describe()
    bindAuthor { name ->
        author.text = name
        describe()
    }
    setPaddingRelative(0, dp(RESUME_INSET_DP), dp(2), dp(RESUME_INSET_DP))
    addView(cover, LinearLayout.LayoutParams(dp(RESUME_COVER_WIDTH_DP), WRAP_CONTENT))
    addView(column().apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addBookTitle(title, 24f, featured = true)
        addView(author, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) })
        if (online != null) {
            val progress = readingMetric("阅读进度")
            val duration = readingMetric("阅读时长")
            val bar = ShelfProgress(this@resumeRow).apply { visibility = View.GONE }
            val metrics = horizontal().apply {
                visibility = View.GONE
                gravity = Gravity.TOP
                addView(progress.first, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(28) })
                addView(duration.first, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            }
            addView(metrics, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(21) })
            addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, dp(5)).apply { topMargin = dp(8) })
            bindReading(online) { value ->
                if (reading != value) {
                    reading = value
                    bar.show(value?.percent)
                    bar.visibility = if (value?.percent == null) View.GONE else View.VISIBLE
                    progress.second.text = value?.percent?.let { "$it%" }
                    progress.first.visibility = if (value?.percent == null) View.GONE else View.VISIBLE
                    duration.second.text = value?.seconds?.let(::readingDuration)
                    duration.first.visibility = if (value?.seconds == null) View.GONE else View.VISIBLE
                    metrics.visibility = if (value == null) View.GONE else View.VISIBLE
                    describe()
                }
            }
        }
    }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(21); marginEnd = dp(8) })
    addView(InkGlyph(context, InkGlyph.Kind.ARROW, tone = SOFT_INK).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }, LinearLayout.LayoutParams(dp(29), dp(30)))
    buttonRole()
    action(click = open)
}

private fun Context.readingMetric(caption: String): Pair<LinearLayout, TextView> {
    val value = label("", 18f, face = Typeface.DEFAULT_BOLD).apply {
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
        setSingleLine(true)
        ellipsize = TextUtils.TruncateAt.END
    }
    return column().apply {
        addView(label(caption, 13f, tone = SOFT_INK).apply { includeFontPadding = false })
        addView(value, LinearLayout.LayoutParams(MATCH_PARENT, dp(27)).apply { topMargin = dp(3) })
    } to value
}

internal fun readingDuration(seconds: Long): String {
    if (seconds in 1..59) return "不足 1 分钟"
    val hours = seconds / 3_600
    val minutes = seconds / 60 % 60
    return when {
        hours == 0L -> "$minutes 分钟"
        minutes == 0L -> "$hours 小时"
        else -> "$hours 小时 $minutes 分钟"
    }
}
