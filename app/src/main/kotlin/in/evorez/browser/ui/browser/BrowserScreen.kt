package `in`.evorez.browser.ui.browser

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.BrowserViewModel
import `in`.evorez.browser.design.Backdrop
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.backdropSource
import `in`.evorez.browser.design.glassSamples
import `in`.evorez.browser.design.rememberBackdrop
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.model.DoubleTapAction
import `in`.evorez.browser.model.PillPosition
import `in`.evorez.browser.model.TabBarPosition
import `in`.evorez.browser.model.ToolbarPlacement
import `in`.evorez.browser.model.ToolbarSettings
import `in`.evorez.browser.model.ToolbarStyle
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.settingsState
import `in`.evorez.browser.ui.shareText
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest

/** The invisible layer over the page that a tap uses to toggle the bars in fullscreen mode. */
const val FULLSCREEN_TAP_TAG = "fullscreen-tap-area"

/** How long the bars take to slide away in fullscreen mode. */
private const val FULLSCREEN_HIDE_MILLIS = 250

/** Ease-out for the fullscreen slide-away: fast start, gentle landing. */
private val FullscreenEaseOut = CubicBezierEasing(0f, 0f, 0.2f, 1f)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowserScreen() {
    val scope = app
    val vm = scope.vm
    val nav = scope.nav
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
    val collapsible = !newTabPage && error == null && !findOpen
    val collapsed = vm.toolbarCollapsed && collapsible
    val look = settings.toolbar
    val tabBar = settings.tabBar
    val isFullscreenMode = settings.isFullscreenMode
    // A split toolbar keeps its address at the top and its buttons at the bottom.
    val top = look.position == PillPosition.TOP && look.style != ToolbarStyle.SPLIT
    val free = look.isFree
    // The new tab page has nothing to uncover, so the toolbar is always whole there.
    // In fullscreen mode there is no minimised dot either: the bars are simply gone.
    val minimized = vm.toolbarMinimized && collapsible && !isFullscreenMode
    // Whether the address bar and toolbar are on screen. Outside fullscreen mode, and on
    // pages with nothing to uncover, they always are.
    val isToolbarVisible = !isFullscreenMode || !collapsible || vm.toolbarCollapse < 0.5f
    // In fullscreen mode the bars slide fully away instead of shrinking to a label or a dot.
    val effectiveLook = if (isFullscreenMode) look.copy(hideWhenScrolling = true) else look

    val url = if (newTabPage) "" else error?.url ?: tab?.url.orEmpty()
    val policy = remember(url, settings, siteMap) { vm.policyFor(url) }
    // Counted per page, and only a changed count recomposes.
    val blocked by remember(tab?.id) { derivedStateOf { blockedTick.value; vm.blockedOnPage() } }
    val bookmarked by produceState<Boolean?>(null, url, look.showBookmarkStar) {
        value = null
        if (look.showBookmarkStar && url.startsWith("http")) scope.container.bookmarks.isBookmarked(url).collect { value = it }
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
        handMode = settings.handMode,
        loadMillis = page.loadMillis.takeIf { look.showLoadTime && !newTabPage && error == null && !page.loading },
        bookmarked = bookmarked,
        tabBarTabs = if (tabBar.enabled) {
            tabs.visibleTabs.map { TabBarTab(it.id, it.url, it.title, it.id == tabs.selectedId) }
        } else {
            emptyList()
        },
    )

    fun openTabs() {
        vm.captureThumbnail()
        nav.open(Screen.Tabs)
    }

    fun newTab() {
        vm.newTab()
        editing = true
    }

    val context = scope.activity
    val doubleTap: (() -> Unit)? = when (settings.doubleTapAction) {
        DoubleTapAction.NONE -> null
        DoubleTapAction.MINIMIZE -> ({ vm.toolbarMinimized = true }).takeIf { collapsible && !isFullscreenMode }
        DoubleTapAction.SCROLL_TOP -> ({ session?.evaluate("window.scrollTo({top:0,behavior:'smooth'})") })
        DoubleTapAction.RELOAD -> vm::reload
        DoubleTapAction.NEW_TAB -> ({ vm.newTab() })
        DoubleTapAction.TAB_OVERVIEW -> ::openTabs
        DoubleTapAction.READER -> ({ if (tab != null && vm.readerAvailable[tab.id] == true) nav.open(Screen.Reader()) })
        DoubleTapAction.SHARE -> ({ if (url.isNotEmpty()) context.shareText(url) })
    }
    val mover = rememberToolbarMover(listOf(look.position, look.freeX, look.freeY, look.style, look.edgeGap))
    val snap = with(LocalDensity.current) { TOOLBAR_SNAP.toPx() }
    mover.enabled = look.isMovable
    mover.free = free
    mover.onDrop = { dropped, area ->
        val moved = ToolbarPlacement.drop(look, dropped.center.x, dropped.center.y, area.width, area.height, snap)
        if (moved != look) {
            scope.container.updateSettings { it.withToolbar { bar -> bar.copy(position = moved.position, freeX = moved.freeX, freeY = moved.freeY) } }
        }
        moved != look
    }
    // The tab bar has its own mover: held and dragged, it docks to the nearest edge.
    val tabBarMover = rememberToolbarMover(listOf(tabBar.position, tabBar.enabled, tabBar.height))
    tabBarMover.enabled = tabBar.enabled
    val currentTabBar by rememberUpdatedState(tabBar)
    tabBarMover.onDrop = { dropped, area ->
        val moved = ToolbarPlacement.dropTabBar(
            currentTabBar, dropped.left, dropped.top, dropped.right, dropped.bottom, area.width, area.height,
        )
        if (moved != currentTabBar) {
            scope.container.updateSettings { it.withTabBar { bar -> bar.copy(position = moved.position) } }
        }
        moved != currentTabBar
    }
    val panel = rememberPanelState()
    val swipe = rememberTabSwipe(
        SwipeConfig(
            tabsState = { vm.tabs.value },
            swipeTabs = settings.swipeTabs,
            swipeUp = settings.swipeUpOverview,
            swipeDown = settings.swipeDownCollapse && !newTabPage,
            haptics = settings.haptics,
            awayFromEdge = if (look.nearTop()) 1 else -1,
            sensitivity = settings.motion.gestureSensitivity / 100f,
            panel = panel.takeIf { look.dragToExpand },
            selectNeighbour = { vm.selectNeighbour(it) },
            openOverview = ::openTabs,
            collapse = { vm.toolbarCollapsed = true },
            thumbnail = { vm.thumbnails[it] },
        ),
    )
    val actions = ToolbarActions(
        edit = { editing = true },
        site = { if (!newTabPage) siteOpen = true },
        reload = vm::reload,
        stop = vm::stop,
        back = { vm.goBack() },
        forward = vm::goForward,
        history = { nav.open(Screen.History) },
        tabs = ::openTabs,
        newTab = ::newTab,
        menu = { menuOpen = true },
        doubleTap = doubleTap,
        swipe = swipe,
        hold = { addressMenu = true },
        bookmark = vm::toggleBookmark,
        mover = mover,
        selectTab = vm::select,
        closeTab = { vm.closeTab(it) },
        // In fullscreen mode a tap on the toolbar's background tucks it away.
        collapseOnTap = if (isFullscreenMode) {
            { if (isToolbarVisible) vm.toolbarCollapsed = true }
        } else {
            null
        },
    )

    // Back walks the tab's history, then returns to the opener; at the root it leaves the app.
    val handlesBack = vm.canGoBackInTab || error != null ||
        (tab != null && (vm.fromOutside[tab.id] == true || tab.openerId != null))
    BackHandler(handlesBack) { if (!vm.goBack()) scope.activity.moveTaskToBack(true) }
    BackHandler(findOpen) { findOpen = false }

    val colors = Evo.colors
    val themeColor = page.themeColor?.let { Color(it) }?.takeIf { settings.adaptiveTint && !newTabPage && !tabs.privateMode }
    val matchingTheme = themeColor?.takeIf { (it.luminance() < 0.5f) == colors.isDark }
    val chrome by animateColorAsState(matchingTheme ?: colors.surface, Evo.motion.effects(), label = "chrome")
    val keyboard = WindowInsets.isImeVisible

    // The glass pill floats over the page, unless the page needs that edge.
    val density = LocalDensity.current
    // The page doesn't follow the interface's density setting.
    val pixelsPerCssPixel = LocalResources.current.displayMetrics.density
    var pillExtent by remember { mutableIntStateOf(0) }
    var chromeHeight by remember { mutableIntStateOf(0) }
    var pageWidth by remember { mutableIntStateOf(0) }
    val floatingLayout = look.style != ToolbarStyle.BAR && !findOpen && !minimized && (top || !keyboard)
    val webPage = !newTabPage && error == null
    val docked = rememberDocked(
        session,
        url,
        active = floatingLayout && webPage && !free,
        javaScript = policy.javaScript,
        toolbarDp = pillExtent / pixelsPerCssPixel,
        widthDp = pageWidth / pixelsPerCssPixel,
        top = top,
        floatOver = look.floatOverPageBars,
        loading = { pageState.value.loading },
    )
    val floating = floatingLayout && (free || !(webPage && docked))
    val backdrop = rememberBackdrop()
    // Keep the WebView's video surface out of the live glass capture while it is playing.
    val blurred = backdrop.takeIf {
        shouldCaptureBrowserBackdrop(floating || minimized || tabBar.enabled, panel.visible, glassSamples(), page.media.isVideo && page.media.playing)
    }

    // The pill follows the finger while the page scrolls, and springs to rest otherwise.
    val motion = Evo.motion
    val collapse = remember { Animatable(0f) }
    LaunchedEffect(collapsible, floating, motion, isFullscreenMode) {
        snapshotFlow { vm.toolbarTracking to if (collapsible) vm.toolbarCollapse else 0f }.collectLatest { (tracking, value) ->
            // A docked pill resizes the page, so it only moves between its two states.
            val target = if (floating) value else round(value)
            // Hiding in fullscreen mode slides out over 250ms with an ease-out; showing
            // (a tap) springs back, like the rest of the interface.
            val spec: FiniteAnimationSpec<Float> = if (isFullscreenMode && target >= 1f) {
                tween(FULLSCREEN_HIDE_MILLIS, easing = FullscreenEaseOut)
            } else {
                motion.spatial(0.001f)
            }
            if (tracking && floating) collapse.snapTo(target) else collapse.animateTo(target, spec)
        }
    }
    fun expand() {
        vm.toolbarCollapsed = false
    }
    val wholeScreen = newTabPage && look.style != ToolbarStyle.BAR && look.style != ToolbarStyle.SPLIT
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding().takeIf { wholeScreen } ?: 0.dp
    val measure = Modifier.onSizeChanged { if (collapse.value == 0f) pillExtent = it.height }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(colors.background).imePadding()) {
            val band = if (newTabPage) colors.background else chrome
            when {
                // The start page paints its own background behind the status bar.
                wholeScreen -> {}
                minimized -> Spacer(Modifier.fillMaxWidth().background(band).windowInsetsTopHeight(WindowInsets.statusBars))
                look.style == ToolbarStyle.SPLIT -> Box(Modifier.fillMaxWidth().background(band).statusBarsPadding()) {
                    if (!isFullscreenMode || isToolbarVisible) AddressBand(state, actions, band)
                }
                top && look.style == ToolbarStyle.BAR -> Box(Modifier.fillMaxWidth().background(band).statusBarsPadding()) {
                    BarChrome(effectiveLook, state, actions, band, collapsed, ::expand, top = true, showHandle = !isFullscreenMode, fullscreenPill = isFullscreenMode)
                }
                // Above the page, so a pill being dragged off its edge stays in sight.
                top && !floating -> Box(Modifier.zIndex(1f).fillMaxWidth().background(band).statusBarsPadding()) {
                    GlassChrome(
                        effectiveLook, state, actions, top = true, collapse = { collapse.value }, onExpand = ::expand,
                        floating = false, backdrop = null, tint = null, modifier = measure, showHandle = !isFullscreenMode, fullscreenPill = isFullscreenMode,
                    )
                }
                else -> Spacer(Modifier.fillMaxWidth().background(band).windowInsetsTopHeight(WindowInsets.statusBars))
            }

            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                val extent = with(density) { pillExtent.toDp() }
                val topInset = statusBar + if (floating && top) extent else 0.dp
                // A free pill can cover the end of a list, which still has to scroll clear of it.
                val bottomInset = if (free) (look.height + 24).dp else if (floating && !top) extent else 0.dp
                val below = if (floating) 0.dp else with(density) { chromeHeight.toDp() }
                Box(
                    Modifier.fillMaxSize()
                        .padding(bottom = below)
                        .onSizeChanged {
                            pageWidth = it.width
                            swipe.width = it.width.toFloat()
                        }
                        .then(if (blurred != null) Modifier.backdropSource(blurred) else Modifier),
                ) {
                    Box(Modifier.fillMaxSize().followSwipe(swipe).background(colors.background)) {
                        when {
                            newTabPage -> NewTabPage(onSearch = { editing = true }, topInset = topInset, bottomInset = bottomInset)
                            error != null -> Box(Modifier.fillMaxSize().padding(top = topInset, bottom = bottomInset)) { ErrorPage(error) }
                            else -> {
                                WebContent(session, vm, settings.edgeHistorySwipe)
                                PullIndicator(vm, topInset)
                            }
                        }
                    }
                    SwipePreview(swipe, tabs, thumbnail = { vm.thumbnails[it] })
                    if (isFullscreenMode && collapsible) {
                        // A tap anywhere on the page tucks the bars away while they are
                        // showing; while they are collapsed only the little pill at the
                        // bottom brings them back. Scrolling, swiping and the page's own
                        // touches are left alone either way (see FullscreenTapTarget).
                        FullscreenTapTarget(
                            onTap = { if (isToolbarVisible) vm.toolbarCollapsed = true },
                            modifier = Modifier.fillMaxSize().testTag(FULLSCREEN_TAP_TAG),
                        )
                    }
                    if (showProgress && !newTabPage) {
                        LinearProgressIndicator(
                            progress = { pageState.value.progress / 100f },
                            modifier = Modifier.fillMaxWidth().height(2.5.dp).align(Alignment.TopCenter),
                            color = colors.accent,
                            trackColor = Color.Transparent,
                            drawStopIndicator = {},
                        )
                    }
                }

                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { chromeHeight = it.height }) {
                    when {
                        findOpen -> FindBar(session, onClose = { findOpen = false })
                        keyboard || top || minimized || free -> {}
                        look.style == ToolbarStyle.BAR -> BarChrome(effectiveLook, state, actions, band, collapsed, ::expand, top = false, showHandle = !isFullscreenMode, fullscreenPill = isFullscreenMode)
                        else -> GlassChrome(
                            effectiveLook, state, actions, top = false, collapse = { collapse.value }, onExpand = ::expand,
                            floating = floating, backdrop = blurred, tint = matchingTheme?.takeIf { floating },
                            modifier = measure.then(if (floating) Modifier else Modifier.background(band)),
                            showHandle = !isFullscreenMode,
                            fullscreenPill = isFullscreenMode,
                        )
                    }
                }
                if (floating && top) {
                    GlassChrome(
                        effectiveLook, state, actions, top = true, collapse = { collapse.value }, onExpand = ::expand,
                        floating = true, backdrop = blurred, tint = matchingTheme,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = statusBar).then(measure),
                        showHandle = !isFullscreenMode,
                        fullscreenPill = isFullscreenMode,
                    )
                }
            }
        }
        if (look.isMovable && !free) MovableArea(mover)
        if (tabBar.enabled && !keyboard && !findOpen && (!isFullscreenMode || isToolbarVisible)) {
            // Stacked beside the toolbar when both share an edge, so neither covers the other.
            val extent = with(density) { pillExtent.toDp() }
            val tabBarBottom = 8.dp + if (tabBar.position == TabBarPosition.BOTTOM && !top && !free && !minimized) {
                if (floating) extent else with(density) { chromeHeight.toDp() }
            } else 0.dp
            val tabBarTop = 8.dp + if (tabBar.position == TabBarPosition.TOP && (top || look.style == ToolbarStyle.SPLIT) && !free && !minimized) {
                if (floating && top) extent else (look.height + 8).dp
            } else 0.dp
            FloatingTabBar(state, actions, tabBar, tabBarMover, blurred, matchingTheme, topOffset = tabBarTop, bottomOffset = tabBarBottom)
        }
        if (minimized && !keyboard) {
            ToolbarDot(
                state, look, progress = { pageState.value.progress / 100f }, backdrop = blurred,
                onOpen = {
                    vm.toolbarMinimized = false
                    vm.toolbarCollapsed = false
                },
                onHold = { addressMenu = true },
                onMoved = { moved -> scope.container.updateSettings { it.withToolbar { bar -> bar.copy(dotX = moved.dotX, dotY = moved.dotY) } } },
            )
        } else if (free && floating && !keyboard) {
            FreeChrome(effectiveLook, state, actions, mover, { collapse.value }, ::expand, blurred, matchingTheme, showHandle = !isFullscreenMode, fullscreenPill = isFullscreenMode)
        }
        PagePanel(
            panel,
            fromTop = look.nearTop(),
            backdrop = blurred,
            onFind = { findOpen = true },
            onSite = { siteOpen = true },
            onTabs = ::openTabs,
            onNewTab = ::newTab,
        )
    }

    if (editing) AddressEditor(initial = url, onClose = { editing = false })
    if (menuOpen) {
        // The menu popup hangs from the 3-dots button's corner, clear of the toolbar.
        val menuBottomOffset = 12.dp + when {
            free -> (look.height + 12).dp
            minimized -> 52.dp
            top -> 0.dp
            floating -> with(density) { pillExtent.toDp() }
            else -> with(density) { chromeHeight.toDp() }
        }
        val menuTopOffset = statusBar + 12.dp + when {
            top && !free && !minimized -> if (floating) with(density) { pillExtent.toDp() } else (look.height + 12).dp
            else -> 0.dp
        }
        BrowserMenuPopup(
            onDismiss = { menuOpen = false },
            onFind = { findOpen = true },
            onSite = { siteOpen = true },
            backdrop = blurred,
            fromTop = top,
            topOffset = menuTopOffset,
            bottomOffset = menuBottomOffset,
        )
    }
    if (addressMenu) AddressMenu(url, onDismiss = { addressMenu = false })
    if (siteOpen) SiteSheet(url, onDismiss = { siteOpen = false })
    vm.contextTarget?.let { (source, target) -> ContextMenuSheet(source, target) }
}

