package `in`.evorez.browser.ui.browser

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.BrowserViewModel
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.GlassOver
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.backdropSource
import `in`.evorez.browser.design.glassSamples
import `in`.evorez.browser.design.rememberBackdrop
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.model.TabBarPosition
import `in`.evorez.browser.model.ToolbarStyle
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.shareText
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.applySystemBars
import `in`.evorez.browser.ui.settingsState
import kotlin.math.abs
import kotlin.math.roundToInt

/** Room between the toolbar and the page's end, or the edge of the screen. */
private val TOOLBAR_MARGIN = 8.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowserScreen() {
    val scope = app
    val vm = scope.vm
    val nav = scope.nav
    val activity = scope.activity
    val settings = settingsState()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val pageState = vm.page.collectAsStateWithLifecycle()
    // Progress ticks only move the progress bar, so they don't recompose the whole screen.
    val page by remember(pageState) { derivedStateOf { pageState.value.copy(progress = 0) } }
    val showProgress by remember(pageState) { derivedStateOf { pageState.value.run { loading && progress < 100 } } }
    val session by vm.session.collectAsStateWithLifecycle()
    val blockedTick = vm.blockedTick.collectAsStateWithLifecycle()
    val siteMap by scope.container.siteMap.collectAsStateWithLifecycle()
    val tab = tabs.selected

    var editing by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var siteOpen by remember { mutableStateOf(false) }
    var findOpen by remember(tab?.id) { mutableStateOf(false) }
    var addressMenu by remember { mutableStateOf(false) }

    val newTabPage = tab == null || UrlDisplay.isNewTab(tab.url)
    val error = tab?.let { vm.ownErrors[it.id] } ?: page.error
    val webPage = !newTabPage && error == null
    // The start page has nothing to uncover, so the toolbar is always whole there.
    val collapsed = vm.toolbarCollapsed && settings.minimizeToolbar && webPage

    val url = if (newTabPage) "" else error?.url ?: tab?.url.orEmpty()
    val policy = remember(url, settings, siteMap) { vm.policyFor(url) }
    // Counted per page, and only a changed count recomposes.
    val blocked by remember(tab?.id) { derivedStateOf { blockedTick.value; vm.blockedOnPage() } }
    val bookmarked by produceState<Boolean?>(null, url) {
        value = null
        if (url.startsWith("http")) scope.container.bookmarks.isBookmarked(url).collect { value = it }
    }

    // In the small window there is only the page, showing nothing but its video.
    val smallWindow = activity.inPictureInPicture
    LaunchedEffect(smallWindow) {
        if (!smallWindow) return@LaunchedEffect
        editing = false
        menuOpen = false
        siteOpen = false
        addressMenu = false
    }
    val video = webPage && page.media.isVideo && page.media.width > 0
    DisposableEffect(session, webPage) {
        activity.pageOnScreen = session.takeIf { webPage }
        onDispose { activity.pageOnScreen = null }
    }

    val state = ToolbarState(
        label = UrlDisplay.hostLabel(url),
        security = page.security,
        loading = page.loading,
        blocked = blocked,
        blockingEnabled = policy.blockingEnabled,
        tabCount = tabs.visibleTabs.size,
        private = tabs.privateMode,
        canGoBack = !newTabPage && vm.canGoBackInTab,
        canGoForward = !newTabPage && page.canGoForward,
        onNewTabPage = newTabPage,
        loadMillis = page.loadMillis.takeIf { webPage && !page.loading },
        bookmarked = bookmarked,
        video = video && page.media.playing && activity.hasPip,
        menuOpen = menuOpen,
        haptics = settings.haptics,
    )

    fun openTabs() {
        vm.captureThumbnail()
        nav.open(Screen.Tabs)
    }

    fun newTab() {
        vm.newTab()
        editing = true
    }

    val swipe = rememberTabSwipe(
        SwipeConfig(
            tabsState = { vm.tabs.value },
            swipeTabs = settings.swipeTabs,
            swipeUp = settings.swipeUpOverview,
            swipeDown = settings.minimizeToolbar && webPage,
            haptics = settings.haptics,
            sensitivity = settings.motion.gestureSensitivity / 100f,
            selectNeighbour = { vm.selectNeighbour(it) },
            openOverview = ::openTabs,
            collapse = { vm.toolbarCollapsed = true },
            thumbnail = { vm.thumbnails[it] },
            // The Floating pill carries Home instead of arrows: sideways there
            // walks history (right back, left forward) rather than switching tabs.
            historySwipe = settings.toolbarStyle == ToolbarStyle.FLOATING,
            goBack = { vm.goBack() },
            goForward = vm::goForward,
        ),
    )
    val actions = ToolbarActions(
        edit = { editing = true },
        site = { if (!newTabPage) siteOpen = true },
        reload = vm::reload,
        stop = vm::stop,
        home = vm::goHome,
        back = { vm.goBack() },
        forward = vm::goForward,
        history = { nav.open(Screen.History) },
        tabs = ::openTabs,
        newTab = ::newTab,
        menu = { menuOpen = true },
        swipe = swipe,
        expand = { vm.toolbarCollapsed = false },
        hold = { addressMenu = true },
        bookmark = vm::toggleBookmark,
        pictureInPicture = activity::enterPip,
        share = { if (url.startsWith("http")) activity.shareText(url, page.title) },
    )

    // Back walks the tab's history, then returns to the opener; at the root it leaves the app.
    val handlesBack = vm.canGoBackInTab || error != null ||
        (tab != null && (vm.fromOutside[tab.id] == true || tab.openerId != null))
    BackHandler(handlesBack) { if (!vm.goBack()) activity.moveTaskToBack(true) }
    BackHandler(findOpen) { findOpen = false }

    // Beside the page there is only more of the page: its own colours carry on to the edges.
    val colors = Evo.colors
    val darkened = settings.websiteDarkMode && colors.isDark && scope.container.engine.capabilities.algorithmicDarkening
    fun edge(color: Int?): Color {
        val own = color?.let { Color(it) } ?: return colors.background
        return if (darkened && own.luminance() > 0.5f) DARKENED_PAGE else own
    }
    val top by animateColorAsState(if (webPage) edge(page.topColor) else colors.background, Evo.motion.effects(), label = "top")
    val bottom by animateColorAsState(if (webPage) edge(page.bottomColor) else colors.background, Evo.motion.effects(), label = "bottom")
    val darkTop = if (webPage) edge(page.topColor).luminance() < DARK_PAGE else colors.isDark
    val darkBottom = if (webPage) edge(page.bottomColor).luminance() < DARK_PAGE else colors.isDark
    val darkTheme = colors.isDark
    // The theme is a key because changing it sets the system bars for every other screen.
    DisposableEffect(darkTop, darkBottom, darkTheme) {
        activity.applySystemBars(darkTop, darkBottom)
        onDispose { activity.applySystemBars(darkTheme) }
    }

    val density = LocalDensity.current
    // The page doesn't follow the interface's density setting.
    val pixelsPerCssPixel = LocalResources.current.displayMetrics.density
    val short = with(density) { LocalWindowInfo.current.containerSize.height.toDp() } < 480.dp
    val keyboard = WindowInsets.isImeVisible
    val shown = !findOpen && !keyboard && !smallWindow
    val docked = settings.toolbarStyle == ToolbarStyle.DOCK
    // The group strip rides above the whole toolbar, and goes away with it when
    // the toolbar shrinks to a row or a sheet takes its place.
    val showGroupStrip = shown && !collapsed && !menuOpen && !siteOpen && !addressMenu &&
        tabs.groupsInMode(tabs.privateMode).isNotEmpty()
    val groupStripSpace = if (showGroupStrip) GROUP_STRIP_HEIGHT + 8.dp else 0.dp
    // The profiles strip and the tab bar follow the toolbar: same glass, and
    // they come and go with it when it shrinks or a sheet covers it.
    val showProfiles = shown && !collapsed && !menuOpen && !siteOpen && !addressMenu
    val showTabBar = showProfiles && settings.tabBarPosition != TabBarPosition.OFF
    val stripSpace = (if (showProfiles) PROFILES_STRIP_HEIGHT + 8.dp else 0.dp) +
        (if (showTabBar && settings.tabBarPosition == TabBarPosition.BOTTOM) TAB_BAR_HEIGHT + 8.dp else 0.dp)
    // A docked toolbar sits flush on the navigation bar, so it needs no margin of its own.
    val belowToolbar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
        if (docked) 0.dp else TOOLBAR_MARGIN * 2
    val toolbarExtent = toolbarHeight(small = false, short, settings.toolbarStyle) + belowToolbar + groupStripSpace + stripSpace
    val coveredExtent = toolbarHeight(small = collapsed, short, settings.toolbarStyle) + belowToolbar
    var pageWidth by remember { mutableIntStateOf(0) }
    val needsRoom = rememberNeedsRoom(
        session,
        url,
        active = shown && webPage,
        javaScript = policy.javaScript,
        toolbarDp = with(density) { toolbarExtent.toPx() } / pixelsPerCssPixel,
        coveredDp = with(density) { coveredExtent.toPx() } / pixelsPerCssPixel,
        widthDp = pageWidth / pixelsPerCssPixel,
        loading = { pageState.value.loading },
    ) && shown && webPage

    val backdrop = rememberBackdrop()
    // The page is captured for the glass even while a video plays; the capture
    // just refreshes at a few frames per second then, instead of every frame.
    val blurred = backdrop.takeIf {
        shouldCaptureBrowserBackdrop((shown || findOpen) && !smallWindow, glassSamples())
    }
    SideEffect {
        backdrop.recordIntervalMs = backdropRecordIntervalMs(page.media.isVideo && page.media.playing)
    }
    val collapse = animateFloatAsState(if (collapsed) 1f else 0f, Evo.motion.spatial(0.001f), label = "toolbar")
    // Sheets take the toolbar's place, rather than lying over it.
    val covered = menuOpen || siteOpen || addressMenu
    val presence by animateFloatAsState(if (covered) 0f else 1f, Evo.motion.effects(), label = "toolbar presence")

    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Column(Modifier.fillMaxSize().background(if (smallWindow) Color.Black else colors.background).then(if (smallWindow) Modifier else Modifier.imePadding())) {
        // The start page paints its own background behind the status bar.
        if (!newTabPage && !smallWindow) Spacer(Modifier.fillMaxWidth().background(top).height(statusBar))
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            Box(
                Modifier.fillMaxSize().background(bottom)
                    .onSizeChanged {
                        pageWidth = it.width
                        swipe.width = it.width.toFloat()
                    }
                    .then(if (blurred != null) Modifier.backdropSource(blurred) else Modifier),
            ) {
                Box(Modifier.fillMaxSize().followSwipe(swipe).background(if (webPage) bottom else colors.background)) {
                    when {
                        newTabPage -> NewTabPage(onSearch = { editing = true }, topInset = statusBar, bottomInset = toolbarExtent)
                        error != null -> Box(Modifier.fillMaxSize().padding(bottom = toolbarExtent)) { ErrorPage(error) }
                        else -> {
                            Box(Modifier.fillMaxSize().padding(bottom = if (needsRoom) coveredExtent else 0.dp)) {
                                WebContent(session, vm, settings.edgeHistorySwipe)
                            }
                            PullIndicator(vm, 0.dp)
                        }
                    }
                }
                SwipePreview(swipe, tabs, thumbnail = { vm.thumbnails[it] })
                if (showProgress && !newTabPage && !smallWindow) {
                    LinearProgressIndicator(
                        progress = { pageState.value.progress / 100f },
                        modifier = Modifier.fillMaxWidth().height(2.5.dp).align(Alignment.TopCenter),
                        color = colors.accent,
                        trackColor = Color.Transparent,
                        drawStopIndicator = {},
                    )
                }
            }
            if (findOpen && !smallWindow) {
                GlassOver(darkBottom) {
                    FindBar(session, blurred, Modifier.align(Alignment.BottomCenter), onClose = { findOpen = false })
                }
            }
            if (shown) {
                Column(
                    Modifier.align(Alignment.BottomCenter)
                        .graphicsLayer {
                            alpha = presence
                            translationY = (1f - presence) * 24.dp.toPx()
                            // Each pane fades by itself, so the shadows aren't cut off at the edge of a layer.
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        }
                        .navigationBarsPadding()
                        .padding(vertical = if (docked) 0.dp else TOOLBAR_MARGIN),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (showProfiles && settings.tabBarPosition == TabBarPosition.BOTTOM) {
                        TabBar(
                            tabs, vertical = false, haptics = settings.haptics, backdrop = blurred,
                            onSelect = { vm.select(it) },
                            onClose = { vm.closeTab(it) },
                            onMove = { id, index -> vm.moveTab(id, index) },
                            onNewTab = { vm.newTab() },
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    if (showGroupStrip) {
                        TabGroupStrip(tabs, settings.haptics) { group ->
                            // Sessions live per tab, so jumping groups only changes the selection.
                            tabs.mostRecentInGroup(group.id)?.let { vm.select(it.id) }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    if (showProfiles) {
                        ProfilesStrip(tabs, settings.haptics, blurred) { vm.setPrivateMode(it) }
                        Spacer(Modifier.height(8.dp))
                    }
                    Toolbar(
                        state, actions, collapse = { collapse.value }, dark = darkBottom,
                        backdrop = blurred,
                        short = short,
                        style = settings.toolbarStyle,
                    )
                }
            }
            // The same tab bar along the other edges, when chosen in Settings.
            if (showTabBar && settings.tabBarPosition == TabBarPosition.TOP) {
                Box(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth()
                        .padding(top = statusBar + 8.dp, start = TOOLBAR_MARGIN, end = TOOLBAR_MARGIN),
                ) {
                    TabBar(
                        tabs, vertical = false, haptics = settings.haptics, backdrop = blurred,
                        onSelect = { vm.select(it) },
                        onClose = { vm.closeTab(it) },
                        onMove = { id, index -> vm.moveTab(id, index) },
                        onNewTab = { vm.newTab() },
                    )
                }
            }
            if (showTabBar && settings.tabBarPosition == TabBarPosition.LEFT) {
                Box(
                    Modifier.align(Alignment.CenterStart).fillMaxHeight()
                        .navigationBarsPadding().padding(start = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    TabBar(
                        tabs, vertical = true, haptics = settings.haptics, backdrop = blurred,
                        onSelect = { vm.select(it) },
                        onClose = { vm.closeTab(it) },
                        onMove = { id, index -> vm.moveTab(id, index) },
                        onNewTab = { vm.newTab() },
                    )
                }
            }
            if (showTabBar && settings.tabBarPosition == TabBarPosition.RIGHT) {
                Box(
                    Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                        .navigationBarsPadding().padding(end = 8.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    TabBar(
                        tabs, vertical = true, haptics = settings.haptics, backdrop = blurred,
                        onSelect = { vm.select(it) },
                        onClose = { vm.closeTab(it) },
                        onMove = { id, index -> vm.moveTab(id, index) },
                        onNewTab = { vm.newTab() },
                    )
                }
            }
        }
    }

    if (smallWindow) return
    if (editing) AddressEditor(initial = url, onClose = { editing = false })
    if (menuOpen) {
        MenuSheet(onDismiss = { menuOpen = false }, onFind = { findOpen = true }, onSite = { siteOpen = true })
    }
    if (addressMenu) AddressMenu(url, onDismiss = { addressMenu = false })
    if (siteOpen) SiteSheet(url, onDismiss = { siteOpen = false })
    vm.contextTarget?.let { (source, target) -> ContextMenuSheet(source, target) }
}

/** Pages darker than this get dark glass and light system icons. */
private const val DARK_PAGE = 0.3f

/** About what WebView turns a light page into when it darkens it. */
private val DARKENED_PAGE = Color(0xFF121212)

/** Hosts the current engine view, swapping it when the selected tab changes. */
@Composable
private fun WebContent(session: EngineSession?, vm: BrowserViewModel, edgeSwipe: Boolean) {
    AndroidView(
        factory = { context -> FrameLayout(context) },
        update = { frame ->
            val view = session?.view
            if (view == null) {
                frame.removeAllViews()
            } else if (view.parent !== frame) {
                (view.parent as? ViewGroup)?.removeView(view)
                frame.removeAllViews()
                frame.addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
        },
        onRelease = { it.removeAllViews() },
        // Observes edge swipes without consuming them, for devices using button navigation.
        modifier = Modifier.fillMaxSize().pointerInput(edgeSwipe) {
            if (!edgeSwipe) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val edge = 20.dp.toPx()
                val fromLeft = down.position.x < edge
                val fromRight = down.position.x > size.width - edge
                if (!fromLeft && !fromRight) return@awaitEachGesture
                var last = down.position
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (event.changes.size > 1) return@awaitEachGesture
                    last = change.position
                    if (!change.pressed) break
                }
                val dx = last.x - down.position.x
                val dy = last.y - down.position.y
                if (abs(dx) > 96.dp.toPx() && abs(dy) < abs(dx) / 2) {
                    if (fromLeft && dx > 0 && vm.canGoBackInTab) vm.goBack()
                    if (fromRight && dx < 0) vm.goForward()
                }
            }
        },
    )
}

@Composable
private fun PullIndicator(vm: BrowserViewModel, topInset: Dp) {
    val pull = vm.pullDistance
    if (pull <= 0f) return
    val density = LocalDensity.current
    val fraction = (pull / vm.pullThreshold()).coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().padding(top = topInset), contentAlignment = Alignment.TopCenter) {
        GlassSurface(
            Modifier.offset { IntOffset(0, (fraction * with(density) { 56.dp.toPx() }).roundToInt()) - with(density) { IntOffset(0, 24.dp.roundToPx()) } }
                .size(40.dp),
            cornerRadius = 20.dp,
        ) {
            CircularProgressIndicator(
                progress = { fraction },
                modifier = Modifier.align(Alignment.Center).size(20.dp),
                color = if (fraction >= 1f) Evo.colors.accent else Evo.colors.textMuted,
                strokeWidth = 2.dp,
                trackColor = Color.Transparent,
            )
        }
    }
}
