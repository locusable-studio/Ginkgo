package com.locusable.ginkgo

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.Toast
import com.locusable.ginkgo.launcher.AppCatalog
import com.locusable.ginkgo.launcher.AppListCache
import com.locusable.ginkgo.launcher.AppEntry
import com.locusable.ginkgo.launcher.LauncherPage
import com.locusable.ginkgo.settings.InkPreferences
import com.locusable.ginkgo.settings.ShelfSources
import com.locusable.ginkgo.shelf.ShelfPosition
import com.locusable.ginkgo.shelf.ShelfPositions
import com.locusable.ginkgo.shelf.HomeReading
import com.locusable.ginkgo.shelf.HomeReadingModel
import com.locusable.ginkgo.shelf.ShelfEntry
import com.locusable.ginkgo.shelf.ShelfSort
import com.locusable.ginkgo.shelf.cover.ShelfCovers
import com.locusable.ginkgo.shelf.displayTitle
import com.locusable.ginkgo.shelf.local.CoverFormat
import com.locusable.ginkgo.shelf.local.DuokanBookLink
import com.locusable.ginkgo.shelf.local.FolderAccess
import com.locusable.ginkgo.shelf.local.FolderContents
import com.locusable.ginkgo.shelf.local.FolderItem
import com.locusable.ginkgo.shelf.local.FolderLocation
import com.locusable.ginkgo.shelf.local.LocalBookOpener
import com.locusable.ginkgo.shelf.canKeepShelfDraft
import com.locusable.ginkgo.shelf.matchingLocalBooks
import com.locusable.ginkgo.shelf.ShelfTitleQuery
import com.locusable.ginkgo.shelf.matchesDayRequest
import com.locusable.ginkgo.shelf.openTarget
import com.locusable.ginkgo.shelf.orderedOnShelf
import com.locusable.ginkgo.shelf.weread.WeReadBookLink
import com.locusable.ginkgo.shelf.weread.WeReadController
import com.locusable.ginkgo.shelf.weread.WeReadCovers
import com.locusable.ginkgo.shelf.weread.WeReadEntry
import com.locusable.ginkgo.shelf.weread.WeReadOpenHistory
import com.locusable.ginkgo.shelf.weread.WeReadSnapshot
import com.locusable.ginkgo.ui.ACTION_TEXT_SP
import com.locusable.ginkgo.ui.INK
import com.locusable.ginkgo.ui.InkGlyph
import com.locusable.ginkgo.ui.LABEL_TEXT_SP
import com.locusable.ginkgo.ui.LINE
import com.locusable.ginkgo.ui.PAGE_BOTTOM_DP
import com.locusable.ginkgo.ui.PAGE_INSET_DP
import com.locusable.ginkgo.ui.PAGE_TOP_DP
import com.locusable.ginkgo.ui.PRESS_FILL
import com.locusable.ginkgo.ui.PaperDialogHeader
import com.locusable.ginkgo.ui.ROW_TEXT_SP
import com.locusable.ginkgo.ui.SOFT_INK
import com.locusable.ginkgo.ui.TILE_COLUMN_GAP_DP
import com.locusable.ginkgo.ui.TileScroll
import com.locusable.ginkgo.ui.action
import com.locusable.ginkgo.ui.balanceLines
import com.locusable.ginkgo.ui.coverHeight
import com.locusable.ginkgo.ui.bookAuthorLabel
import com.locusable.ginkgo.ui.bookTitlePreview
import com.locusable.ginkgo.ui.volumeTitle
import com.locusable.ginkgo.ui.addBookTitle
import com.locusable.ginkgo.ui.buttonRole
import com.locusable.ginkgo.ui.column
import com.locusable.ginkgo.ui.dp
import com.locusable.ginkgo.ui.gap
import com.locusable.ginkgo.ui.horizontal
import com.locusable.ginkgo.ui.label
import com.locusable.ginkgo.ui.notice
import com.locusable.ginkgo.ui.page.APP_COLUMNS
import com.locusable.ginkgo.ui.page.SettingsPage
import com.locusable.ginkgo.ui.page.ShelfFolderWindow
import com.locusable.ginkgo.ui.page.ShelfPageModel
import com.locusable.ginkgo.ui.page.ShelfReturnFolder
import com.locusable.ginkgo.ui.page.savedScroll
import com.locusable.ginkgo.ui.page.toSavedScroll
import com.locusable.ginkgo.ui.page.ShelfProgress
import com.locusable.ginkgo.ui.page.ShelfRowCovers
import com.locusable.ginkgo.ui.page.WeReadReadingTarget
import com.locusable.ginkgo.ui.page.showAbout
import com.locusable.ginkgo.ui.page.showApps
import com.locusable.ginkgo.ui.page.showHome
import com.locusable.ginkgo.ui.page.dayBooksWindow
import com.locusable.ginkgo.ui.page.showDayBooks
import com.locusable.ginkgo.ui.page.showReadingCalendar
import com.locusable.ginkgo.ui.page.showShelf
import com.locusable.ginkgo.ui.page.shelfAnchorKey
import com.locusable.ginkgo.ui.page.shelfSearchEntry
import com.locusable.ginkgo.ui.paperButton
import com.locusable.ginkgo.ui.paperDialog
import com.locusable.ginkgo.ui.paperDialogPanel
import com.locusable.ginkgo.ui.paperRule
import com.locusable.ginkgo.ui.paperShape
import com.locusable.ginkgo.ui.presentPaperDialog
import com.locusable.ginkgo.ui.restoreTileScroll
import com.locusable.ginkgo.ui.rule
import com.locusable.ginkgo.ui.showPaperDialog
import com.locusable.ginkgo.ui.tileScroll
import com.locusable.ginkgo.update.UpdateFlow
import com.locusable.ginkgo.wallpaper.WallpaperExport
import java.io.File
import java.util.concurrent.Executors

class InkActivity : Activity() {
    private companion object {
        const val READ_LOCAL_BOOKS = 111
        const val APP_ICON_DP = 54
        const val APP_PIN_DP = 14
        const val ABOUT_TOP_DP = 18
        const val COVER_OUTLINE = 0xFFAEAEAE.toInt()
    }