/** The free pill; while reading it shrinks, or fades away leaving a handle at the bottom. */
@Composable
private fun FreeChrome(
    look: ToolbarSettings,
    state: ToolbarState,
    actions: ToolbarActions,
    mover: ToolbarMover,
    collapse: () -> Float,
    onExpand: () -> Unit,
    backdrop: Backdrop?,
    tint: Color?,
    showHandle: Boolean = true,
    fullscreenPill: Boolean = false,
) {
    if (!look.hideWhenScrolling) {
        FreeToolbar(state, actions, look, mover, collapse, onExpand, backdrop, tint)
        return
    }
    val current by rememberUpdatedState(collapse)
    val shown by remember { derivedStateOf { current() < 0.99f } }
    val hidden by remember { derivedStateOf { current() > 0.5f } }
    if (shown) {
        Box(Modifier.graphicsLayer { alpha = 1f - current().coerceIn(0f, 1f) }) {
            FreeToolbar(state, actions, look, mover, { 0f }, onExpand, backdrop, tint)
        }
    }
    if (hidden && fullscreenPill) {
        Box(Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.BottomCenter) {
            CollapsedToolbarPill(state, onExpand, backdrop)
        }
    } else if (hidden && showHandle) {
        Box(Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.BottomCenter) {
            ToolbarHandle(actions, onExpand, backdrop)
        }
    }
}

