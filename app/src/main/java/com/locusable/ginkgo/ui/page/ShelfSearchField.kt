package com.locusable.ginkgo.ui.page

import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import com.locusable.ginkgo.ui.ACTION_HEIGHT_DP
import com.locusable.ginkgo.ui.HEADING_GAP_DP
import com.locusable.ginkgo.ui.INK
import com.locusable.ginkgo.ui.InkGlyph
import com.locusable.ginkgo.ui.ROW_TEXT_SP
import com.locusable.ginkgo.ui.SOFT_INK
import com.locusable.ginkgo.ui.action
import com.locusable.ginkgo.ui.buttonRole
import com.locusable.ginkgo.ui.dp
import com.locusable.ginkgo.ui.gap
import com.locusable.ginkgo.ui.horizontal
import com.locusable.ginkgo.ui.label
import com.locusable.ginkgo.ui.paperRule
import com.locusable.ginkgo.ui.rule

internal fun LinearLayout.shelfSearchEntry(query: String, filter: (String) -> Unit): EditText {
    val input = EditText(context).apply {
        setSingleLine()
        inputType = InputType.TYPE_CLASS_TEXT
        imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        hint = "在书架中搜索书名"
        filters = arrayOf(InputFilter.LengthFilter(512))
        setText(query)
        setSelection(length())
        setTextColor(INK)
        setHintTextColor(SOFT_INK)
        textSize = ROW_TEXT_SP
        background = null
        setPadding(context.dp(10), 0, 0, 0)
    }
    fun submit(value: String) {
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(input.windowToken, 0)
        if (input.text.toString() != value) input.setText(value)
        input.clearFocus()
        filter(value)
    }
    input.setOnEditorActionListener { _, action, event ->
        if (action == EditorInfo.IME_ACTION_SEARCH || event?.keyCode == KeyEvent.KEYCODE_ENTER) {
            if (event == null || event.action == KeyEvent.ACTION_UP) submit(input.text.toString().trim())
            true
        } else false
    }
    val clear = InkGlyph(context, InkGlyph.Kind.CLOSE, sizeDp = 22).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        visibility = if (query.isEmpty()) View.INVISIBLE else View.VISIBLE
        contentDescription = "清除书架筛选"
        buttonRole()
        action { submit("") }
    }
    input.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            clear.visibility = if (s.isNullOrEmpty()) View.INVISIBLE else View.VISIBLE
        }
        override fun afterTextChanged(s: Editable?) {
            if (s.isNullOrEmpty()) filter("")
        }
    })
    addView(context.horizontal().apply {
        addView(InkGlyph(context, InkGlyph.Kind.SEARCH), context.dp(24), MATCH_PARENT)
        addView(input, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        addView(clear, context.dp(ACTION_HEIGHT_DP), MATCH_PARENT)
        addView(context.paperRule(), context.dp(1), context.dp(20))
        addView(context.label("搜索", ROW_TEXT_SP).apply {
            gravity = Gravity.CENTER
            buttonRole()
            action { submit(input.text.toString().trim()) }
        }, context.dp(68), MATCH_PARENT)
    }, MATCH_PARENT, context.dp(ACTION_HEIGHT_DP))
    rule()
    gap(HEADING_GAP_DP)
    return input
}
