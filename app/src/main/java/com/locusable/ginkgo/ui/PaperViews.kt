package com.locusable.ginkgo.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.Layout
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

internal const val TILE_ROW_GAP = 12
internal const val TILE_COLUMN_GAP_DP = 9

internal fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

internal fun Context.horizontal() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    setBaselineAligned(false)
}

internal fun Context.label(value: String, size: Float, face: Typeface = Typeface.DEFAULT, tone: Int = INK) = TextView(this).apply {
    text = value
    textSize = size
    typeface = face
    setTextColor(tone)
    gravity = Gravity.CENTER_VERTICAL or Gravity.START
}

internal fun coverHeight(widthPx: Int) = (widthPx * 3 + 1) / 2

// SDK 37 names the API 29 LineBreaker constant in its annotation. Layout exposes the same value on API 27.
@SuppressLint("WrongConstant")
internal fun TextView.balanceLines() {
    breakStrategy = Layout.BREAK_STRATEGY_BALANCED
}

internal fun LinearLayout.addBookTitle(name: String, size: Float, directory: Boolean = false, featured: Boolean = false) {
    val face = if (directory || featured) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    fun line(value: String, lines: Int) {
        addView(context.label(value, size, face).apply {
            gravity = Gravity.START
            includeFontPadding = false
            maxLines = lines
            balanceLines()
            ellipsize = TextUtils.TruncateAt.END
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
    val volume = if (directory) null else volumeTitle(name)
    if (volume == null) line(name, 2) else {
        line(volume.first, 1)
        line(volume.second, 1)
    }
}

internal fun Context.bookAuthorLabel() = label("", CAPTION_TEXT_SP, tone = SOFT_INK).apply {
    setSingleLine(true)
    ellipsize = TextUtils.TruncateAt.END
    includeFontPadding = false
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
}

internal fun LinearLayout.rule(color: Int = LINE) = addView(context.paperRule(color), LinearLayout.LayoutParams(MATCH_PARENT, context.dp(1)))

internal fun LinearLayout.gap(height: Int) = addView(View(context), LinearLayout.LayoutParams(1, context.dp(height)))

internal fun View.action(stroke: Int = Color.TRANSPARENT, click: () -> Unit) {
    isFocusable = true
    defaultFocusHighlightEnabled = false
    background = context.pressBackground(stroke)
    setOnClickListener { click() }
}

internal fun LinearLayout.title(text: String, accessory: View? = null, leading: View? = null, singleLine: Boolean = false) {
    val heading = context.label(text, PAGE_TITLE_SP, face = Typeface.DEFAULT_BOLD).apply {
        minimumHeight = context.dp(ACTION_HEIGHT_DP)
        if (singleLine) setSingleLine(true) else maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }
    if (accessory == null && leading == null) {
        addView(heading, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    } else {
        addView(context.horizontal().apply {
            leading?.let { addView(it) }
            addView(heading, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            accessory?.let { addView(it, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = context.dp(8) }) }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
    gap(HEADING_GAP_DP)
}

internal fun LinearLayout.section(left: String, right: String = "") {
    addView(context.horizontal().apply {
        addView(context.label(left, 17f, face = Typeface.DEFAULT_BOLD))
        addView(context.paperRule(LINE), LinearLayout.LayoutParams(0, context.dp(1), 1f).apply {
            marginStart = context.dp(12)
        })
        if (right.isNotEmpty()) addView(context.label(right, LABEL_TEXT_SP, tone = SOFT_INK),
            LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT).apply { marginStart = context.dp(12) })
    }, LinearLayout.LayoutParams(MATCH_PARENT, context.dp(36)))
}

internal fun <T : Any> LinearLayout.tileRows(
    items: List<T>, columns: Int, rowHeight: Int? = null, rowGap: Int = TILE_ROW_GAP, tile: (T) -> View,
) {
    val rowSize = rowHeight?.let(context::dp) ?: WRAP_CONTENT
    items.chunked(columns).forEach { group ->
        if (rowGap > 0) gap(rowGap)
        addView(context.horizontal().apply { addTileCells(group, columns, rowHeight != null, tile = tile) },
            LinearLayout.LayoutParams(MATCH_PARENT, rowSize))
    }
}

internal fun <T : Any> LinearLayout.addTileCells(
    items: List<T>, columns: Int, fixedHeight: Boolean, columnGapDp: Int = TILE_COLUMN_GAP_DP, tile: (T) -> View,
) {
    gravity = Gravity.TOP
    repeat(columns) { index ->
        val child = items.getOrNull(index)?.let(tile)
        val height = if (child == null) 0 else if (fixedHeight) MATCH_PARENT else WRAP_CONTENT
        addView(child ?: View(context), LinearLayout.LayoutParams(0, height, 1f).apply {
            if (index > 0) marginStart = context.dp(columnGapDp)
        })
    }
}

internal fun Context.paperTileList() = ListView(this).apply {
    divider = null
    setSelector(ColorDrawable(Color.TRANSPARENT))
    isVerticalScrollBarEnabled = false
    overScrollMode = View.OVER_SCROLL_NEVER
    clipToPadding = false
    setItemsCanFocus(true)
}

internal fun <T : Any> ListView.showTileRows(
    items: List<T>, columns: Int, anchorKey: ((T) -> String)? = null,
    rowHeightDp: Int? = null,
    bind: (LinearLayout, List<T>) -> Unit,
) {
    val rowGap = context.dp(TILE_ROW_GAP)
    tag = anchorKey?.let { keyFor ->
        TileAnchorLookup { key ->
            val index = items.indexOfFirst { keyFor(it) == key }
            if (index < 0) null else headerViewsCount + index / columns
        }
    }
    setRecyclerListener { (it as? TileListRow)?.reset() }
    adapter = object : BaseAdapter() {
        override fun getCount() = (items.size + columns - 1) / columns
        override fun getItem(position: Int) = items.subList(position * columns, minOf((position + 1) * columns, items.size))
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView as? TileListRow ?: TileListRow(context).apply {
                layoutParams = AbsListView.LayoutParams(MATCH_PARENT, rowHeightDp?.let(context::dp) ?: WRAP_CONTENT)
                if (rowHeightDp == null) setPadding(0, 0, 0, rowGap)
            }
            if (row.position != position) {
                val entries = getItem(position)
                row.reset()
                bind(row, entries)
                row.anchorKey = anchorKey?.invoke(entries.first())
                row.position = position
            }
            return row
        }
    }
}

private class TileAnchorLookup(val rowFor: (String) -> Int?)

private class TileListRow(context: Context) : LinearLayout(context) {
    var position = -1
    var anchorKey: String? = null

    init { setBaselineAligned(false) }

    fun reset() {
        position = -1
        anchorKey = null
        tag = null
        removeAllViews()
    }
}

internal data class TileScroll(val row: Int = 0, val offset: Int = 0, val key: String? = null)

internal fun ListView.tileScroll(): TileScroll? = getChildAt(0)?.let {
    TileScroll(firstVisiblePosition, it.top - listPaddingTop, (it as? TileListRow)?.anchorKey)
}

internal fun ListView.restoreTileScroll(position: TileScroll) {
    val row = position.key?.let { (tag as? TileAnchorLookup)?.rowFor?.invoke(it) } ?: position.row
    if (count > 0 && (position.key != null || row != 0 || position.offset != 0)) {
        setSelectionFromTop(row.coerceIn(0, count - 1), position.offset)
    }
}

internal fun LinearLayout.notice(message: String) {
    addView(context.label(message, ACTION_TEXT_SP, tone = SOFT_INK).apply {
        setPadding(0, 0, 0, context.dp(HEADING_GAP_DP))
    }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
}

internal fun View.buttonRole(longAction: String? = null) {
    accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = "android.widget.Button"
            if (longAction != null) info.addAction(AccessibilityNodeInfo.AccessibilityAction(
                AccessibilityNodeInfo.ACTION_LONG_CLICK, longAction,
            ))
        }
    }
}