/** The glass pill at one edge; while reading it shrinks, or slides away leaving a handle. */
@Composable
private fun GlassChrome(
    look: ToolbarSettings,
    state: ToolbarState,
    actions: ToolbarActions,
    top: Boolean,
    collapse: () -> Float,
    onExpand: () -> Unit,
    floating: Boolean,
    backdrop: Backdrop?,
    tint: Color?,
    modifier: Modifier = Modifier,
    showHandle: Boolean = true,
    fullscreenPill: Boolean = false,
) {
    val gap = look.edgeGap.dp
    val spacing = if (top) Modifier.padding(top = gap, bottom = 6.dp) else Modifier.padding(top = 6.dp, bottom = gap)
    Box(
        modifier.fillMaxWidth().then(if (top) Modifier else Modifier.navigationBarsPadding()),
        contentAlignment = if (top) Alignment.TopCenter else Alignment.BottomCenter,
    ) {
        if (!look.hideWhenScrolling) {
            GlassToolbar(
                state, actions, look, collapse = collapse, onExpand = onExpand,
                modifier = spacing, backdrop = backdrop, floating = floating, tint = tint,
            )
        } else {
            val current by rememberUpdatedState(collapse)
            val shown by remember { derivedStateOf { current() < 0.99f } }
            val hidden by remember { derivedStateOf { current() > 0.5f } }
            if (shown) {
                val travel = (look.height * 2 + look.edgeGap + 80).dp
                GlassToolbar(
                    state, actions, look, collapse = { 0f }, onExpand = onExpand,
                    modifier = spacing
                        .offset {
                            val y = current().coerceIn(0f, 1f) * travel.toPx()
                            IntOffset(0, (if (top) -y else y).roundToInt())
                        }
                        .graphicsLayer { alpha = 1f - current().coerceIn(0f, 1f) },
                    backdrop = backdrop, floating = floating, tint = tint,
                )
            }
            if (hidden && fullscreenPill) {
                CollapsedToolbarPill(state, onExpand, backdrop)
            } else if (hidden && showHandle) {
                ToolbarHandle(actions, onExpand, backdrop)
            }
        }
    }
}

