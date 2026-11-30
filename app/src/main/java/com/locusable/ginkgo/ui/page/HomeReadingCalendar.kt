package com.locusable.ginkgo.ui.page

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import com.locusable.ginkgo.shelf.READING_CALENDAR_WEEKS
import com.locusable.ginkgo.shelf.ReadingCalendar
import com.locusable.ginkgo.ui.CAPTION_TEXT_SP
import com.locusable.ginkgo.ui.INK
import com.locusable.ginkgo.ui.LINE
import com.locusable.ginkgo.ui.SECTION_GAP_DP
import com.locusable.ginkgo.ui.SOFT_INK
import com.locusable.ginkgo.ui.dp
import com.locusable.ginkgo.ui.gap
import com.locusable.ginkgo.ui.section
import kotlin.math.ceil

private val readingTones = intArrayOf(LINE, 0xFF989898.toInt(), 0xFF626262.toInt(), INK)

private class ReadingScale(counts: List<Int>) {
    private val upper = counts.filter { it > 0 }.sorted().let { active ->
        val percentile90Index = active.lastIndex - active.size / 10
        if (active.size < 10) 3 else active[percentile90Index].coerceAtLeast(3)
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

internal fun LinearLayout.showReadingCalendar(calendar: ReadingCalendar) {
    gap(SECTION_GAP_DP)
    section("阅读记录", "最近 $READING_CALENDAR_WEEKS 周")
    addView(ReadingCalendarView(context, calendar), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
}

@SuppressLint("ViewConstructor")
private class ReadingCalendarView(context: Context, private val calendar: ReadingCalendar) : View(context) {
    private val scale = ReadingScale(calendar.counts)
    private val gap = context.dp(4)
    private val stroke = context.dp(1).toFloat()
    private val radius = context.dp(2).toFloat()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labels = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = SOFT_INK
        textSize = minOf(context.dp(14).toFloat(), TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, CAPTION_TEXT_SP, resources.displayMetrics,
        ))
    }
    private val weekdayWidth = context.dp(22)
    private val monthHeight = context.dp(20)
    private val months = buildList {
        calendar.counts.indices.forEach { index ->
            val day = calendar.dayAt(index)
            if (day.dayOfMonth == 1) add(index / 7 to "${day.monthValue}月")
        }
        if ((firstOrNull()?.first ?: READING_CALENDAR_WEEKS) >= 2) add(0, 0 to "${calendar.firstDay.monthValue}月")
    }

    init {
        val activeDays = calendar.counts.count { it > 0 }
        contentDescription = "最近 $READING_CALENDAR_WEEKS 周有 $activeDays 天打开过书，今天打开 ${calendar.counts.last()} 本"
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    private fun cellSize(width: Int) = ((width - weekdayWidth - gap * (READING_CALENDAR_WEEKS - 1)).toFloat() / READING_CALENDAR_WEEKS)
        .coerceAtLeast(1f)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val preferredHeight = monthHeight + ceil(7 * cellSize(width)).toInt() + 6 * gap
        setMeasuredDimension(width, resolveSize(preferredHeight, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = cellSize(width)
        val cellHeight = minOf(size, (height - monthHeight - 6 * gap) / 7f)
        val columnStride = size + gap
        val rowStride = cellHeight + gap
        val gridEnd = weekdayWidth + READING_CALENDAR_WEEKS * columnStride - gap
        for ((week, month) in months) {
            val x = minOf(weekdayWidth + week * columnStride, gridEnd - labels.measureText(month))
            canvas.drawText(month, x, -labels.ascent(), labels)
        }
        for ((row, weekday) in listOf(0 to "一", 2 to "三", 4 to "五", 6 to "日")) {
            val baseline = monthHeight + row * rowStride + (cellHeight - labels.ascent() - labels.descent()) / 2
            canvas.drawText(weekday, 0f, baseline, labels)
        }
        calendar.counts.forEachIndexed { index, count ->
            val x = weekdayWidth + (index / 7) * columnStride
            val y = monthHeight + (index % 7) * rowStride
            paint.color = readingTones[scale.level(count)]
            paint.style = if (count == 0) Paint.Style.STROKE else Paint.Style.FILL
            paint.strokeWidth = stroke
            val inset = if (count == 0) stroke / 2 else 0f
            canvas.drawRoundRect(x + inset, y + inset, x + size - inset, y + cellHeight - inset, radius, radius, paint)
        }
    }
}
