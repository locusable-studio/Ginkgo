package com.locusable.ginkgo.ui

import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout

internal class PaperRow(
    context: Context,
    title: String, icon: View, trailing: InkGlyph.Kind?, detail: String = "",
) : LinearLayout(context) {
    private val titleView = context.label(title, ROW_TEXT_SP).apply {
        maxLines = if (detail.isEmpty()) 2 else 1
        ellipsize = TextUtils.TruncateAt.END
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setBaselineAligned(false)
        layoutParams = LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        minimumHeight = context.dp(ACTION_HEIGHT_DP)
        setPadding(context.dp(4), context.dp(5), context.dp(2), context.dp(5))
        contentDescription = if (detail.isEmpty()) title else "$title，$detail"
        addView(icon, LayoutParams(context.dp(29), context.dp(30)))
        addView(titleView, LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = context.dp(11) })
        if (detail.isNotEmpty()) addView(context.label(detail, LABEL_TEXT_SP, tone = SOFT_INK).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = context.dp(8) })
        if (trailing != null) addView(InkGlyph(context, trailing, tone = SOFT_INK), LayoutParams(context.dp(29), context.dp(30)))
    }
}
