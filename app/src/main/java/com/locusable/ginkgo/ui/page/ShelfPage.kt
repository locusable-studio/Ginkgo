package com.locusable.ginkgo.ui.page

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ListView
import com.locusable.ginkgo.shelf.BookReading
import com.locusable.ginkgo.shelf.ShelfEntry
import com.locusable.ginkgo.shelf.cover.ShelfCovers
import com.locusable.ginkgo.shelf.weread.WeReadCovers
import com.locusable.ginkgo.shelf.weread.WeReadEntry
import com.locusable.ginkgo.ui.INK
import com.locusable.ginkgo.ui.InkGlyph
import com.locusable.ginkgo.ui.LINE
import com.locusable.ginkgo.ui.LABEL_TEXT_SP
import com.locusable.ginkgo.ui.SOFT_INK
import com.locusable.ginkgo.ui.label
import com.locusable.ginkgo.ui.PaperDialogHeader
import com.locusable.ginkgo.ui.PaperRow
import com.locusable.ginkgo.ui.TILE_COLUMN_GAP_DP
import com.locusable.ginkgo.ui.TILE_ROW_GAP
import com.locusable.ginkgo.ui.action
import com.locusable.ginkgo.ui.addTileCells
import com.locusable.ginkgo.ui.buttonRole
import com.locusable.ginkgo.ui.column
import com.locusable.ginkgo.ui.dp
import com.locusable.ginkgo.ui.gap
import com.locusable.ginkgo.ui.notice
import com.locusable.ginkgo.ui.paperDialog
import com.locusable.ginkgo.ui.paperDialogPanel
import com.locusable.ginkgo.ui.paperTileList
import com.locusable.ginkgo.ui.showTileRows
import com.locusable.ginkgo.ui.rule

private const val SHELF_COLUMNS = 4
internal const val FOLDER_COLUMNS = 3
private const val SHELF_COLUMN_GAP_DP = 14
// 758 × 1024 at 213 dpi leaves 792 px below the search row and above navigation.
private const val SHELF_ROW_HEIGHT_DP = 198
internal const val FOLDER_ROW_HEIGHT_DP = 214

private fun LinearLayout.shelfFolderWidth(shelfWidth: Int): Int {
    val gap = context.dp(TILE_COLUMN_GAP_DP)
    val shelfTilesWidth = shelfWidth - (SHELF_COLUMNS - 1) * gap
    return paddingLeft + paddingRight + shelfTilesWidth * FOLDER_COLUMNS / SHELF_COLUMNS + (FOLDER_COLUMNS - 1) * gap
}

internal data class ShelfPageModel(
    val permissionRequired: Boolean,
    val notice: String?,
    val entries: List<ShelfEntry>,
    val inFolder: Boolean = false,
)

internal class ShelfRowCovers {
    val local = mutableListOf<ShelfCovers.Target<*>>()
    val online = mutableListOf<WeReadCovers.Target>()
    val reading = mutableListOf<WeReadReadingTarget>()
}

internal data class WeReadReadingTarget(val book: WeReadEntry.Book, val display: (BookReading?) -> Unit)

internal class ShelfProgress(context: Context) : View(context) {
    private val paint = Paint()
    private val separator = context.dp(1).toFloat()
    var percent: Int? = null
        private set

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(canvas: Canvas) {
        val progress = percent ?: return
        val end = width.toFloat()
        val bottom = height.toFloat()
        val filled = end * progress / 100f
        paint.color = Color.WHITE
        canvas.drawRect(0f, 0f, end, separator, paint)
        paint.color = LINE
        canvas.drawRect(filled, separator, end, bottom, paint)
        paint.color = INK
        canvas.drawRect(0f, separator, filled, bottom, paint)
    }

    fun show(progress: Int?) {
        if (percent == progress) return
        percent = progress
        invalidate()
    }
}

