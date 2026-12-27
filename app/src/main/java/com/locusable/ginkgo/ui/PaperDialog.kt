package com.locusable.ginkgo.ui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

internal class PaperDialogHeader(context: Context, heading: String, closeLabel: String, onClose: () -> Unit) : LinearLayout(context) {
    val title = context.label(heading, DIALOG_TITLE_SP, face = Typeface.DEFAULT_BOLD).apply {
        balanceLines()
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }
    val subtitle = context.label("", CAPTION_TEXT_SP, tone = SOFT_INK).apply {
        setSingleLine(true)
        ellipsize = TextUtils.TruncateAt.START
        visibility = View.GONE
    }
    val close = InkGlyph(context, InkGlyph.Kind.CLOSE, sizeDp = 20).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        contentDescription = closeLabel
        buttonRole()
        action(stroke = LINE, click = onClose)
    }
    init {
        gravity = Gravity.CENTER_VERTICAL
        addView(context.column().apply {
            addView(title)
            addView(subtitle)
        }, LayoutParams(0, WRAP_CONTENT, 1f))
        addView(close, actionParams())
    }

    fun addBackButton(back: View) = addView(back, indexOfChild(close), actionParams())

    private fun actionParams() = LayoutParams(context.dp(ACTION_HEIGHT_DP), context.dp(ACTION_HEIGHT_DP)).apply {
        gravity = Gravity.TOP
        marginStart = context.dp(8)
    }
}

internal fun Activity.showPaperDialog(
    title: String,
    message: String,
    primaryLabel: String? = null,
    extraContent: View? = null,
    scrollableDetails: String? = null,
    closeLabel: String = "关闭弹框",
    onConfirm: (() -> Unit)? = null,
): Dialog {
    fun messageLabel(value: String) = TextView(this).apply {
        text = value
        textSize = ACTION_TEXT_SP
        setTextColor(SOFT_INK)
        setLineSpacing(dp(4).toFloat(), 1f)
    }

    val dialog = paperDialog()
    val panel = paperDialogPanel(dp(resources.configuration.screenHeightDp * 3 / 4))
    panel.addView(PaperDialogHeader(this, title, closeLabel, dialog::dismiss))
    panel.gap(8)
    panel.rule()
    val body = column().apply {
        addView(messageLabel(message), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        if (!scrollableDetails.isNullOrBlank()) addView(messageLabel(scrollableDetails),
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) })
        if (extraContent != null) addView(extraContent,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(14) })
    }
    panel.addView(paperDialogContent(body), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f).apply { topMargin = dp(14) })
    if (primaryLabel != null && onConfirm != null) {
        panel.addView(paperButton(primaryLabel, primary = true) {
            dialog.dismiss()
            onConfirm()
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            gravity = Gravity.END
            topMargin = dp(20)
        })
    }
    dialog.setContentView(panel)
    presentPaperDialog(dialog)
    return dialog
}

internal fun Context.paperDialogPanel(maxHeight: Int = 0): LinearLayout = object : LinearLayout(this) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val boundedHeight = if (maxHeight > 0 && (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED ||
                MeasureSpec.getSize(heightMeasureSpec) > maxHeight)) {
            MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST)
        } else heightMeasureSpec
        super.onMeasure(widthMeasureSpec, boundedHeight)
    }
}.apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(PAGE_INSET_DP), dp(SECTION_GAP_DP), dp(PAGE_INSET_DP), dp(SECTION_GAP_DP))
    background = paperShape(INK)
}

internal fun Context.paperDialogContent(panel: LinearLayout) = ScrollView(this).apply {
    isVerticalScrollBarEnabled = false
    overScrollMode = View.OVER_SCROLL_NEVER
    addView(panel)
}

internal fun Activity.paperDialog(secure: Boolean = false): Dialog = Dialog(this).apply {
    requestWindowFeature(Window.FEATURE_NO_TITLE)
    setCanceledOnTouchOutside(true)
    window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        if (secure) addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setDimAmount(0.15f)
        setWindowAnimations(0)
        setGravity(Gravity.CENTER)
    }
}

internal fun Activity.presentPaperDialog(dialog: Dialog) {
    dialog.show()
    val width = (resources.displayMetrics.widthPixels - dp(PAGE_INSET_DP * 2)).coerceIn(dp(1), dp(400))
    dialog.window?.setLayout(width, WRAP_CONTENT)
}