/** The solid bar style; [top] bars sit under the status bar. */
@Composable
private fun BarChrome(
    look: ToolbarSettings,
    state: ToolbarState,
    actions: ToolbarActions,
    color: Color,
    collapsed: Boolean,
    onExpand: () -> Unit,
    top: Boolean,
    showHandle: Boolean = true,
    fullscreenPill: Boolean = false,
) {
    Box(
        Modifier.fillMaxWidth()
            .background(color)
            .then(if (top) Modifier else Modifier.navigationBarsPadding())
            .animateContentSize(Evo.motion.size()),
        contentAlignment = Alignment.Center,
    ) {
        if (collapsed && look.hideWhenScrolling) {
            // In fullscreen mode the collapsed pill is all that is left; otherwise
            // the usual little handle, unless handles are off entirely.
            if (fullscreenPill) {
                CollapsedToolbarPill(state, onExpand, backdrop = null)
            } else if (showHandle) {
                ToolbarHandle(actions, onExpand, backdrop = null)
            }
        } else {
            EdgeBar(state, actions, look, color, collapsed, onExpand)
        }
    }
}

/**
 * Watches the page for a plain tap — one finger, barely moving, released quickly — and
 * reports it, without taking anything from the page: touches are only observed on the
 * initial pass and never consumed, so scrolling, swiping and the page's own taps behave
 * exactly as before. Multi-touch and drags never count as taps. In fullscreen mode the
 * tap is only used to tuck a showing toolbar away; bringing it back is the collapsed
 * pill's job.
 */
@Composable
private fun FullscreenTapTarget(onTap: () -> Unit, modifier: Modifier = Modifier) {
    val current by rememberUpdatedState(onTap)
    Box(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var cancelled = false
                var up: PointerInputChange? = null
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.size > 1) cancelled = true
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null) {
                        cancelled = true
                        break
                    }
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) cancelled = true
                    if (!change.pressed) {
                        up = change
                        break
                    }
                }
                val end = up
                if (!cancelled && end != null &&
                    end.uptimeMillis - down.uptimeMillis <= viewConfiguration.longPressTimeoutMillis
                ) {
                    current()
                }
            }
        },
    )
}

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
            cornerRadius = Evo.glass.corner(20.dp),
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