    private val prefs by lazy { InkPreferences(this) }
    private val updateFlow = lazy { UpdateFlow(this) }
    private lateinit var navigation: LinearLayout
    private val settingsPage by lazy {
        SettingsPage(this, prefs,
            onTabsChanged = ::refreshNavigation,
            openWeReadAccount = ::manageWeReadAccount,
            grayscale = grayscale,
            exportWallpaper = { wallpaperExport.value.request() },
            checkUpdate = { updateFlow.value.check() },
        )
    }
    private val catalog by lazy { AppCatalog(this) }
    private val folderWorker = Executors.newSingleThreadExecutor()
    private val covers by lazy { ShelfCovers(applicationContext) }
    private val grayscale = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
    @Suppress("DEPRECATION")
    private val installedVersion by lazy {
        val info = packageManager.getPackageInfo(packageName, 0)
        val build = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        "${info.versionName.orEmpty()} ($build)"
    }
    private val appList = lazy {
        AppListCache(applicationContext, catalog, { resumed && page == LauncherPage.APPS }, { render() })
    }
    private val visiblePages get() = buildList {
        add(LauncherPage.HOME)
        if (prefs.showAppsTab) add(LauncherPage.APPS)
        if (prefs.showShelfTab) add(LauncherPage.SHELF)
        if (prefs.showAboutTab) add(LauncherPage.ABOUT)
        add(LauncherPage.SETTINGS)
    }
    private var page = LauncherPage.HOME
    private var renderedPages = emptyList<LauncherPage>()
    private var renderedPins = emptyList<String>()
    private var renderedPage = LauncherPage.HOME
    private var appsScroll = TileScroll()
    private var shelfScroll = TileScroll()
    private var restoredFolder: ShelfReturnFolder? = null
    private var restoringShelfScroll = false
    private var localSearchReady = false
    private var filteredScroll = TileScroll()
    private var shelfQuery = ""
    private var renderedShelfQuery = ""
    private var shelfSearchField: EditText? = null
    private var localMatches = emptyList<ShelfEntry.Local>()
    private var searchTask: java.util.concurrent.Future<*>? = null
    private var searchGeneration = 0
    private var folderTrail = emptyList<FolderLocation>()
    private var folderContents: FolderContents = FolderContents.Loading
    private var folderRequest = 0
    private var openFolderContents: FolderContents = FolderContents.Loading
    private var openFolderRequest = 0
    private var selectingFolder = false
    private var folderDialog: ShelfFolderWindow? = null
    private var folderViewport: ShelfViewport? = null
    private var renderedFolderId: String? = null
    private val folderScroll = mutableMapOf<String, TileScroll>()
    private val weRead by lazy { WeReadController.get(this) }
    private val weReadHistory by lazy { WeReadOpenHistory(applicationContext) }
    private val weReadCovers = lazy { WeReadCovers.get(applicationContext) }
    private val weReadCoverOwner = Any()
    private var weReadGroup: String? = null
    private var observedSnapshot: WeReadSnapshot? = null
    private var loginDialog: WeReadLoginWindow? = null
    private val wallpaperExport = lazy {
        WallpaperExport(this, prefs, weRead, weReadHistory, covers, weReadCovers.value,
            isSettingsActive = { resumed && page == LauncherPage.SETTINGS },
            refreshLocalReading = { ready -> homeReading.value.refreshLocal(::canReadLocalBooks, ready) },
        )
    }
    private var resumed = false
    private var observingWeRead = false
    private val homeReading = lazy { HomeReading(prefs, weReadHistory) }
    private var homeReadingTarget: WeReadReadingTarget? = null
    private var renderedHome: HomeReadingModel? = null
    private var renderedPositions: ShelfPositions? = null
    private var renderedShelfSources: ShelfSources? = null
    private var dayDialog: Dialog? = null
    private var refreshDayDialog: (() -> Unit)? = null
    private var dayRows = emptyList<ShelfRowCovers>()
    private var homeLocalCovers = emptyList<ShelfCovers.Target<*>>()
    private var renderedOnlineCovers = emptyList<WeReadCovers.Target>()
    private val weReadChanged: () -> Unit = {
        val current = weRead.snapshot
        val previous = observedSnapshot
        observedSnapshot = current
        val shelfChanged = prefs.shelfSources.weRead && previous?.shelf !== current.shelf
        if (previous?.account != current.account) dayDialog?.dismiss()
        if (previous?.account != current.account && weReadGroup != null) dismissShelfFolder(refreshRoot = false)
        if (page == LauncherPage.HOME) {
            val accountChanged = previous?.account != current.account
            if (accountChanged) editDialog?.dismiss()
            if (accountChanged || shelfChanged) {
                reloadHomeReading()
                if (shelfChanged && !accountChanged) refreshDayDialog?.invoke()
            }
            val home = if (accountChanged || shelfChanged) currentHomeReading() else null
            if (home != null && (accountChanged || renderedHome != home)) {
                render(scrollY = body?.scrollY ?: 0, home = home)
            } else if (previous?.session?.cookies != current.session?.cookies) {
                bindOnlineCovers()
            }
        } else if (page == LauncherPage.SHELF) {
            if (prefs.shelfSources.weRead) {
                if (previous?.account != current.account || previous?.shelf !== current.shelf ||
                    (current.shelf == null && (previous?.session !== current.session || !prefs.shelfSources.local)) ||
                    (restoringShelfScroll && weRead.state != WeReadController.State.LOADING)) {
                    render()
                } else if (previous?.session?.cookies != current.session?.cookies) {
                    bindOnlineCovers()
                }
            }
        }
        if (page == LauncherPage.SETTINGS) {
            body?.let { settingsPage.updateAccount(it, weRead) }
            if (current.session != null && previous?.session?.account != current.session.account) weRead.loadProfile()
        }
        loginDialog?.render()
    }
    private val localOpener = LocalBookOpener(folderWorker, ::runOnUiThread)
    private var shelfOrderDirty = false
    private val mosaicRevisions = mutableMapOf<String, Int>()
    private var editDialog: Dialog? = null
    private var restoreUpdateFocus = false
    private var body: View? = null
    private data class ShelfViewport(val list: ListView, val opened: Map<String, Long>)
    private var shelfViewport: ShelfViewport? = null
    private var visibleShelfCovers: List<ShelfRowCovers>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        val tab = savedInstanceState?.getInt("page", 0) ?: 0
        page = LauncherPage.entries.getOrElse(tab) { LauncherPage.HOME }.takeIf { it in visiblePages } ?: LauncherPage.HOME
        appsScroll = TileScroll(savedInstanceState?.getInt("apps_row") ?: 0, savedInstanceState?.getInt("apps_offset") ?: 0)
        shelfScroll = TileScroll(savedInstanceState?.getInt("shelf_row") ?: 0, savedInstanceState?.getInt("shelf_offset") ?: 0,
            savedInstanceState?.getString("shelf_key"))
        if (page == LauncherPage.SHELF && savedInstanceState != null) {
            shelfQuery = savedInstanceState.getString("shelf_query").orEmpty()
            filteredScroll = savedInstanceState.getBundle("filtered_scroll").savedScroll()
            restoredFolder = savedInstanceState.getBundle("open_folder")?.let(ShelfReturnFolder::fromBundle)
            restoringShelfScroll = true
        }
        restoreUpdateFocus = page == LauncherPage.SETTINGS && savedInstanceState?.getBoolean("update_focus") == true
        savedInstanceState?.getString("update_apk")?.let {
            updateFlow.value.awaitingPermission = it
        }
    }

    private val dateChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (resumed && page == LauncherPage.HOME && renderedHome?.calendar?.today != java.time.LocalDate.now()) {
                reloadHomeReading()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        registerReceiver(dateChanged, IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        val previousBody = body
        refresh()
        observeWeRead()
        // onPause cancels outstanding loads; resume them even if refresh kept the same views.
        if (page == LauncherPage.SHELF) refreshVisibleShelfCovers()
        else if (body === previousBody) {
            bindOnlineCovers()
            showWeReadReading(listOfNotNull(homeReadingTarget))
        }
        refreshPageData()
        if (wallpaperExport.isInitialized()) wallpaperExport.value.resume()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && updateFlow.isInitialized()) updateFlow.value.showPendingOffer()
    }

    override fun onPostResume() {
        super.onPostResume()
        updateFlow.value.resume()
    }

    override fun onDestroy() {
        if (updateFlow.isInitialized()) updateFlow.value.close()
        editDialog?.dismiss()
        loginDialog?.dismiss()
        dismissShelfFolder(refreshRoot = false)
        if (wallpaperExport.isInitialized()) wallpaperExport.value.close()
        folderRequest++
        if (homeReading.isInitialized()) homeReading.value.close()
        if (appList.isInitialized()) appList.value.close()
        folderWorker.shutdownNow()
        covers.close()
        if (weReadCovers.isInitialized()) weReadCovers.value.hide(weReadCoverOwner)
        super.onDestroy()
    }

    override fun onPause() {
        unregisterReceiver(dateChanged)
        cancelShelfSearch()
        if (updateFlow.isInitialized()) updateFlow.value.pause()
        localOpener.cancel()
        cancelFolderRead()
        resumed = false
        dayDialog?.dismiss()
        weRead.hideReading(this)
        if (page == LauncherPage.SHELF) refreshVisibleShelfCovers()
        loginDialog?.dismiss()
        if (wallpaperExport.isInitialized()) wallpaperExport.value.pause()
        if (homeReading.isInitialized()) homeReading.value.cancelLoad()
        observeWeRead()
        if (weReadCovers.isInitialized()) weReadCovers.value.hide(weReadCoverOwner)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            if (updateFlow.isInitialized()) {
                updateFlow.value.dismissInteractive()
                updateFlow.value.awaitingPermission = null
            }
            editDialog?.dismiss()
            loginDialog?.dismiss()
            show(LauncherPage.HOME)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        rememberTileScroll()
        outState.putInt("page", page.ordinal)
        outState.putInt("apps_row", appsScroll.row)
        outState.putInt("apps_offset", appsScroll.offset)
        outState.putInt("shelf_row", shelfScroll.row)
        outState.putInt("shelf_offset", shelfScroll.offset)
        outState.putString("shelf_key", shelfScroll.key)
        outState.putString("shelf_query", shelfQuery)
        if (page == LauncherPage.SHELF) {
            outState.putBundle("filtered_scroll", filteredScroll.toSavedScroll())
            val paths = folderTrail.map { it.id }
            val open = restoredFolder ?: if (folderDialog?.dialog?.isShowing == true) {
                rememberFolderScroll()
                ShelfReturnFolder(paths, weReadGroup, weRead.snapshot.account,
                    folderScroll.filterKeys { it in paths || it == weReadGroup })
            } else null
            open?.let { outState.putBundle("open_folder", it.toBundle()) }
        }
        if (page == LauncherPage.SETTINGS) outState.putBoolean("update_focus", settingsPage.updateHasFocus(body))
        if (updateFlow.isInitialized()) outState.putString("update_apk", updateFlow.value.awaitingPermission)
    }

    @Deprecated("Android 8.1 uses key-based navigation")
    override fun onBackPressed() {
        when {
            page == LauncherPage.SHELF && (folderDialog != null || selectingFolder) -> backFromShelfFolder()
            page == LauncherPage.SHELF && shelfQuery.isNotEmpty() -> filterShelf("")
            page != LauncherPage.HOME -> show(LauncherPage.HOME)
            !isDefaultHome() -> super.onBackPressed()
        }
    }

    private fun refresh() {
        val home = if (page == LauncherPage.HOME) currentHomeReading() else null
        // Xiaomi may retain a HOME task and a separate launcher-entry task in the same process.
        if (body == null || renderedPages != visiblePages || page == LauncherPage.SETTINGS ||
            (page == LauncherPage.APPS && renderedPins != prefs.pinned()) ||
            (page == LauncherPage.SHELF && (shelfOrderDirty || renderedShelfSources != prefs.shelfSources ||
                renderedPositions != prefs.shelfPositions(weRead.snapshot.account))) ||
            (home != null && renderedHome != home)) {
            render(scrollY = body?.scrollY ?: 0, home = home)
        }
    }

    private fun show(next: LauncherPage) {
        if (next !in visiblePages) return
        localOpener.cancel()
        if (page != next) {
            if (page == LauncherPage.HOME && homeReading.isInitialized()) homeReading.value.cancelCounts()
            if (page == LauncherPage.SETTINGS && wallpaperExport.isInitialized()) wallpaperExport.value.leaveSettings()
            when (next) {
                LauncherPage.APPS -> appsScroll = TileScroll()
                LauncherPage.SHELF -> shelfScroll = TileScroll()
                else -> Unit
            }
        }
        if (next != LauncherPage.HOME) dayDialog?.dismiss()
        if (next != LauncherPage.SHELF) {
            restoringShelfScroll = false
            cancelShelfSearch()
            shelfQuery = ""
            localMatches = emptyList()
            dismissShelfFolder(refreshRoot = false)
        }
        page = next
        render()
        observeWeRead()
        refreshPageData()
    }

    private fun observeWeRead() {
        if (resumed && page == LauncherPage.SETTINGS) weRead.loadProfile()
        val observe = resumed && when (page) {
            LauncherPage.HOME -> prefs.shelfSources.weRead
            LauncherPage.SHELF, LauncherPage.SETTINGS -> true
            else -> false
        }
        if (observe == observingWeRead) return
        observingWeRead = observe
        if (observe) weRead.observe(weReadChanged) else weRead.unobserve(weReadChanged)
    }

    private fun refreshPageData() {
        if (!resumed || isDestroyed) return
        when (page) {
            LauncherPage.APPS -> return appList.value.refresh()
            LauncherPage.HOME -> reloadHomeReading()
            LauncherPage.SHELF -> {
                if (shelfQuery.isNotEmpty()) loadShelfMatches()
                reloadFolder()
                if (folderDialog != null) reloadOpenFolder() else restoreShelfFolder()
            }
            else -> return
        }
        if (prefs.shelfSources.local) reloadLocalReading()
        if (prefs.shelfSources.weRead) weRead.whenLoaded {
            if (resumed && !isDestroyed && (page == LauncherPage.HOME || page == LauncherPage.SHELF) &&
                prefs.shelfSources.weRead) weRead.sync()
        }
    }

    private fun rememberTileScroll() {
        val position = (body as? ListView)?.tileScroll() ?: return
        when (renderedPage) {
            LauncherPage.APPS -> appsScroll = position
            LauncherPage.SHELF -> if (restoringShelfScroll) return
                else if (renderedShelfQuery.isEmpty()) shelfScroll = position
                else if (renderedShelfQuery == shelfQuery) filteredScroll = position
            else -> Unit
        }
    }

    private fun render(scrollY: Int = 0, resetAppsScroll: Boolean = false, home: HomeReadingModel? = null) {
        rememberTileScroll()
        if (resetAppsScroll) appsScroll = TileScroll()
        val pages = visiblePages
        if (page !in pages) {
            dismissShelfFolder(refreshRoot = false)
            page = LauncherPage.HOME
        }
        if (page == LauncherPage.SHELF && folderDialog != null) {
            shelfOrderDirty = true
            renderShelfFolder()
            return
        }
        // Keep the IME's composing text attached while shelf data refreshes.
        val existingShelfPanel = (body?.parent as? LinearLayout)?.takeIf {
            page == LauncherPage.SHELF && renderedPage == page && renderedPages == pages &&
                canKeepShelfDraft(renderedShelfQuery, shelfQuery, shelfSearchField?.text) && renderedShelfSources == prefs.shelfSources
        }
        if (existingShelfPanel == null) shelfSearchField = null
        val panel = existingShelfPanel ?: column().apply {
            isFocusableInTouchMode = page == LauncherPage.SHELF
            defaultFocusHighlightEnabled = false
            val top = if (page == LauncherPage.ABOUT) ABOUT_TOP_DP else PAGE_TOP_DP
            setPadding(dp(PAGE_INSET_DP), dp(top), dp(PAGE_INSET_DP), 0)
        }
        val root = if (existingShelfPanel == null) column().apply {
            setBackgroundColor(Color.WHITE)
            addView(panel, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        } else null
        val withBooks = page == LauncherPage.SHELF
        val sort = if (page == LauncherPage.SHELF) ShelfSort.LAST_OPENED else ShelfSort.NAME
        val opened = if (withBooks) localShelfReading()?.opened.orEmpty() else emptyMap()
        val onlineOpened = if (withBooks) weReadHistory.times(weRead.snapshot.account) else emptyMap()
        val content = column().apply {
            setPadding(0, 0, 0, if (page == LauncherPage.HOME) 0 else dp(PAGE_BOTTOM_DP))
        }
        val coverTargets = mutableListOf<ShelfCovers.Target<*>>()
        val onlineCoverTargets = mutableListOf<WeReadCovers.Target>()
        var grid: ListView? = null
        homeReadingTarget = null
        when (page) {
            LauncherPage.HOME -> fillHome(content, coverTargets, onlineCoverTargets, home ?: currentHomeReading())
            LauncherPage.APPS -> {
                val pins = prefs.pinned()
                renderedPins = pins
                val pinnedKeys = pins.toSet()
                val apps = appList.value.entries
                if (apps == null) {
                    content.notice(if (appList.value.unavailable) "暂时无法读取应用列表" else "正在读取应用列表…")
                } else {
                    val byKey = apps.associateBy { it.key }
                    val ordered = pins.mapNotNull(byKey::get) + apps.filterNot { it.key in pinnedKeys }
                    grid = content.showApps(ordered, pinnedKeys, tile = ::appTile)
                }
            }
            LauncherPage.SHELF -> {
                shelfOrderDirty = false
                if (existingShelfPanel == null && prefs.shelfSources.let { it.local || it.weRead }) {
                    shelfSearchField = panel.shelfSearchEntry(shelfQuery, ::filterShelf)
                }
                renderedShelfQuery = shelfQuery
                grid = fillShelf(content, sort, opened, onlineOpened)
            }
            LauncherPage.ABOUT -> content.showAbout(installedVersion)
            LauncherPage.SETTINGS -> {
                restoreUpdateFocus = restoreUpdateFocus || (renderedPage == page && settingsPage.updateHasFocus(body))
                settingsPage.render(content, weRead)
            }
        }
        shelfViewport = if (page == LauncherPage.SHELF) grid?.let { watchShelfRows(it, opened) } else null
        val view = if (page == LauncherPage.HOME) content else if (grid == null) ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            addView(content, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        } else grid.apply {
            if (page == LauncherPage.SHELF) {
                clipToPadding = true
                setPadding(0, 0, 0, dp(8))
            }
            restoreTileScroll(if (page == LauncherPage.APPS) appsScroll else if (shelfQuery.isEmpty()) shelfScroll else filteredScroll)
        }
        existingShelfPanel?.removeView(body)
        body = view
        renderedPage = page
        panel.addView(view, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        if (root != null) {
            attachNavigation(root, pages)
            setContentView(root)
        }
        if (page == LauncherPage.SHELF) {
            if (restoringShelfScroll) {
                val sources = prefs.shelfSources
                val localReady = !sources.local || !canReadLocalBooks() ||
                    (if (shelfQuery.isEmpty()) folderContents != FolderContents.Loading else localSearchReady)
                if (localReady && (!sources.weRead || weRead.state != WeReadController.State.LOADING)) restoringShelfScroll = false
            }
            refreshVisibleShelfCovers()
        } else {
            visibleShelfCovers = null
            homeLocalCovers = coverTargets
            bindHomeLocalCovers()
            renderedOnlineCovers = onlineCoverTargets
            bindOnlineCovers()
            showWeReadReading(listOfNotNull(homeReadingTarget))
        }
        if (page == LauncherPage.SETTINGS && restoreUpdateFocus) {
            restoreUpdateFocus = false
            if (!view.isInTouchMode) settingsPage.focusUpdate(view)
        }
        if (view is ScrollView && scrollY > 0) {
            view.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    view.viewTreeObserver.removeOnPreDrawListener(this)
                    view.scrollTo(0, scrollY)
                    return true
                }
            })
        }
    }

    private fun watchShelfRows(list: ListView, opened: Map<String, Long>): ShelfViewport {
        onVisibleRowsChanged(list, ::refreshVisibleShelfCovers)
        return ShelfViewport(list, opened)
    }

    private fun onVisibleRowsChanged(list: ListView, changed: () -> Unit) {
        var scheduled = false
        list.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView, scrollState: Int) = Unit

            override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {
                if (scheduled) return
                scheduled = true
                view.postOnAnimation {
                    scheduled = false
                    if (view.isAttachedToWindow) changed()
                }
            }
        })
    }

    private fun refreshVisibleShelfCovers() {
        if (page != LauncherPage.SHELF) return
        val viewport = if (!resumed) null else if (folderDialog != null) folderViewport else shelfViewport
        val rows = viewport?.list?.let { list ->
            (0 until list.childCount).mapNotNull { list.getChildAt(it).tag as? ShelfRowCovers }
        }.orEmpty()
        if (rows == visibleShelfCovers) return
        visibleShelfCovers = rows
        covers.show(rows.flatMap { it.local }, ShelfSort.LAST_OPENED, viewport?.opened.orEmpty()) { location ->
            mosaicRevisions[location.id] ?: 0
        }
        renderedOnlineCovers = rows.flatMap { it.online }
        bindOnlineCovers()
        showWeReadReading(rows.flatMap { it.reading })
    }

    private fun showWeReadReading(targets: List<WeReadReadingTarget>) {
        if (targets.isEmpty() || !resumed || !prefs.shelfSources.weRead) {
            weRead.hideReading(this)
            return
        }
        val byId = targets.groupBy { it.book.id }
        weRead.showReading(this, byId.values.map { it.first().book }) { id, value ->
            byId[id]?.forEach { it.display(value) }
        }
    }

    private fun bindHomeLocalCovers() {
        covers.show(homeLocalCovers + dayRows.flatMap { it.local }, ShelfSort.NAME, emptyMap()) { 0 }
    }

    private fun bindOnlineCovers() {
        val targets = renderedOnlineCovers + dayRows.flatMap { it.online }
        if (targets.isNotEmpty() && resumed) {
            val snapshot = weRead.snapshot
            weReadCovers.value.show(weReadCoverOwner, snapshot.account, snapshot.session, targets)
        } else if (weReadCovers.isInitialized()) {
            weReadCovers.value.hide(weReadCoverOwner)
        }
    }

    private fun fillHome(
        content: LinearLayout, localCovers: MutableList<ShelfCovers.Target<*>>, onlineCovers: MutableList<WeReadCovers.Target>,
        model: HomeReadingModel,
    ) {
        renderedHome = model
        content.showHome(
            model.featured, model.calendar.today,
            featuredCover = { book -> resumeCover(book, localCovers, onlineCovers) },
            bindReading = { book, display -> homeReadingTarget = WeReadReadingTarget(book, display) },
            bindAuthor = { book, display -> bindBookAuthor(book, localCovers, display) },
            openBook = ::openShelfEntry,
        )
        content.showReadingCalendar(model.calendar) { openDayBooks(it, content.width) }
    }

    private fun openDayBooks(day: java.time.LocalDate, width: Int) {
        if (dayDialog?.isShowing == true) return
        localOpener.cancel()
        val window = dayBooksWindow(day, width)
        val dialog = window.dialog
        dayDialog = dialog
        val account = weRead.snapshot.account
        val sources = prefs.shelfSources
        var cancelLoad: (() -> Unit)? = null
        var displayed: com.locusable.ginkgo.shelf.DayBooks? = null
        var listOnScreen: ListView? = null
        fun refreshDay() {
            if (!resumed || !dialog.isShowing || dayDialog !== dialog) return
            val snapshot = weRead.snapshot
            if (snapshot.account != account || sources != prefs.shelfSources) {
                dialog.dismiss()
                return
            }
            cancelLoad?.invoke()
            cancelLoad = homeReading.value.booksOnDay(day, snapshot, sources, canReadLocalBooks()) { books ->
                if (!resumed || !dialog.isShowing || dayDialog !== dialog) return@booksOnDay
                cancelLoad = null
                if (!snapshot.matchesDayRequest(weRead.snapshot, sources, prefs.shelfSources)) {
                    refreshDay()
                    return@booksOnDay
                }
                if (books != null && books == displayed) return@booksOnDay
                val position = listOnScreen?.tileScroll()
                listOnScreen = null
                displayed = books
                dayRows = emptyList()
                bindHomeLocalCovers()
                bindOnlineCovers()
                if (books == null) {
                    window.showItemCount(0)
                    window.content.removeAllViews()
                    window.content.notice("暂时无法读取当天书目。")
                    return@booksOnDay
                }
                val list = window.showDayBooks(books) { book, targets ->
                    val open: (() -> Unit)? = if (book.entry == null) null else ({
                        val target = book.openTarget(account, weRead.snapshot, prefs.shelfSources)
                        if (target != null) openShelfEntry(target, origin = dialog) else {
                            localOpener.cancel()
                            toast("这本书暂时无法打开")
                            refreshDay()
                        }
                    })
                    coverTile(book.title, directory = false, online = book.entry is ShelfEntry.Online,
                        position = ShelfPosition.NORMAL, progress = null, bind = { art ->
                            book.entry?.let { bindBookCover(it, art, targets.local, targets.online) }
                        }, open = open).apply {
                        if (open != null && book.entry != null) {
                            buttonRole()
                            val description = contentDescription
                            val author = addAuthorLine()
                            bindBookAuthor(book.entry, targets.local) { name ->
                                author.text = name
                                contentDescription = "$description，作者：$name"
                            }
                        } else {
                            val status = "暂不可打开"
                            contentDescription = "$contentDescription，$status"
                            addAuthorLine().text = status
                        }
                    }
                } ?: return@booksOnDay
                listOnScreen = list
                position?.let(list::restoreTileScroll)
                onVisibleRowsChanged(list) {
                    if (dayDialog === dialog && dialog.isShowing && listOnScreen === list) {
                        val rows = (0 until list.childCount).mapNotNull { list.getChildAt(it).tag as? ShelfRowCovers }
                        if (rows != dayRows) {
                            dayRows = rows
                            bindHomeLocalCovers()
                            bindOnlineCovers()
                        }
                    }
                }
            }
        }
        refreshDayDialog = ::refreshDay
        refreshDay()
        dialog.setOnDismissListener {
            cancelLoad?.invoke()
            localOpener.cancel(dialog)
            if (dayDialog === dialog) {
                refreshDayDialog = null
                dayDialog = null
                dayRows = emptyList()
                if (resumed && !isDestroyed && page == LauncherPage.HOME) {
                    bindHomeLocalCovers()
                    bindOnlineCovers()
                }
            }
        }
    }

    private fun localShelfReading() = homeReading.value.localShelf.takeIf { prefs.shelfSources.local && canReadLocalBooks() }

    private fun reloadLocalReading() {
        val before = localShelfReading()
        homeReading.value.refreshLocal(::canReadLocalBooks) { local ->
            if (!resumed || isDestroyed || local == null || !prefs.shelfSources.local) return@refreshLocal
            when (page) {
                LauncherPage.HOME -> {
                    if (local != before) {
                        val home = currentHomeReading()
                        if (renderedHome != home) render(home = home)
                    }
                    reloadHomeReading()
                }
                LauncherPage.SHELF -> {
                    if (local.opened != before?.opened || local.directories != before?.directories) render()
                }
                else -> Unit
            }
        }
    }

    private fun reloadHomeReading() {
        homeReading.value.reload(weRead.snapshot) {
            if (resumed && !isDestroyed && page == LauncherPage.HOME) {
                val home = currentHomeReading()
                if (renderedHome != home) render(scrollY = body?.scrollY ?: 0, home = home)
                refreshDayDialog?.invoke()
            }
        }
    }

    private fun currentHomeReading() = homeReading.value.model(weRead.snapshot, canReadLocalBooks())

    private fun appTile(item: AppEntry, pinned: Boolean) = column().apply {
        val name = item.label
        contentDescription = if (pinned) "$name，已置顶" else name
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        setPadding(dp(2), dp(5), dp(2), 0)
        val tileWidth = (resources.configuration.screenWidthDp - 2 * PAGE_INSET_DP -
            (APP_COLUMNS - 1) * TILE_COLUMN_GAP_DP) / APP_COLUMNS
        val iconSize = minOf(APP_ICON_DP, (tileWidth - 2 * (APP_PIN_DP + 4)).coerceAtLeast(1))
        val icon = catalog.icon(item)?.let { original ->
            ImageView(this@InkActivity).apply {
                setImageDrawable(original)
                colorFilter = grayscale
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
        } ?: InkGlyph(this@InkActivity, InkGlyph.Kind.APP, sizeDp = minOf(36, iconSize))
        icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        addView(FrameLayout(this@InkActivity).apply {
            addView(icon, FrameLayout.LayoutParams(dp(iconSize), dp(iconSize), Gravity.CENTER))
            if (pinned) {
                addView(InkGlyph(this@InkActivity, InkGlyph.Kind.MOVE_TOP, sizeDp = APP_PIN_DP).apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, FrameLayout.LayoutParams(dp(APP_PIN_DP), dp(APP_PIN_DP), Gravity.TOP or Gravity.END).apply {
                    marginEnd = dp(((tileWidth - iconSize) / 2 - APP_PIN_DP - 4).coerceAtLeast(0))
                })
            }
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(iconSize)))
        gap(6)
        addView(label(name, ACTION_TEXT_SP).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            includeFontPadding = false
            setLines(2)
            ellipsize = TextUtils.TruncateAt.END
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        appAction(item, pinned)
    }

    private fun filterShelf(term: String) {
        if (shelfQuery == term) return
        localOpener.cancel()
        cancelFolderRead()
        shelfQuery = term
        restoringShelfScroll = false
        restoredFolder = null
        localSearchReady = false
        filteredScroll = TileScroll()
        localMatches = emptyList()
        loadShelfMatches()
        render()
    }

    private fun cancelShelfSearch() {
        searchGeneration++
        searchTask?.cancel(true)
        searchTask = null
    }

    private fun loadShelfMatches() {
        cancelShelfSearch()
        val term = shelfQuery
        if (term.isEmpty() || !prefs.shelfSources.local || !canReadLocalBooks()) return
        val request = searchGeneration
        searchTask = folderWorker.submit {
            val matches = matchingLocalBooks(term)
            runOnUiThread {
                if (request != searchGeneration || !resumed || page != LauncherPage.SHELF) return@runOnUiThread
                searchTask = null
                localSearchReady = true
                localMatches = matches
                render()
            }
        }
    }

    private fun fillShelf(
        content: LinearLayout, sort: ShelfSort, opened: Map<String, Long>, onlineOpened: Map<String, Long>,
    ): ListView? {
        val sources = prefs.shelfSources
        if (sources != renderedShelfSources) {
            renderedShelfSources = sources
            if (!sources.local) {
                folderContents = FolderContents.Loading
                folderRequest++
            }
        }
        val snapshot = weRead.snapshot
        val cloudShelf = snapshot.shelf.takeIf { sources.weRead }
        val positions = prefs.shelfPositions(snapshot.account)
        renderedPositions = positions
        val local = folderContents.takeIf { sources.local }
        val entries = buildList {
            if (shelfQuery.isEmpty()) {
                (local as? FolderContents.Items)?.entries?.forEach { add(ShelfEntry.Local(it)) }
                cloudShelf?.root.orEmpty().forEach { add(ShelfEntry.Online(it)) }
            } else {
                if (sources.local && canReadLocalBooks()) addAll(localMatches)
                val query = ShelfTitleQuery(shelfQuery)
                for (book in cloudShelf?.books.orEmpty()) if (query.matches(book.name)) add(ShelfEntry.Online(book))
            }
        }.orderedOnShelf(sort, opened, onlineOpened, positions, directories = localShelfReading()?.directories.orEmpty())
        val message = if (entries.isEmpty()) when {
            !sources.local && !sources.weRead -> "未开启书架来源"
            local == FolderContents.Loading -> "正在读取书架…"
            local == FolderContents.PermissionRequired -> null
            searchTask != null -> "正在筛选书架…"
            shelfQuery.isNotEmpty() -> "没有找到匹配的书，试试更短的书名"
            local == FolderContents.Unavailable -> "暂时无法读取设备中的 Books 文件夹"
            local == FolderContents.Missing -> "把本地图书放入设备的 Books 文件夹后，在多看书架刷新"
            !sources.local && snapshot.account == null && weRead.state == WeReadController.State.IDLE -> "在设置中登录微信读书后，书架会显示在这里"
            else -> "暂无可显示的书籍"
        } else null
        return content.showShelfGrid(ShelfPageModel(local == FolderContents.PermissionRequired, message, entries),
            sort, onlineOpened, positions)
    }

    private fun LinearLayout.showShelfGrid(
        model: ShelfPageModel, sort: ShelfSort, onlineOpened: Map<String, Long>, positions: ShelfPositions,
    ): ListView? = showShelf(model, ::requestBooksPermission) { entry, covers ->
        shelfTile(entry, covers.local, covers.online, sort, onlineOpened,
            positions = positions, rootShelf = !model.inFolder, reading = covers.reading)
    }

    private fun openShelfGroup(group: String) {
        restoredFolder = null
        localOpener.cancel()
        cancelFolderRead()
        folderTrail = emptyList()
        weReadGroup = group
        renderShelfFolder()
    }

    private fun openWeReadBook(book: WeReadEntry.Book) {
        localOpener.cancel()
        val requestedAt = System.currentTimeMillis()
        if (!tryStart(WeReadBookLink.intent(book.id))) {
            val fallback = WeReadBookLink.fallback(book.readerLink)
            if (fallback == null || !tryStart(fallback)) {
                toast("未找到支持续读链接的微信读书墨水屏版")
                return
            }
        }
        weRead.snapshot.account?.let { weReadHistory.record(it, book.id, book.name, requestedAt) }
        weRead.refreshReadingAfterOpen(book.id)
        weRead.hideReading(this)
        shelfOrderDirty = true
    }

    private fun openShelfEntry(entry: ShelfEntry, origin: Dialog? = null) {
        if (origin != null && !origin.isShowing) return
        if (!entry.directory) {
            restoredFolder = null
            cancelFolderRead()
        }
        when (entry) {
            is ShelfEntry.Local -> openFolderItem(entry.item, origin)
            is ShelfEntry.Online -> when (val item = entry.entry) {
                is WeReadEntry.Book -> openWeReadBook(item)
                is WeReadEntry.Group -> openShelfGroup(item.id)
            }
        }
    }

    private fun openFolderItem(item: FolderItem, origin: Dialog?) {
        if (item.isDirectory) {
            navigateFolder(folderTrail + item.location)
            return
        }
        localOpener.open(item, origin) { bookId, size ->
            if (!resumed || isDestroyed || origin?.isShowing == false) return@open
            if (bookId == null) {
                toast("文件已变化或无法读取，正在刷新书架")
                reloadLocalReading()
                if (page == LauncherPage.SHELF) {
                    reloadFolder()
                    reloadOpenFolder()
                    if (shelfQuery.isNotEmpty()) loadShelfMatches()
                } else refreshDayDialog?.invoke()
                return@open
            }
            if (!tryStart(DuokanBookLink.intent(bookId))) {
                toast("未找到支持续读链接的多看阅读器")
                return@open
            }
            prefs.recordBookOpen(item.location, bookId, ShelfEntry.Local(item).displayTitle, size)
            File(item.location.id).parent?.let { id -> mosaicRevisions[id] = (mosaicRevisions[id] ?: 0) + 1 }
            shelfOrderDirty = true
        }
    }

    private fun shelfTile(
        entry: ShelfEntry, localCovers: MutableList<ShelfCovers.Target<*>>, onlineCovers: MutableList<WeReadCovers.Target>,
        sort: ShelfSort, onlineOpened: Map<String, Long>, positions: ShelfPositions, rootShelf: Boolean = false,
        reading: MutableList<WeReadReadingTarget>? = null,
    ): View {
        val onlineBook = (entry as? ShelfEntry.Online)?.entry as? WeReadEntry.Book
        val origin = if (rootShelf) null else folderDialog?.dialog
        val progress = if (onlineBook != null && reading != null) ShelfProgress(this) else null
        return coverTile(entry.displayTitle, entry.directory, online = entry is ShelfEntry.Online, position = positions[entry],
            progress = progress, bind = { cover ->
                when {
                    !entry.directory -> bindBookCover(entry, cover, localCovers, onlineCovers)
                    entry is ShelfEntry.Local -> localCovers.add(ShelfCovers.Target.Directory(entry.item.location, positions) { faces ->
                        cover.showFolderPreview(faces)
                    })
                    entry is ShelfEntry.Online -> {
                        val group = entry.entry as WeReadEntry.Group
                        val books = group.books.map(ShelfEntry::Online).orderedOnShelf(sort, emptyMap(), onlineOpened, positions).take(4)
                            .map { it.entry as WeReadEntry.Book }
                        val panels = cover.showFolderPreview(books.map { ShelfCovers.Face(it.name, null) }, fileNames = false)
                        for ((index, book) in books.withIndex()) {
                            onlineCovers.add(WeReadCovers.Target(book) { bitmap -> panels[index].showCoverBitmap(bitmap) })
                        }
                    }
                }
            }) { openShelfEntry(entry, origin) }.apply {
            if (!entry.directory) {
                val author = addAuthorLine()
                val description = contentDescription
                fun describe() {
                    contentDescription = description.toString() +
                        (if (author.text.isEmpty()) "" else "，作者：${author.text}") +
                        (progress?.percent?.let { "，已读 $it%" } ?: "")
                }
                describe()
                bindBookAuthor(entry, localCovers) { name ->
                    author.text = name
                    describe()
                }
                if (reading != null && onlineBook != null && progress != null) {
                    reading.add(WeReadReadingTarget(onlineBook) { value ->
                        progress.show(value?.percent)
                        describe()
                    })
                }
            }
            shelfPositionAction(entry)
        }
    }

    private fun LinearLayout.addAuthorLine() = context.bookAuthorLabel().apply {
        textSize = 13f
        addView(this, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(3) })
    }

    private fun bindBookAuthor(book: ShelfEntry, localCovers: MutableList<ShelfCovers.Target<*>>, display: (String) -> Unit) {
        when (book) {
            is ShelfEntry.Local -> if (book.item.coverFormat == CoverFormat.EPUB) {
                localCovers.add(ShelfCovers.Target.Author(book.item, display))
            }
            is ShelfEntry.Online -> (book.entry as? WeReadEntry.Book)?.author?.let(display)
        }
    }

    private fun resumeCover(
        book: ShelfEntry, localCovers: MutableList<ShelfCovers.Target<*>>, onlineCovers: MutableList<WeReadCovers.Target>,
    ): View = CoverFrame().apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        val artwork = FrameLayout(context).apply { showCoverTitle(book.displayTitle) }
        addView(artwork, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        bindBookCover(book, artwork, localCovers, onlineCovers)
    }

    private fun bindBookCover(
        book: ShelfEntry, artwork: FrameLayout,
        localCovers: MutableList<ShelfCovers.Target<*>>, onlineCovers: MutableList<WeReadCovers.Target>,
    ) {
        when (book) {
            is ShelfEntry.Local -> if (book.item.coverFormat != null) {
                localCovers.add(ShelfCovers.Target.File(book.item) { artwork.showCoverBitmap(it) })
            }
            is ShelfEntry.Online -> (book.entry as? WeReadEntry.Book)?.let { entry ->
                onlineCovers.add(WeReadCovers.Target(entry) { artwork.showCoverBitmap(it) })
            }
        }
    }

    private fun coverTile(
        name: String, directory: Boolean, online: Boolean, position: ShelfPosition,
        progress: ShelfProgress?, bind: (FrameLayout) -> Unit, open: (() -> Unit)?,
    ) = column().apply {
        contentDescription = buildString {
            if (directory) append("目录，")
            append(name)
            if (online) append("，微信读书")
            if (position == ShelfPosition.PINNED) append("，已置顶")
            if (position == ShelfPosition.SUNK) append("，已沉底")
        }
        val artwork = FrameLayout(this@InkActivity).apply {
            if (!directory) showCoverTitle(name)
            else if (!online) showFolderPreview(emptyList())
        }
        val cover = CoverFrame(outlined = !directory).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(artwork, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            if (progress != null) addView(progress, FrameLayout.LayoutParams(MATCH_PARENT, dp(1) + dp(2), Gravity.BOTTOM).apply {
                setMargins(dp(1), 0, dp(1), dp(1))
            })
            val badge = when (position) {
                ShelfPosition.PINNED -> InkGlyph.Kind.MOVE_TOP
                ShelfPosition.SUNK -> InkGlyph.Kind.MOVE_BOTTOM
                ShelfPosition.NORMAL -> null
            }
            if (badge != null) addView(InkGlyph(this@InkActivity, badge, sizeDp = 17).apply {
                background = paperShape(LINE)
            }, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.TOP or Gravity.END).apply {
                topMargin = dp(4)
                marginEnd = dp(4)
            })
        }
        bind(artwork)
        addView(cover, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        gap(7)
        addBookTitle(name, LABEL_TEXT_SP, directory)
        if (open != null) action(click = open) else importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    private inner class CoverFrame(outlined: Boolean = true) : FrameLayout(this@InkActivity) {
        init { if (outlined) foreground = paperShape(COVER_OUTLINE, Color.TRANSPARENT) }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val width = MeasureSpec.getSize(widthMeasureSpec)
            val height = coverHeight(width)
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        }
    }

    private fun FrameLayout.showCoverTitle(name: String, compact: Boolean = false) {
        removeAllViews()
        setBackgroundColor(PRESS_FILL)
        val inset = dp(if (compact) 5 else 10)
        val volume = volumeTitle(name)
        addView(column().apply {
            setPaddingRelative(inset, dp(if (compact) 8 else 16), inset, dp(if (compact) 7 else 14))
            addView(paperRule(INK), LinearLayout.LayoutParams(dp(if (compact) 11 else 20), dp(if (compact) 1 else 2)))
            gap(if (compact) 4 else 9)
            addView(label(bookTitlePreview(volume?.first ?: name), if (compact) 10f else 15f,
                face = Typeface.create("serif", Typeface.NORMAL)).apply {
                gravity = Gravity.TOP or Gravity.START
                includeFontPadding = false
                balanceLines()
                maxLines = if (compact) 3 else 4
                ellipsize = TextUtils.TruncateAt.END
                setLineSpacing(dp(if (compact) 1 else 2).toFloat(), 1f)
            }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            if (volume != null) addView(label(volume.second, if (compact) 9f else 12f, tone = SOFT_INK).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
            })
            gap(if (compact) 3 else 5)
            rule(LINE)
        }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun FrameLayout.showCoverBitmap(bitmap: Bitmap) {
        removeAllViews()
        setBackgroundColor(Color.WHITE)
        addView(ImageView(this@InkActivity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            cropToPadding = true
            colorFilter = grayscale
            setImageBitmap(bitmap)
        }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun FrameLayout.showFolderPreview(faces: List<ShelfCovers.Face>, fileNames: Boolean = true): List<FrameLayout> {
        removeAllViews()
        val panels = ArrayList<FrameLayout>(4)
        val gutter = dp(3)
        addView(column().apply {
            repeat(2) { line ->
                addView(horizontal().apply {
                    repeat(2) { column ->
                        val panel = FrameLayout(this@InkActivity)
                        panels.add(panel)
                        val face = faces.getOrNull(line * 2 + column)
                        if (face != null) {
                            if (face.bitmap != null) panel.showCoverBitmap(face.bitmap)
                            else panel.showCoverTitle(if (fileNames) face.name.substringBeforeLast('.') else face.name, compact = true)
                        } else {
                            panel.setBackgroundColor(PRESS_FILL)
                        }
                        panel.foreground = paperShape(COVER_OUTLINE, Color.TRANSPARENT)
                        addView(panel, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply {
                            if (column > 0) marginStart = gutter
                        })
                    }
                }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply {
                    if (line > 0) topMargin = gutter
                })
            }
        }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        return panels
    }

    private fun restoreShelfFolder() {
        val saved = restoredFolder ?: return
        if (!resumed || page != LauncherPage.SHELF || selectingFolder) return
        if (saved.paths.isNotEmpty() && prefs.shelfSources.local && canReadLocalBooks()) {
            loadOpenFolder(saved.paths.map { FolderLocation(it, File(it).name) }, selecting = true)
        } else if (saved.group != null && prefs.shelfSources.weRead) {
            weRead.whenLoaded {
                if (restoredFolder !== saved || !resumed || page != LauncherPage.SHELF) return@whenLoaded
                restoredFolder = null
                saved.groupIn(weRead.snapshot)?.let { group ->
                    folderScroll.putAll(saved.scroll)
                    openShelfGroup(group)
                }
            }
        } else restoredFolder = null
    }

    private fun rememberFolderScroll() {
        renderedFolderId?.let { id -> folderViewport?.list?.tileScroll()?.let { folderScroll[id] = it } }
    }

    private fun shelfContentWidth() = body?.width?.takeIf { it > 0 } ?: (resources.displayMetrics.widthPixels - dp(2 * PAGE_INSET_DP))

    private fun navigateFolder(trail: List<FolderLocation>) {
        restoredFolder = null
        localOpener.cancel()
        loadOpenFolder(trail, selecting = true)
    }

    private fun backFromShelfFolder() {
        if (folderTrail.size > 1) navigateFolder(folderTrail.dropLast(1)) else dismissShelfFolder()
    }

    private fun renderShelfFolder(shelfWidth: Int? = null) {
        val sources = prefs.shelfSources
        val snapshot = weRead.snapshot
        val folder = folderTrail.lastOrNull()?.takeIf { sources.local }
        val group = snapshot.shelf?.groups?.firstOrNull { sources.weRead && it.id == weReadGroup }
        val name = group?.name ?: folder?.name
        if (name == null) {
            dismissShelfFolder()
            return
        }
        rememberFolderScroll()
        val id = group?.id ?: requireNotNull(folder).id
        val sort = ShelfSort.LAST_OPENED
        val localReading = localShelfReading()
        val opened = localReading?.opened.orEmpty()
        val onlineOpened = weReadHistory.times(snapshot.account)
        val positions = prefs.shelfPositions(snapshot.account)
        val local = openFolderContents.takeIf { folder != null }
        val entries = buildList {
            (local as? FolderContents.Items)?.entries?.forEach { add(ShelfEntry.Local(it)) }
            group?.books.orEmpty().forEach { add(ShelfEntry.Online(it)) }
        }.orderedOnShelf(sort, opened, onlineOpened, positions, directories = localReading?.directories.orEmpty())
        val message = if (entries.isEmpty()) when (local) {
            FolderContents.PermissionRequired -> null
            FolderContents.Unavailable -> "无法读取此文件夹"
            else -> "这个文件夹没有书籍"
        } else null
        val parentPath = if (folderTrail.size > 1) folderTrail.dropLast(1).joinToString(" / ") { it.name } else null
        val window = folderDialog ?: ShelfFolderWindow(this, shelfWidth ?: shelfContentWidth(), ::backFromShelfFolder).also { created ->
            folderDialog = created
            created.dialog.setOnDismissListener { if (folderDialog === created) dismissShelfFolder() }
            created.dialog.setOnKeyListener { _, key, event ->
                if (key != KeyEvent.KEYCODE_BACK || folderTrail.size <= 1) false else {
                    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) backFromShelfFolder()
                    true
                }
            }
        }
        window.prepare(name, parentPath)
        window.showItemCount(entries.size, entries.any { it.directory })
        val list = window.content.showShelfGrid(
            ShelfPageModel(local == FolderContents.PermissionRequired, message, entries, inFolder = true),
            sort, onlineOpened, positions)
        folderViewport = list?.let {
            window.content.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            folderScroll[id]?.let(it::restoreTileScroll)
            watchShelfRows(it, opened)
        }
        renderedFolderId = id
        if (!window.dialog.isShowing) window.show()
        refreshVisibleShelfCovers()
    }

    private fun dismissShelfFolder(refreshRoot: Boolean = true) {
        restoredFolder = null
        val dialog = folderDialog?.dialog
        folderDialog = null
        weReadGroup = null
        folderTrail = emptyList()
        folderViewport = null
        renderedFolderId = null
        folderScroll.clear()
        openFolderContents = FolderContents.Loading
        cancelFolderRead()
        if (dialog == null) return
        localOpener.cancel(dialog)
        if (dialog.isShowing) dialog.dismiss()
        if (refreshRoot && page == LauncherPage.SHELF && resumed) {
            if (shelfOrderDirty) render() else refreshVisibleShelfCovers()
        }
    }

    private fun reloadFolder() {
        if (!prefs.shelfSources.local) return
        val request = ++folderRequest
        readFolder(null) { contents ->
            if (request != folderRequest || !prefs.shelfSources.local || contents == folderContents) return@readFolder
            folderContents = contents
            if (page == LauncherPage.SHELF) {
                if (folderDialog == null) render() else shelfOrderDirty = true
            }
        }
    }

    private fun cancelFolderRead() {
        openFolderRequest++
        selectingFolder = false
    }

    private fun reloadOpenFolder() = loadOpenFolder(folderTrail, selecting = false)

    private fun loadOpenFolder(trail: List<FolderLocation>, selecting: Boolean) {
        val location = trail.lastOrNull() ?: return
        val window = folderDialog
        if (!selecting && (selectingFolder || window == null)) return
        val shelfWidth = if (window == null) shelfContentWidth() else null
        val request = ++openFolderRequest
        selectingFolder = selecting
        readFolder(location) { contents ->
            if (request != openFolderRequest) return@readFolder
            selectingFolder = false
            if (!resumed || page != LauncherPage.SHELF || folderDialog !== window ||
                window?.dialog?.isShowing == false || !prefs.shelfSources.local) return@readFolder
            if (folderTrail == trail && openFolderContents == contents) return@readFolder
            restoredFolder?.let { saved ->
                restoredFolder = null
                if (contents !is FolderContents.Items) return@readFolder
                folderScroll.putAll(saved.scroll)
            }
            weReadGroup = null
            folderTrail = trail
            openFolderContents = contents
            renderShelfFolder(shelfWidth)
        }
    }

    private fun readFolder(location: FolderLocation?, deliver: (FolderContents) -> Unit) {
        val gate = when {
            Build.VERSION.SDK_INT > 28 -> FolderContents.Unsupported
            !hasBooksPermission() -> FolderContents.PermissionRequired
            else -> null
        }
        if (gate != null) {
            deliver(gate)
            return
        }
        folderWorker.execute {
            val result = FolderAccess.contents(location)
            runOnUiThread { if (!isDestroyed) deliver(result) }
        }
    }

    @Suppress("DEPRECATION")
    private fun hasBooksPermission() = checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun canReadLocalBooks() = Build.VERSION.SDK_INT <= 28 && hasBooksPermission()

    @Suppress("DEPRECATION")
    private fun requestBooksPermission() {
        requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), READ_LOCAL_BOOKS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        when (requestCode) {
            READ_LOCAL_BOOKS -> if (granted) {
                if (resumed && shelfQuery.isNotEmpty()) loadShelfMatches()
                if (resumed && prefs.shelfSources.local) reloadLocalReading()
                reloadFolder()
                reloadOpenFolder()
            } else toast("可在应用权限中允许 Ginkgo 读取存储")
            WallpaperExport.WRITE_PERMISSION_REQUEST -> wallpaperExport.value.onPermissionResult(granted)
        }
    }

    private fun manageWeReadAccount() {
        weRead.whenLoaded {
            if (!resumed || page != LauncherPage.SETTINGS || isDestroyed || loginDialog != null) return@whenLoaded
            if (weRead.snapshot.session != null || weRead.forgetFailed) confirmWeReadForget(signedIn = weRead.snapshot.session != null)
            else if (weRead.state == WeReadController.State.IDLE) showWeReadLoginDialog()
        }
    }

    private fun confirmWeReadForget(signedIn: Boolean) {
        if (weRead.state != WeReadController.State.IDLE) return
        val account = weRead.snapshot.account
        showPaperDialog(if (signedIn) "退出微信读书？" else "清除微信读书缓存？",
            "仅清除 Ginkgo 中的登录、书架缓存和打开记录，不影响微信读书。",
            if (signedIn) "退出登录" else "清除缓存") {
            if (account != weRead.snapshot.account) toast("账号已变更，请重新确认")
            else if (weRead.state != WeReadController.State.IDLE) toast("账号正在处理中，请稍后重试")
            else weRead.forget()
        }
    }

    private fun showWeReadLoginDialog() {
        val login = WeReadLoginWindow()
        loginDialog = login
        weRead.beginLogin()
        presentPaperDialog(login.dialog)
    }

    @Suppress("DEPRECATION") // Keep the footer reachable when the reader's OTP keyboard opens.
    private inner class WeReadLoginWindow {
        val dialog = paperDialog(secure = true)
        private val content = column().apply { gravity = Gravity.CENTER }
        private val scroll = ScrollView(this@InkActivity).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(content)
        }
        private var previous: Pair<WeReadController.State, WeReadController.Notice?>? = null
        private var submit: (() -> Unit)? = null
        private val confirm = paperButton("确认", primary = true) { submit?.invoke() }
        private val clear = if (weRead.snapshot.account == null) null else paperButton("清除本机缓存", primary = false) {
            dismiss()
            confirmWeReadForget(signedIn = false)
        }

        init {
            dialog.setOnDismissListener { stopLogin() }
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
            dialog.setContentView(paperDialogPanel().apply {
                addView(PaperDialogHeader(this@InkActivity, "微信读书登录", "关闭登录", ::dismiss))
                gap(12)
                addView(label("微信读书同步为非官方实现，可能失效或触发账号风控。请谨慎扫码。", LABEL_TEXT_SP).apply {
                    background = paperShape(LINE)
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                    setLineSpacing(dp(2).toFloat(), 1f)
                }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                gap(12)
                addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, dp(264), 1f))
                addView(confirm, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                    topMargin = dp(12)
                    gravity = Gravity.END
                })
                clear?.let {
                    addView(it, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                        topMargin = dp(6)
                        gravity = Gravity.CENTER_HORIZONTAL
                    })
                }
            })
        }

        fun dismiss() {
            stopLogin()
            dialog.dismiss()
        }

        private fun stopLogin() {
            if (loginDialog !== this) return
            loginDialog = null
            weRead.stopLogin()
        }

        fun render() {
            if (weRead.snapshot.session != null) {
                dismiss()
                return
            }
            val state = weRead.state
            val next = state to weRead.notice
            if (next == previous) return
            if (previous?.first == WeReadController.State.VERIFY && state != WeReadController.State.VERIFY) {
                dialog.currentFocus?.let { focused ->
                    getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(focused.windowToken, 0)
                    focused.clearFocus()
                }
            }
            previous = next
            submit = null
            content.removeAllViews()
            when (state) {
                WeReadController.State.SCAN -> {
                    message("使用手机微信扫一扫，并确认登录")
                    content.addView(wechatQr(checkNotNull(weRead.qr)), LinearLayout.LayoutParams(MATCH_PARENT, dp(222)))
                }
                WeReadController.State.VERIFY -> {
                    message(when (weRead.notice) {
                        WeReadController.Notice.BAD_CODE -> "验证码不正确，请重试。"
                        WeReadController.Notice.LOGIN_FAILED -> "暂时无法验证，请重试。"
                        else -> "输入微信读书登录页面显示的 4 位验证码。"
                    })
                    content.gap(12)
                    val code = EditText(this@InkActivity).apply {
                        inputType = InputType.TYPE_CLASS_NUMBER
                        filters = arrayOf(InputFilter.LengthFilter(4))
                        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                        isSaveEnabled = false
                        hint = "4 位验证码"
                        setSingleLine()
                    }
                    content.addView(code, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
                    confirm.text = "确认"
                    submit = {
                        val value = code.text.toString()
                        if (value.length == 4) weRead.submitCode(value) else toast("请输入 4 位验证码")
                    }
                }
                WeReadController.State.IDLE -> {
                    message(when (weRead.notice) {
                        WeReadController.Notice.LOGIN_TIMEOUT -> "二维码已过期。"
                        WeReadController.Notice.CODE_EXPIRED -> "验证码已过期，请重新扫码。"
                        WeReadController.Notice.LOGIN_STATUS_FAILED -> "暂时无法确认登录结果，请重新扫码。"
                        else -> "未能获取登录二维码，请重试。"
                    })
                    confirm.text = "重新扫码"
                    submit = weRead::beginLogin
                }
                WeReadController.State.VERIFYING -> message("正在验证登录…")
                WeReadController.State.SAVING -> message("正在完成登录…")
                else -> message("正在获取二维码…")
            }
            confirm.visibility = if (submit != null) View.VISIBLE else View.GONE
            clear?.visibility = if (state == WeReadController.State.SAVING) View.GONE else View.VISIBLE
            scroll.scrollTo(0, 0)
        }

        private fun message(text: String) {
            content.addView(label(text, ACTION_TEXT_SP, tone = SOFT_INK).apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    private fun wechatQr(modules: Array<BooleanArray>): View = object : View(this) {
        private val paint = Paint().apply { color = Color.BLACK }
        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(Color.WHITE)
            val step = minOf(width, height) / (modules.size + 8)
            val edge = modules.size * step
            val x = (width - edge) / 2
            val y = (height - edge) / 2
            for (row in modules.indices) for (column in modules[row].indices) {
                if (modules[row][column]) canvas.drawRect((x + column * step).toFloat(),
                    (y + row * step).toFloat(), (x + (column + 1) * step).toFloat(),
                    (y + (row + 1) * step).toFloat(), paint)
            }
        }
    }.apply { contentDescription = "微信读书登录二维码" }

    private fun View.appAction(item: AppEntry, pinned: Boolean, stroke: Int = Color.TRANSPARENT) {
        action(stroke) { openApp(item) }
        confirmOnLongPress(if (pinned) "取消置顶" else "置顶") { confirmPin(item) }
    }

    private fun View.shelfPositionAction(entry: ShelfEntry) {
        if (page != LauncherPage.SHELF) return
        val account = weRead.snapshot.account
        confirmOnLongPress("调整书架排序") { showShelfPosition(entry, account) }
    }

    private fun View.confirmOnLongPress(label: String, confirm: () -> Unit) {
        setOnLongClickListener { confirm(); true }
        buttonRole(longAction = label)
    }

    private fun showShelfPosition(entry: ShelfEntry, account: String?) {
        fun sameAccount() = entry is ShelfEntry.Local || (account != null && account == weRead.snapshot.account)
        if (editDialog?.isShowing == true || !sameAccount()) return
        localOpener.cancel()
        cancelFolderRead()
        showPositionOptions(entry.displayTitle, prefs.shelfPositions(account)[entry], shelfEntry = entry) { position ->
            if (!sameAccount()) return@showPositionOptions
            prefs.setShelfPosition(entry, account, position)
            if (entry is ShelfEntry.Local && !entry.directory) File(entry.id).parent?.let { id ->
                mosaicRevisions[id] = (mosaicRevisions[id] ?: 0) + 1
            }
            render(scrollY = body?.scrollY ?: 0)
            if (position == ShelfPosition.PINNED) {
                val viewport = if (folderDialog != null) folderViewport else shelfViewport
                viewport?.list?.restoreTileScroll(TileScroll(key = shelfAnchorKey(entry)))
            }
        }
    }

    private fun showPositionOptions(name: String, current: ShelfPosition, shelfEntry: ShelfEntry?, select: (ShelfPosition) -> Unit) {
        lateinit var dialog: Dialog
        val message = when (current) {
            ShelfPosition.PINNED -> "取消置顶后恢复默认排序。"
            ShelfPosition.SUNK -> "取消沉底后恢复默认排序。"
            ShelfPosition.NORMAL -> when {
                shelfEntry == null -> "置顶后排在应用页最前。"
                shelfEntry.directory -> "置顶排在当前列表最前，沉底排在最后。"
                else -> "置顶排在最前，沉底排在最后。沉底后仍可打开，续读和壁纸会跳过这本书。"
            }
        }
        val buttons = horizontal()
        fun option(label: String, position: ShelfPosition) {
            buttons.addView(paperButton(label, primary = false) {
                dialog.dismiss()
                select(position)
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                if (buttons.childCount > 0) marginStart = dp(10)
            })
        }
        when (current) {
            ShelfPosition.PINNED -> option("取消置顶", ShelfPosition.NORMAL)
            ShelfPosition.SUNK -> option("取消沉底", ShelfPosition.NORMAL)
            ShelfPosition.NORMAL -> {
                option("置顶", ShelfPosition.PINNED)
                if (shelfEntry != null) option("沉底", ShelfPosition.SUNK)
            }
        }
        dialog = showPaperDialog(name, message, extraContent = buttons, closeLabel = "关闭排序选项")
        trackEditDialog(dialog)
    }

    private fun openApp(item: AppEntry) {
        if (!tryStart(item.launchIntent())) toast("无法打开 ${item.label}")
    }

    private fun confirmPin(item: AppEntry) {
        if (editDialog?.isShowing == true) return
        val current = if (item.key in prefs.pinned()) ShelfPosition.PINNED else ShelfPosition.NORMAL
        showPositionOptions(item.label, current, shelfEntry = null) { position ->
            val pins = prefs.pinned() - item.key
            val pin = position == ShelfPosition.PINNED
            prefs.savePins(if (pin) listOf(item.key) + pins else pins)
            render(resetAppsScroll = pin)
        }
    }

    private fun trackEditDialog(dialog: Dialog) {
        editDialog = dialog
        dialog.setOnDismissListener { if (editDialog === dialog) editDialog = null }
    }

    private fun refreshNavigation() {
        val root = navigation.parent as LinearLayout
        root.removeView(navigation)
        attachNavigation(root, visiblePages)
    }

    private fun attachNavigation(root: LinearLayout, pages: List<LauncherPage>) {
        navigation = footer(pages)
        root.addView(navigation, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        renderedPages = pages
    }

    private fun footer(pages: List<LauncherPage>) = column().apply {
        setPadding(dp(PAGE_INSET_DP), 0, dp(PAGE_INSET_DP), dp(4))
        rule(INK)
        val tabs = horizontal()
        pages.forEach { item ->
            val selected = page == item
            val destination = item.title
            val cell = column().apply {
                contentDescription = destination
                isSelected = selected
                buttonRole()
                action { show(item) }
                addView(View(this@InkActivity).apply {
                    setBackgroundColor(if (selected) INK else Color.TRANSPARENT)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(dp(56), dp(3)).apply { gravity = Gravity.CENTER_HORIZONTAL })
                addView(horizontal().apply {
                    gravity = Gravity.CENTER
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    val glyph = when (item) {
                        LauncherPage.HOME -> InkGlyph.Kind.HOME
                        LauncherPage.SHELF -> InkGlyph.Kind.BOOK
                        LauncherPage.APPS -> InkGlyph.Kind.APP
                        LauncherPage.ABOUT -> InkGlyph.Kind.ABOUT
                        LauncherPage.SETTINGS -> InkGlyph.Kind.SETTINGS
                    }
                    val tone = if (selected) INK else SOFT_INK
                    addView(InkGlyph(context, glyph, 22, tone), dp(22), dp(22))
                    addView(label(destination, ROW_TEXT_SP, face = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT,
                        tone = tone), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(5) })
                }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            }
            tabs.addView(cell, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        }
        addView(tabs, LinearLayout.LayoutParams(MATCH_PARENT, dp(49)))
    }

    private fun isDefaultHome(): Boolean {
        @Suppress("DEPRECATION")
        val home = packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY,
        )
        return home?.activityInfo?.packageName == packageName
    }

    private fun tryStart(intent: Intent): Boolean = try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
