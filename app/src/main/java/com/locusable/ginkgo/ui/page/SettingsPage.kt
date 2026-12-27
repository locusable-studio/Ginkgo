package com.locusable.ginkgo.ui.page

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.ColorFilter
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.CheckBox
import com.locusable.ginkgo.shelf.weread.WeReadController
import android.widget.ImageView
import android.widget.LinearLayout
import com.locusable.ginkgo.launcher.LauncherPage
import com.locusable.ginkgo.settings.InkPreferences
import com.locusable.ginkgo.shelf.weread.WeReadWeb
import com.locusable.ginkgo.ui.ACTION_HEIGHT_DP
import com.locusable.ginkgo.ui.INK
import com.locusable.ginkgo.ui.InkGlyph
import com.locusable.ginkgo.ui.PaperRow
import com.locusable.ginkgo.ui.ROW_TEXT_SP
import com.locusable.ginkgo.ui.action
import com.locusable.ginkgo.ui.buttonRole
import com.locusable.ginkgo.ui.dp
import com.locusable.ginkgo.ui.gap
import com.locusable.ginkgo.ui.label
import com.locusable.ginkgo.ui.horizontal
import com.locusable.ginkgo.ui.LABEL_TEXT_SP
import com.locusable.ginkgo.ui.SOFT_INK
import com.locusable.ginkgo.ui.pressBackground
import com.locusable.ginkgo.ui.section
import com.locusable.ginkgo.ui.tileRows

private const val SETTINGS_SECTION_GAP_DP = 20

internal data class AccountRow(val profile: WeReadWeb.Profile?, val title: String, val enabled: Boolean, val retrySync: Boolean, val detail: String)

internal fun accountRow(state: WeReadController.State, notice: WeReadController.Notice?, signedIn: Boolean,
    forgetting: Boolean, forgetFailed: Boolean, profile: WeReadWeb.Profile?, cachedAccount: Boolean = false,
    saveFailed: Boolean = false): AccountRow {
    val ready = state == WeReadController.State.IDLE
    val title = when {
        forgetting -> "正在清除本机账号数据…"
        state == WeReadController.State.SYNCING -> "微信读书书架同步中…"
        !ready -> "正在处理微信读书账号…"
        forgetFailed -> if (signedIn) "退出失败，点此重试" else "清除失败，点此重试"
        else -> profile?.name ?: "微信读书"
    }
    val detail = when {
        !ready || forgetFailed -> ""
        !signedIn && cachedAccount -> "登录已失效，重新登录"
        !signedIn -> "扫码登录"
        saveFailed -> "本机保存失败"
        else -> "已登录"
    }
    return AccountRow(profile, title, ready, ready && signedIn && (notice == WeReadController.Notice.SYNC_FAILED || saveFailed), detail)
}