internal fun LinearLayout.showShelf(
    model: ShelfPageModel,
    requestBooksPermission: () -> Unit,
    tile: (ShelfEntry, ShelfRowCovers) -> View,
): ListView? {
    if (model.entries.isEmpty()) {
        if (model.permissionRequired) {
            notice("允许读取后，这里会显示设备里的书。")
            showPermissionAction(requestBooksPermission)
        } else model.notice?.let { message ->
            if (model.inFolder) notice(message) else {
                gravity = Gravity.CENTER
                addView(InkGlyph(context, InkGlyph.Kind.BOOK, 40, SOFT_INK), context.dp(46), context.dp(46))
                gap(9)
                addView(context.label(message, 16f, tone = SOFT_INK).apply { gravity = Gravity.CENTER })
            }
        }
        return null
    }
    val root = !model.inFolder
    val columns = if (root) SHELF_COLUMNS else FOLDER_COLUMNS
    val columnGap = if (root) SHELF_COLUMN_GAP_DP else TILE_COLUMN_GAP_DP
    return context.paperTileList().apply {
        if (model.permissionRequired) {
            addHeaderView(context.column().apply {
                showPermissionAction(requestBooksPermission)
                gap(TILE_ROW_GAP)
            }, null, true)
        }
        showTileRows(model.entries, columns, anchorKey = ::shelfAnchorKey,
            rowHeightDp = if (root) SHELF_ROW_HEIGHT_DP else FOLDER_ROW_HEIGHT_DP) { row, entries ->
            val covers = ShelfRowCovers()
            row.addTileCells(entries, columns, fixedHeight = false, columnGapDp = columnGap) { tile(it, covers) }
            row.tag = covers
        }
    }
}

internal fun shelfAnchorKey(entry: ShelfEntry): String = when {
    entry is ShelfEntry.Local -> "local:${entry.id}"
    entry.directory -> "group:${entry.id}"
    else -> "weread:${entry.id}"
}

private fun LinearLayout.showPermissionAction(requestPermission: () -> Unit) {
    addView(PaperRow(context, "允许读取本地图书", InkGlyph(context, InkGlyph.Kind.FILE), InkGlyph.Kind.RIGHT).apply {
        buttonRole()
        action(stroke = LINE, click = requestPermission)
    })
}

internal class ShelfFolderWindow(activity: Activity, shelfWidth: Int, goBack: (() -> Unit)? = null) {
    val dialog = activity.paperDialog()
    val content = activity.column()
    private val panel = activity.paperDialogPanel(maxHeight = activity.dp(540))
    private val width = panel.shelfFolderWidth(shelfWidth)
    private val header = PaperDialogHeader(activity, "", "关闭文件夹，返回书架", dialog::dismiss)
    private val count = activity.label("", LABEL_TEXT_SP, tone = SOFT_INK).apply {
        visibility = View.GONE
    }
    private val back = goBack?.let { navigate ->
        InkGlyph(activity, InkGlyph.Kind.LEFT, sizeDp = 20).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            contentDescription = "返回上一级"
            buttonRole()
            action(stroke = LINE, click = navigate)
            visibility = View.GONE
        }
    }
    init {
        header.title.setSingleLine(true)
        header.addView(count, 1, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = activity.dp(8) })
        back?.let(header::addBackButton)
        panel.addView(header)
        panel.gap(8)
        panel.rule()
        panel.gap(14)
        panel.addView(content, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        dialog.setContentView(panel)
    }

    fun prepare(name: String, parentPath: String?, closeLabel: String = "关闭文件夹，返回书架") {
        header.title.text = name
        header.subtitle.text = parentPath.orEmpty()
        header.subtitle.visibility = if (parentPath == null) View.GONE else View.VISIBLE
        header.close.contentDescription = closeLabel
        back?.visibility = if (parentPath == null) View.GONE else View.VISIBLE
        content.removeAllViews()
    }

    fun showItemCount(size: Int, hasFolders: Boolean = false) {
        count.text = if (hasFolders) "$size 项" else "$size 本"
        count.visibility = if (size > 0) View.VISIBLE else View.GONE
    }

    fun show() {
        dialog.show()
        dialog.window?.setLayout(width, WRAP_CONTENT)
    }
}
