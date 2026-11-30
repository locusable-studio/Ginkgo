package com.locusable.ginkgo.ui.page

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import com.locusable.ginkgo.R
import com.locusable.ginkgo.shelf.BookReading
import com.locusable.ginkgo.shelf.ShelfEntry
import com.locusable.ginkgo.shelf.displayTitle
import com.locusable.ginkgo.shelf.weread.WeReadEntry
import com.locusable.ginkgo.ui.CAPTION_TEXT_SP
import com.locusable.ginkgo.ui.InkGlyph
import com.locusable.ginkgo.ui.PAGE_INSET_DP
import com.locusable.ginkgo.ui.SOFT_INK
import com.locusable.ginkgo.ui.action
import com.locusable.ginkgo.ui.bookAuthorLabel
import com.locusable.ginkgo.ui.buttonRole
import com.locusable.ginkgo.ui.column
import com.locusable.ginkgo.ui.dp
import com.locusable.ginkgo.ui.gap
import com.locusable.ginkgo.ui.horizontal
import com.locusable.ginkgo.ui.label
import com.locusable.ginkgo.ui.notice
import com.locusable.ginkgo.ui.section
import com.locusable.ginkgo.ui.tileRows
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val HOME_COLUMNS = 4
internal const val HOME_RECENT_BOOK_LIMIT = 4
private const val HOME_SECTION_GAP_DP = 14
private const val HOME_TILE_GAP_DP = 8

internal fun LinearLayout.showHome(
    recentBooks: List<ShelfEntry>,
    booksReady: Boolean,
    featuredCover: (ShelfEntry) -> View,
    bindReading: (WeReadEntry.Book, (BookReading?) -> Unit) -> Unit,
    bindAuthor: (ShelfEntry, (String) -> Unit) -> Unit,
    recentBookTile: (ShelfEntry) -> View,
    openBook: (ShelfEntry) -> Unit,
): View? {
    val credit = context.label("by ${context.getString(R.string.app_developer)}", CAPTION_TEXT_SP, tone = SOFT_INK).apply {
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        maxWidth = context.dp((resources.configuration.screenWidthDp - 2 * PAGE_INSET_DP) / 2)
    }
    val creditGap = context.dp(11)
    val creditWidth = ceil(credit.paint.measureText(credit.text.toString())).coerceAtMost(credit.maxWidth.toFloat())
    val titleWidth = (resources.displayMetrics.widthPixels - 2 * context.dp(PAGE_INSET_DP) - creditGap - creditWidth)
        .coerceAtLeast(1f)
    val wordmark = context.label(context.getString(R.string.app_name), 72f, face = Typeface.create("serif", Typeface.NORMAL)).apply {
        includeFontPadding = false
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    val fit = (titleWidth / ceil(wordmark.paint.measureText(wordmark.text.toString()))).coerceAtMost(1f)
    if (fit < 1f) wordmark.setTextSize(TypedValue.COMPLEX_UNIT_PX, wordmark.textSize * fit)
    addView(context.horizontal().apply {
        gravity = Gravity.BOTTOM or Gravity.START
        addView(wordmark, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(credit, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            marginStart = creditGap
            bottomMargin = (context.dp(12) * fit).roundToInt()
        })
    }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    val featured = recentBooks.firstOrNull()
    if (featured != null) {
        gap(12)
        section("继续阅读", "")
        addView(context.resumeRow(featured, featuredCover(featured),
            { display -> bindAuthor(featured, display) }, bindReading) {
            openBook(featured)
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        val otherBooks = recentBooks.drop(1).take(HOME_RECENT_BOOK_LIMIT)
        if (otherBooks.isNotEmpty()) {
            return context.column().apply {
                gap(HOME_SECTION_GAP_DP)
                section("最近打开", "")
                tileRows(otherBooks, HOME_COLUMNS, rowGap = HOME_TILE_GAP_DP, tile = recentBookTile)
            }.also { addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
        }
    } else if (booksReady) {
        gap(12)
        notice("在书架打开一本书，下次就能在这里继续阅读。")
    }
    return null
}

internal class HomeLayout(context: Context) : LinearLayout(context) {
    var recentBooks: View? = null

    init { orientation = VERTICAL }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val recent = recentBooks
        if (recent != null && MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.UNSPECIFIED)
            val fullHeight = if (recent.visibility == GONE) {
                measureChildWithMargins(recent, widthMeasureSpec, 0, MeasureSpec.UNSPECIFIED, 0)
                val margins = recent.layoutParams as LayoutParams
                measuredHeight + recent.measuredHeight + margins.topMargin + margins.bottomMargin
            } else measuredHeight
            recent.visibility = if (fullHeight <= MeasureSpec.getSize(heightMeasureSpec)) VISIBLE else GONE
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

private fun Context.resumeRow(
    book: ShelfEntry, cover: View, bindAuthor: ((String) -> Unit) -> Unit,
    bindReading: (WeReadEntry.Book, (BookReading?) -> Unit) -> Unit, open: () -> Unit,
) = horizontal().apply {
    val title = book.displayTitle
    val online = (book as? ShelfEntry.Online)?.entry as? WeReadEntry.Book
    val source = if (online != null) "微信读书" else "多看"
    val author = bookAuthorLabel()
    var reading: BookReading? = null
    fun describe() {
        contentDescription = buildString {
            append("继续阅读，$title，作者：${author.text}，$source")
            reading?.percent?.let { append("，已读 $it%") }
            reading?.seconds?.let { append("，阅读时长 ${readingDuration(it)}") }
        }
    }
    describe()
    bindAuthor { name ->
        author.text = name
        describe()
    }
    setPaddingRelative(0, dp(4), dp(2), dp(4))
    val contentWidth = resources.displayMetrics.widthPixels - 2 * dp(PAGE_INSET_DP)
    addView(cover, LinearLayout.LayoutParams(shelfBookWidth(contentWidth), WRAP_CONTENT))
    addView(column().apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(label(title, 21f, face = Typeface.DEFAULT_BOLD).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        addView(author, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(2) })
        if (online != null) {
            val progress = readingMetric("阅读进度")
            val duration = readingMetric("阅读时长")
            val metrics = horizontal().apply {
                visibility = View.GONE
                gravity = Gravity.TOP
                addView(progress.first, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(20) })
                addView(duration.first, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            }
            addView(metrics, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(13) })
            bindReading(online) { value ->
                if (reading != value) {
                    reading = value
                    progress.second.text = value?.percent?.let { "$it%" }
                    progress.first.visibility = if (value?.percent == null) View.GONE else View.VISIBLE
                    duration.second.text = value?.seconds?.let(::readingDuration)
                    duration.first.visibility = if (value?.seconds == null) View.GONE else View.VISIBLE
                    metrics.visibility = if (value == null) View.GONE else View.VISIBLE
                    describe()
                }
            }
        }
    }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(13); marginEnd = dp(8) })
    addView(InkGlyph(context, InkGlyph.Kind.ARROW, tone = SOFT_INK).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }, LinearLayout.LayoutParams(dp(29), dp(30)))
    buttonRole()
    action(click = open)
}

private fun Context.readingMetric(caption: String): Pair<LinearLayout, TextView> {
    val value = label("", 18f, face = Typeface.DEFAULT_BOLD).apply { includeFontPadding = false }
    return column().apply {
        addView(label(caption, CAPTION_TEXT_SP, tone = SOFT_INK).apply { includeFontPadding = false })
        addView(value, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(3) })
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