internal class SettingsPage(
    private val context: Context,
    private val prefs: InkPreferences,
    private val onTabsChanged: () -> Unit,
    private val openWeReadAccount: () -> Unit,
    private val grayscale: ColorFilter,
    private val exportWallpaper: () -> Unit,
    private val checkUpdate: () -> Unit,
) {
    private val weReadAccountTag = Any()
    private val updateTag = Any()

    private class AccountSlot(context: Context) : LinearLayout(context) {
        var retryHadFocus = false

        init {
            orientation = VERTICAL
            descendantFocusability = FOCUS_BEFORE_DESCENDANTS
            isFocusable = false
            defaultFocusHighlightEnabled = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background = context.pressBackground()
        }
    }

    fun updateHasFocus(root: View?) = root?.findViewWithTag<View>(updateTag)?.hasFocus() == true
    fun focusUpdate(root: View) { root.findViewWithTag<View>(updateTag)?.requestFocus() }

    fun render(content: LinearLayout, controller: WeReadController) = with(content) {
        section("显示页面", "首页和设置始终显示")
        tileRows(listOf(
            toggle(LauncherPage.APPS.title, prefs.showAppsTab) {
                prefs.showAppsTab = it
                onTabsChanged()
            },
            toggle(LauncherPage.SHELF.title, prefs.showShelfTab) {
                prefs.showShelfTab = it
                onTabsChanged()
            },
            toggle(LauncherPage.ABOUT.title, prefs.showAboutTab) {
                prefs.showAboutTab = it
                onTabsChanged()
            },
        ), columns = 3, rowGap = 0) { it }

        gap(SETTINGS_SECTION_GAP_DP)
        section("书架来源")
        val sources = prefs.shelfSources
        tileRows(listOf(
            toggle("本地书架", sources.local) { prefs.shelfSources = prefs.shelfSources.copy(local = it) },
            toggle("微信读书", sources.weRead) { prefs.shelfSources = prefs.shelfSources.copy(weRead = it) },
        ), columns = 2, rowGap = 0) { it }

        gap(SETTINGS_SECTION_GAP_DP)
        section("账号")
        addView(AccountSlot(context).apply { tag = weReadAccountTag })
        updateAccount(this, controller)

        gap(SETTINGS_SECTION_GAP_DP)
        section("工具")
        actionRow("导出书架壁纸", InkGlyph.Kind.WALLPAPER, open = exportWallpaper)
        actionRow("检查更新", InkGlyph.Kind.REFRESH, tag = updateTag, open = checkUpdate)

        gap(SETTINGS_SECTION_GAP_DP)
        section("操作提示")
        hint(InkGlyph.Kind.BOOK, "长按图书或文件夹可置顶或沉底")
        hint(InkGlyph.Kind.APP, "长按应用图标可置顶或取消置顶")
    }

    private fun LinearLayout.hint(icon: InkGlyph.Kind, text: String) {
        addView(context.horizontal().apply {
            setPaddingRelative(context.dp(4), 0, 0, 0)
            addView(InkGlyph(context, icon, tone = SOFT_INK), context.dp(29), context.dp(30))
            addView(context.label(text, LABEL_TEXT_SP, tone = SOFT_INK),
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = context.dp(11) })
        }, LinearLayout.LayoutParams(MATCH_PARENT, context.dp(40)))
    }

    fun updateAccount(root: View, controller: WeReadController) {
        val slot = root.findViewWithTag<AccountSlot>(weReadAccountTag) ?: return
        val display = accountRow(controller.state, controller.notice, controller.snapshot.session != null,
            controller.forgetting, controller.forgetFailed, controller.profile, controller.snapshot.account != null, controller.saveFailed)
        val (profile, title, ready) = display
        if (slot.getChildAt(0)?.tag == display) return
        val focused = slot.hasFocus()
        val retryHadFocus = slot.getChildAt(1)?.hasFocus() == true || (slot.isFocused && slot.retryHadFocus)
        val icon = profile?.avatar?.let { avatar ->
            ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                colorFilter = grayscale
                setImageBitmap(avatar)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        } ?: InkGlyph(context, InkGlyph.Kind.BOOK)
        val row = PaperRow(context, title, icon, InkGlyph.Kind.RIGHT.takeIf { ready }, display.detail).apply {
            tag = display
            if (title == profile?.name) contentDescription = "微信读书，$contentDescription"
            if (ready) {
                buttonRole()
                action(click = openWeReadAccount)
            } else isEnabled = false
        }
        if (!ready) {
            slot.retryHadFocus = retryHadFocus
            slot.isFocusable = true
            if (focused) slot.requestFocus()
        }
        slot.removeAllViews()
        slot.addView(row)
        if (display.retrySync) slot.actionRow("重新同步书架", InkGlyph.Kind.REFRESH) { controller.sync(force = true) }
        if (ready) {
            if (focused) (slot.getChildAt(1)?.takeIf { retryHadFocus } ?: row).requestFocus()
            slot.isFocusable = false
            slot.retryHadFocus = false
        }
    }

    private fun toggle(name: String, checked: Boolean, onToggle: (Boolean) -> Unit) = CheckBox(context).apply {
        buttonTintList = ColorStateList.valueOf(INK)
        text = name
        textSize = ROW_TEXT_SP
        setTextColor(INK)
        setAllCaps(false)
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        minimumHeight = context.dp(ACTION_HEIGHT_DP)
        background = context.pressBackground()
        backgroundTintList = null
        defaultFocusHighlightEnabled = false
        setPaddingRelative(context.dp(4), context.dp(6), context.dp(4), context.dp(6))
        isChecked = checked
        jumpDrawablesToCurrentState()
        setOnCheckedChangeListener { _, value ->
            jumpDrawablesToCurrentState()
            onToggle(value)
        }
    }

    private fun LinearLayout.actionRow(name: String, icon: InkGlyph.Kind, tag: Any? = null, open: () -> Unit) {
        addView(PaperRow(context, name, InkGlyph(context, icon), InkGlyph.Kind.RIGHT).apply {
            this.tag = tag
            buttonRole()
            action(click = open)
        })
    }
}
