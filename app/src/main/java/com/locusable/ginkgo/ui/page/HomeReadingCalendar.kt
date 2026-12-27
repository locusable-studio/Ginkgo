package com.locusable.ginkgo.ui.page

import android.annotation.SuppressLint
import android.app.Activity
import android.widget.ListView
import com.locusable.ginkgo.shelf.DayBook
import com.locusable.ginkgo.shelf.DayBooks
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.util.TypedValue
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import com.locusable.ginkgo.shelf.READING_CALENDAR_WEEKS
import com.locusable.ginkgo.shelf.ReadingCalendar
import com.locusable.ginkgo.shelf.ReadingScale
import com.locusable.ginkgo.ui.CAPTION_TEXT_SP
import com.locusable.ginkgo.ui.INK
import com.locusable.ginkgo.ui.LINE
import com.locusable.ginkgo.ui.SECTION_GAP_DP
import com.locusable.ginkgo.ui.SOFT_INK
import com.locusable.ginkgo.ui.dp
import com.locusable.ginkgo.ui.gap
import com.locusable.ginkgo.ui.section
import com.locusable.ginkgo.ui.addTileCells
import com.locusable.ginkgo.ui.notice
import com.locusable.ginkgo.ui.paperTileList
import com.locusable.ginkgo.ui.showTileRows
import java.text.Collator
import java.time.LocalDate
import kotlin.math.ceil

private val readingTones = intArrayOf(LINE, 0xFFDEDEDE.toInt(), 0xFF707070.toInt(), INK)

internal fun LinearLayout.showReadingCalendar(calendar: ReadingCalendar, showDay: (LocalDate) -> Unit) {
    gap(SECTION_GAP_DP)
    section("阅读记录")
    gap(8)
    addView(ReadingCalendarView(context, calendar, showDay), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
}

private fun LocalDate.dateLabel() = "${year}年${monthValue}月${dayOfMonth}日"

internal fun Activity.dayBooksWindow(day: LocalDate, width: Int) = ShelfFolderWindow(this, width).apply {
    prepare(day.dateLabel(), null, "关闭当天书目")
    content.notice("正在读取当天书目…")
    show()
}

internal fun ShelfFolderWindow.showDayBooks(
    day: DayBooks,
    tile: (DayBook, ShelfRowCovers) -> View,
): ListView? {
    content.removeAllViews()
    val known = day.books.filterNotNull().sortedWith(compareBy(Collator.getInstance()) { it.title })
    showItemCount(day.books.size)
    val missing = day.books.size - known.size
    if (day.books.isEmpty()) {
        content.notice(if (day.recordedCount == 0) "当天没有打开过书。" else "当天有打开记录，但当前没有可显示的书。")
    }
    if (missing > 0) content.notice("有 ${missing} 本旧记录未保存书名。")
    if (known.isEmpty()) return null
    return content.context.paperTileList().apply {
        showTileRows(known, FOLDER_COLUMNS, rowHeightDp = FOLDER_ROW_HEIGHT_DP) { row, entries ->
            val covers = ShelfRowCovers()
            row.addTileCells(entries, FOLDER_COLUMNS, fixedHeight = false, columnGapDp = SHELF_COLUMN_GAP_DP) { tile(it, covers) }
            row.tag = covers
        }
        content.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
}

@SuppressLint("ViewConstructor")
private class ReadingCalendarView(context: Context, private val calendar: ReadingCalendar, private val showDay: (LocalDate) -> Unit) : View(context) {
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

    private var selected = calendar.counts.lastIndex
    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = dayIndex(e) != null
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            selected = dayIndex(e) ?: return false
            describeDay()
            return performClick()
        }
    })

    init {
        isFocusable = true
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        describeDay()
    }

    private fun describeDay() {
        contentDescription = "${calendar.dayAt(selected).dateLabel()}，打开 ${calendar.counts[selected]} 本书"
    }

    private fun dayIndex(event: MotionEvent): Int? {
        val size = cellSize(width)
        val cellHeight = cellHeight(size)
        val x = event.x - weekdayWidth
        val y = event.y - monthHeight
        if (x < 0 || y < 0 || event.x >= width || event.y >= height || cellHeight <= 0f) return null
        val week = ((x + gap / 2f) / (size + gap)).toInt()
        val weekday = ((y + gap / 2f) / (cellHeight + gap)).toInt()
        return calendar.indexAt(week, weekday)
    }

    override fun onTouchEvent(event: MotionEvent) = gestures.onTouchEvent(event)

    override fun performClick(): Boolean {
        super.performClick()
        showDay(calendar.dayAt(selected))
        return true
    }

    private fun moveDay(offset: Int): Boolean {
        if (selected + offset !in calendar.counts.indices) return false
        selected += offset
        describeDay()
        invalidate()
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val moved = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> moveDay(-7)
            KeyEvent.KEYCODE_DPAD_RIGHT -> moveDay(7)
            KeyEvent.KEYCODE_DPAD_UP -> selected % 7 > 0 && moveDay(-1)
            KeyEvent.KEYCODE_DPAD_DOWN -> selected % 7 < 6 && moveDay(1)
            else -> false
        }
        return moved || super.onKeyDown(keyCode, event)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (selected > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, "前一天"))
        if (selected < calendar.counts.lastIndex) info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, "后一天"))
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean = when (action) {
        AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> moveDay(-1)
        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> moveDay(1)
        else -> super.performAccessibilityAction(action, arguments)
    }

    private fun cellHeight(size: Float) = minOf(size, (height - monthHeight - 6 * gap) / 7f)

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
        val cellHeight = cellHeight(size)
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
            if (index == calendar.counts.lastIndex) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = stroke * 2
                paint.color = android.graphics.Color.WHITE
                val border = stroke * 3
                canvas.drawRoundRect(x + border, y + border, x + size - border, y + cellHeight - border, radius, radius, paint)
                paint.color = INK
                canvas.drawRoundRect(x + stroke, y + stroke, x + size - stroke, y + cellHeight - stroke, radius, radius, paint)
            }
            if (index == selected && hasFocus() && !isInTouchMode) {
                paint.color = INK
                paint.style = Paint.Style.STROKE
                canvas.drawRect(x - stroke, y - stroke, x + size + stroke, y + cellHeight + stroke, paint)
            }
        }
    }
}
