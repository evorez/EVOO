package `in`.evorez.browser.ui.browser

import `in`.evorez.browser.ui.authenticate
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.model.DownloadStatus
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.Canvas
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.BrowserViewModel
import `in`.evorez.browser.design.Backdrop
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.backdropSource
import `in`.evorez.browser.design.glassSamples
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.rememberBackdrop
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.engine.SecurityLevel
import `in`.evorez.browser.model.DoubleTapAction
import `in`.evorez.browser.model.FullscreenMode
import `in`.evorez.browser.model.PillPosition
import `in`.evorez.browser.model.TabBarPosition
import `in`.evorez.browser.model.AddressBarPlacement
import `in`.evorez.browser.model.AddressBarSettings
import `in`.evorez.browser.model.AddressBarStyle
import `in`.evorez.browser.model.ProfileInfo
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.tabs.SplitOrientation
import `in`.evorez.browser.tabs.SplitPaneId
import `in`.evorez.browser.tabs.SplitPolicy
import `in`.evorez.browser.tabs.SplitState
import `in`.evorez.browser.tabs.Tab
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.settingsState
import `in`.evorez.browser.ui.shareText
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowserScreen() {
    val scope = app
    val vm = scope.vm
    val nav = scope.nav
    val settings = settingsState()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val pageState = vm.page.collectAsStateWithLifecycle()
    // Progress ticks only move the border draws, so they don't recompose the whole screen.
    val page by remember(pageState) { derivedStateOf { pageState.value.copy(progress = 0) } }
    val session by vm.session.collectAsStateWithLifecycle()
    // EVO-06: while the system shows this activity in picture-in-picture,
    // only the video may be on screen — no address bar, tab rail, menus or
    // site chrome. The page itself stays composed exactly where it is (the
    // same WebView keeps its parent, playback and scroll position), every
    // chrome layer below is simply not drawn, and sheets state waits
    // untouched until the window expands again.
    val inPip = scope.activity.inPictureInPicture
    // Split panes read one atomic pair; two separate flows could both point
    // at the same WebView for one frame during a pane swap (EVO-13).
    val splitSessions by vm.splitSessions.collectAsStateWithLifecycle()
    val split by vm.split.collectAsStateWithLifecycle()
    val blockedTick = vm.blockedTick.collectAsStateWithLifecycle()
    val siteMap by scope.container.siteMap.collectAsStateWithLifecycle()
    val tab = tabs.selected

    var editing by remember { mutableStateOf(false) }
    var toolbarOpen by remember { mutableStateOf(false) }
    var siteOpen by remember { mutableStateOf(false) }
    var passwordPicker by remember { mutableStateOf(false) }
    var findOpen by remember(tab?.id) { mutableStateOf(false) }
    var reloadMenu by remember { mutableStateOf(false) }
    var addressMenu by remember { mutableStateOf(false) }

    val newTabPage = tab == null || UrlDisplay.isNewTab(tab.url)
    val error = tab?.let { vm.ownErrors[it.id] } ?: page.error
    val collapsible = !newTabPage && error == null && !findOpen
    val look = settings.addressBar
    // Fullscreen modes rest the bar collapsed until it is tapped back open; a new
    // tab, switching the mode, or scrolling it away rests it again. The split
    // style keeps its top band whole, as before.
    val fsMode = settings.fullscreenMode
    var fsExpanded by remember { mutableStateOf(false) }
    var fsLocked by remember { mutableStateOf(false) }
    LaunchedEffect(tab?.id, fsMode) {
        fsExpanded = false
        fsLocked = false
    }
    // In fullscreen modes a tapped-open bar rests again after 4 seconds;
    // scrolling back up while it is open locks it open instead. Once it has
    // rested, only a touch (tap) brings it back — scrolls never expand it
    // (fsResting above already forces the rested bar shut).
    LaunchedEffect(fsExpanded, fsLocked, editing, toolbarOpen, siteOpen, addressMenu) {
        if (fsExpanded && !fsLocked && fsMode != FullscreenMode.OFF &&
            !editing && !toolbarOpen && !siteOpen && !addressMenu
        ) {
            delay(4_000)
            fsExpanded = false
            fsLocked = false
        }
    }
    LaunchedEffect(fsExpanded, fsMode) {
        if (!fsExpanded || fsMode == FullscreenMode.OFF) return@LaunchedEffect
        var seen = vm.toolbarRevealTick
        snapshotFlow { vm.toolbarRevealTick }.collect { tick ->
            if (tick != seen) {
                seen = tick
                fsLocked = true
            }
        }
    }
    val fsResting = fsMode != FullscreenMode.OFF && !fsExpanded && collapsible &&
        look.style != AddressBarStyle.SPLIT
    val collapsed = (vm.toolbarCollapsed && collapsible) || fsResting
    val tabBar = settings.tabBar
    // A split addressBar keeps its address at the top and its buttons at the bottom.
    val top = look.position == PillPosition.TOP && look.style != AddressBarStyle.SPLIT
    val free = look.isFree
    // The new tab page has nothing to uncover, so the addressBar is always whole there.
    val minimized = vm.toolbarMinimized && collapsible
    // In split view the panes own the screen; the floating chrome stands down.
    val inSplit = split != null

    val url = if (newTabPage) "" else error?.url ?: tab?.url.orEmpty()
    val policy = remember(url, settings, siteMap) { vm.policyFor(url) }
    // Counted per page, and only a changed count recomposes.
    val blocked by remember(tab?.id) { derivedStateOf { blockedTick.value; vm.blockedOnPage() } }
    val bookmarked by produceState<Boolean?>(null, url, look.showBookmarkStar) {
        value = null
        if (look.showBookmarkStar && url.startsWith("http")) scope.container.bookmarks.isBookmarked(url).collect { value = it }
    }
    // EVO4-16: download progress is shown only by the Dynamic Island;
    // the address bar (and its logo) carry no download state anymore.
    val state = AddressBarState(
        label = UrlDisplay.hostLabel(url),
        security = page.security,
        loading = page.loading || vm.navigatingTo != null,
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
            // Each group has its own tab bar; ungrouped tabs share the plain one.
            val activeGroup = tabs.tabs.firstOrNull { it.id == tabs.selectedId }?.groupId
            tabs.visibleTabs.filter { it.groupId == activeGroup }
                .map { TabBarTab(it.id, it.url, it.title, it.id == tabs.selectedId) }
        } else {
            emptyList()
        },
        progress = { pageState.value.progress / 100f },
        progressOnAddress = !tabBar.enabled,
        rainbowProgress = settings.customAccent != null,
        // Show the button for any video: some portrait players report 0x0
        // until fullscreen, which used to hide it exactly where it is needed.
        // While a video IS fullscreen the media controls carry their own PiP
        // button — the address-bar one stands down so there is exactly one.
        pipVideo = if (vm.fullscreen == null) {
            page.media.takeIf { it.isVideo }?.let { it.width to it.height }
        } else null,
        // EVO2-18: offer filling only on a probed login page outside private tabs.
        passwordField = settings.passwordManagerEnabled && !tabs.privateMode &&
            session != null && vm.passwordOffer === session,
    )

    fun openTabs() {
        vm.captureThumbnail()
        nav.open(Screen.Tabs())
    }

    fun newTab() {
        // A refused tab (private tabs unsupported on this WebView) stays on the old
        // page with its explanation, instead of opening the editor over it.
        if (vm.newTab() != null) editing = true
    }

    val context = scope.activity
    val doubleTap: (() -> Unit)? = when (settings.doubleTapAction) {
        DoubleTapAction.NONE -> null
        DoubleTapAction.MINIMIZE -> ({ vm.toolbarMinimized = true }).takeIf { collapsible }
        DoubleTapAction.SCROLL_TOP -> ({ session?.evaluate("window.scrollTo({top:0,behavior:'smooth'})") })
        DoubleTapAction.RELOAD -> vm::reload
        DoubleTapAction.NEW_TAB -> ({ vm.newTab() })
        DoubleTapAction.TAB_OVERVIEW -> ::openTabs
        DoubleTapAction.READER -> ({ if (tab != null && vm.readerAvailable[tab.id] == true) nav.open(Screen.Reader()) })
        DoubleTapAction.SHARE -> ({ if (url.isNotEmpty()) context.shareText(url) })
    }
    // EVO-09: the address bar docks top or bottom (chosen in Appearance) and
    // is no longer draggable; only the tab bar below keeps its hold-and-drag.
    // The tab bar has its own mover: held and dragged, it docks to the nearest edge.
    val tabBarMover = rememberAddressBarMover(listOf(tabBar.position, tabBar.enabled, tabBar.height))
    tabBarMover.enabled = tabBar.enabled
    val currentTabBar by rememberUpdatedState(tabBar)
    tabBarMover.onDrop = { dropped, area ->
        val moved = AddressBarPlacement.dropTabBar(
            currentTabBar, dropped.left, dropped.top, dropped.right, dropped.bottom, area.width, area.height,
        )
        if (moved != currentTabBar) {
            scope.container.updateSettings { it.withTabBar { bar -> bar.copy(position = moved.position) } }
        }
        moved != currentTabBar
    }
    // EVO4-36: long-press the pill (holdGesture on the address text) to
    // pick it up and carry it; dropping it past the midline docks it at
    // the other edge and persists, dropping it home springs it back.
    // BAR/SPLIT keep settings-based placement: their hosts carry no
    // carriedBy translation, so their hold stays the page-actions menu.
    val addressBarMover = rememberAddressBarMover(listOf(look.position, look.style))
    addressBarMover.enabled = look.style != AddressBarStyle.BAR && look.style != AddressBarStyle.SPLIT
    val currentLook by rememberUpdatedState(look)
    addressBarMover.onDrop = { dropped, area ->
        val moved = AddressBarPlacement.drop(
            currentLook,
            (dropped.left + dropped.right) / 2,
            (dropped.top + dropped.bottom) / 2,
            area.width, area.height, 0f,
        )
        if (moved.position != currentLook.position) {
            scope.container.updateSettings { it.copy(savedAddressBar = moved) }
        }
        moved.position != currentLook.position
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
            collapse = { vm.toolbarCollapsed = true; fsExpanded = false; fsLocked = false },
            thumbnail = { vm.thumbnails[it] },
        ),
    )
    val actions = AddressBarActions(
        edit = { editing = true },
        site = { if (!newTabPage) siteOpen = true },
        reload = vm::reload,
        reloadLongPress = { reloadMenu = true },
        stop = vm::stop,
        back = { vm.goBack() },
        forward = vm::goForward,
        history = { nav.open(Screen.History) },
        tabs = ::openTabs,
        newTab = ::newTab,
        toolbar = { toolbarOpen = true },
        doubleTap = doubleTap,
        swipe = swipe,
        mover = addressBarMover,
        hold = { addressMenu = true },
        bookmark = vm::toggleBookmark,
        selectTab = vm::select,
        closeTab = { vm.closeTab(it) },
        pip = {
            val media = vm.fullscreen?.session?.state?.value?.media ?: vm.session.value?.state?.value?.media
            if (media != null) {
                // 0x0 falls back to a 16:9 PiP window inside enterPip's params.
                scope.activity.enterPip(media.width, media.height)
            }
        },
        // EVO2-18: the key button — the picker unlocks, then fills.
        passwords = { passwordPicker = true },
    )

    // Back walks the tab's history, then returns to the opener; at the root it leaves the app.
    // In split view, once the active pane has no history left, Back ends the split.
    val handlesBack = vm.canGoBackInTab || error != null || inSplit ||
        (tab != null && (tab.fromOutside || tab.openerId != null))
    BackHandler(handlesBack) {
        when {
            vm.canGoBackInTab || error != null -> if (!vm.goBack()) scope.activity.moveTaskToBack(true)
            inSplit -> vm.exitSplit()
            else -> if (!vm.goBack()) scope.activity.moveTaskToBack(true)
        }
    }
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
    val walletRequest = vm.wallet?.pending?.firstOrNull()
    val floatingLayout = look.style != AddressBarStyle.BAR && !findOpen && !minimized && !inSplit &&
        walletRequest == null && (top || !keyboard)
    val webPage = !newTabPage && error == null
    val docked = rememberDocked(
        session,
        url,
        active = floatingLayout && webPage && !free,
        javaScript = policy.javaScript,
        addressBarDp = pillExtent / pixelsPerCssPixel,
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
    LaunchedEffect(collapsible, floating, motion, fsResting) {
        snapshotFlow { vm.toolbarTracking to if (collapsible) vm.toolbarCollapse else 0f }.collectLatest { (tracking, value) ->
            // A docked pill resizes the page, so it only moves between its two states.
            val resting = if (fsResting) 1f else value
            val target = if (floating) resting else round(resting)
            if (tracking && floating) collapse.snapTo(target) else collapse.animateTo(target, motion.spatial(0.001f))
        }
    }
    fun expand() {
        vm.toolbarCollapsed = false
        if (fsMode != FullscreenMode.OFF) {
            fsExpanded = true
            fsLocked = false
        }
    }
    LaunchedEffect(split) { if (split != null) findOpen = false }
    LaunchedEffect(vm.searchFocusRequested) {
        if (vm.searchFocusRequested) {
            editing = true
            vm.searchFocusRequested = false
        }
    }
    val wholeScreen = newTabPage && look.style != AddressBarStyle.BAR && look.style != AddressBarStyle.SPLIT
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding().takeIf { wholeScreen } ?: 0.dp
    val measure = Modifier.onSizeChanged {
        if (collapse.value == 0f || it.height > pillExtent) pillExtent = it.height
    }

    Box(Modifier.fillMaxSize().onGloballyPositioned { addressBarMover.area = it.boundsInRoot() }) {
        Column(Modifier.fillMaxSize().background(colors.background).imePadding()) {
            val band = if (newTabPage) colors.background else chrome
            val activeSplit = split
            if (activeSplit != null) {
                if (!inPip) {
                    SplitBand(
                        split = activeSplit,
                        state = state,
                        onEdit = { editing = true },
                        onClose = { vm.exitSplit() },
                        onReloadLongPress = { reloadMenu = true },
                    )
                }
                SplitContent(
                    videoCrop = inPip,
                    // In the small window only the active pane's video shows;
                    // the other pane's session stays alive in the tab list
                    // and reattaches when PiP expands.
                    split = if (inPip) activeSplit.copy(maximizedPane = activeSplit.activePane) else activeSplit,
                    activeSession = splitSessions.first,
                    secondarySession = splitSessions.second,
                    onEdit = { editing = true },
                    onOpenTabs = { pane ->
                        vm.setActivePane(pane)
                        nav.open(Screen.Tabs(forPane = pane.name))
                    },
                )
            } else when {
                inPip -> {}
                // The start page paints its own background behind the status bar.
                wholeScreen -> {}
                minimized -> Spacer(Modifier.fillMaxWidth().background(band).windowInsetsTopHeight(WindowInsets.statusBars))
                look.style == AddressBarStyle.SPLIT -> Box(Modifier.fillMaxWidth().background(band).statusBarsPadding()) {
                    AddressBand(state, actions, band)
                }
                top && look.style == AddressBarStyle.BAR -> Box(Modifier.fillMaxWidth().background(band).statusBarsPadding()) {
                    BarChrome(look, state, actions, band, collapsed, ::expand, top = true)
                }
                // Above the page, so a pill being dragged off its edge stays in sight.
                top && !floating -> Box(Modifier.zIndex(1f).fillMaxWidth().background(band).statusBarsPadding()) {
                    GlassChrome(
                        look, state, actions, top = true, collapse = { collapse.value }, onExpand = ::expand,
                        floating = false, backdrop = null, tint = null, modifier = measure,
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
                            newTabPage -> NewTabPage(topInset = topInset, bottomInset = bottomInset)
                            error != null -> Box(Modifier.fillMaxSize().padding(top = topInset, bottom = bottomInset)) { ErrorPage(error) }
                            else -> {
                                WebContent(session, vm, settings.edgeHistorySwipe, Modifier.fillMaxSize(), videoCrop = inPip)
                                PullIndicator(vm, topInset)
                            }
                        }
                    }
                    SwipePreview(swipe, tabs, thumbnail = { vm.thumbnails[it] })
                }

                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { chromeHeight = it.height }) {
                    when {
                        findOpen -> FindBar(session, onClose = { findOpen = false })
                        keyboard || top || minimized || free || inPip -> {}
                        look.style == AddressBarStyle.BAR -> BarChrome(look, state, actions, band, collapsed, ::expand, top = false)
                        else -> GlassChrome(
                            look, state, actions, top = false, collapse = { collapse.value }, onExpand = ::expand,
                            floating = floating, backdrop = blurred, tint = matchingTheme?.takeIf { floating },
                            modifier = measure.then(if (floating) Modifier else Modifier.background(band)),
                        )
                    }
                }
                if (floating && top && !inPip) {
                    GlassChrome(
                        look, state, actions, top = true, collapse = { collapse.value }, onExpand = ::expand,
                        floating = true, backdrop = blurred, tint = matchingTheme,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = statusBar).then(measure),
                    )
                }
            }
        }
        if (tabBar.enabled && !keyboard && !findOpen && !inSplit && !inPip) {
            // Stacked beside the addressBar when both share an edge, so neither covers the other.
            val extent = with(density) { pillExtent.toDp() }
            val tabBarBottom = 8.dp + if (tabBar.position == TabBarPosition.BOTTOM && !top && !free && !minimized) {
                if (floating) extent else with(density) { chromeHeight.toDp() }
            } else 0.dp
            val tabBarTop = 8.dp + if (tabBar.position == TabBarPosition.TOP && (top || look.style == AddressBarStyle.SPLIT) && !free && !minimized) {
                if (floating && top) extent else (look.height + 8).dp
            } else 0.dp
            FloatingTabBar(state, actions, tabBar, tabBarMover, blurred, matchingTheme, topOffset = tabBarTop, bottomOffset = tabBarBottom)
        }
        if (minimized && !keyboard && !inSplit && !inPip) {
            AddressBarDot(
                state, look, progress = { pageState.value.progress / 100f }, backdrop = blurred,
                onOpen = {
                    vm.toolbarMinimized = false
                    vm.toolbarCollapsed = false
                    if (fsMode != FullscreenMode.OFF) { fsExpanded = true; fsLocked = false }
                },
                onHold = { addressMenu = true },
                onMoved = { moved -> scope.container.updateSettings { it.withAddressBar { bar -> bar.copy(dotX = moved.dotX, dotY = moved.dotY) } } },
            )
        }
        if (walletRequest == null && !inPip) {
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
    }

    // Wallet requests (connect, sign, send) wait here for the user's decision.
    if (!inPip) walletRequest?.let { request ->
        WalletRequestSheet(
            request,
            onApprove = { vm.wallet?.approve(request) },
            onReject = { vm.wallet?.reject(request) },
        )
    }
    if (editing && !inPip) AddressEditor(initial = url, onClose = { editing = false })
    if (toolbarOpen && !inPip) {
        // The menu popup hangs from the 3-dots button's corner, clear of the addressBar.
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
        ToolbarPopup(
            onDismiss = { toolbarOpen = false },
            onFind = { findOpen = true },
            onSite = { siteOpen = true },
            backdrop = blurred,
            fromTop = top,
            topOffset = menuTopOffset,
            bottomOffset = menuBottomOffset,
        )
    }
    if (addressMenu && !inPip) AddressMenu(url, onDismiss = { addressMenu = false })
    if (passwordPicker && !inPip) {
        PasswordPickerDialog(
            host = `in`.evorez.browser.model.hostOf(url),
            onDismiss = { passwordPicker = false },
            onFill = { entry ->
                session?.let { vm.fillPassword(it, entry) }
                passwordPicker = false
            },
        )
    }
    if (siteOpen && !inPip) SiteSheet(url, onDismiss = { siteOpen = false })
    if (reloadMenu && !inPip) {
        // FIX-13: long-pressing Reload offers Hard Reload — fresh copies
        // bypassing the HTTP cache (cookies and storage untouched). It is
        // for freshness, not speed, and says so.
        EvoSheet("Reload", onDismiss = { reloadMenu = false }) { dismiss ->
            ListRow(
                "Hard Reload",
                glyph = Glyphs.Reload,
                subtitle = "Fetch fresh copies, bypassing the HTTP cache",
                onClick = { vm.hardReload(); dismiss() },
            )
            ListRow("Reload", glyph = Glyphs.Reload, onClick = { vm.reload(); dismiss() })
        }
    }
    if (!inPip) vm.contextTarget?.let { (source, target) -> ContextMenuSheet(source, target) }
}

/** The glass pill at one edge; while reading it shrinks, or slides away leaving a handle. */
@Composable
private fun GlassChrome(
    look: AddressBarSettings,
    state: AddressBarState,
    actions: AddressBarActions,
    top: Boolean,
    collapse: () -> Float,
    onExpand: () -> Unit,
    floating: Boolean,
    backdrop: Backdrop?,
    tint: Color?,
    modifier: Modifier = Modifier,
) {
    val gap = look.edgeGap.dp
    val spacing = if (top) Modifier.padding(top = gap, bottom = 6.dp) else Modifier.padding(top = 6.dp, bottom = gap)
    Box(
        modifier.fillMaxWidth().then(if (top) Modifier else Modifier.navigationBarsPadding()),
        contentAlignment = if (top) Alignment.TopCenter else Alignment.BottomCenter,
    ) {
        if (!look.hideWhenScrolling) {
            GlassAddressBar(
                state, actions, look, collapse = collapse, onExpand = onExpand,
                modifier = spacing, backdrop = backdrop, floating = floating, tint = tint,
            )
        } else {
            val current by rememberUpdatedState(collapse)
            val shown by remember { derivedStateOf { current() < 0.99f } }
            val hidden by remember { derivedStateOf { current() > 0.5f } }
            if (shown) {
                val travel = (look.height * 2 + look.edgeGap + 80).dp
                GlassAddressBar(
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
            if (hidden) ToolbarHandle(actions, onExpand, backdrop)
        }
    }
}

/** The solid bar style; [top] bars sit under the status bar. */
@Composable
private fun BarChrome(
    look: AddressBarSettings,
    state: AddressBarState,
    actions: AddressBarActions,
    color: Color,
    collapsed: Boolean,
    onExpand: () -> Unit,
    top: Boolean,
) {
    Box(
        Modifier.fillMaxWidth()
            .background(color)
            .then(if (top) Modifier else Modifier.navigationBarsPadding())
            .animateContentSize(Evo.motion.size()),
        contentAlignment = Alignment.Center,
    ) {
        if (collapsed && look.hideWhenScrolling) {
            ToolbarHandle(actions, onExpand, backdrop = null)
        } else {
            EdgeBar(state, actions, look, color, collapsed, onExpand)
        }
    }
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


// ---- Split browser ----

/** The solid top band in split view: navigation for the active pane, and split controls. */
@Composable
private fun SplitBand(
    split: SplitState,
    state: AddressBarState,
    onEdit: () -> Unit,
    onClose: () -> Unit,
    onReloadLongPress: () -> Unit = {},
) {
    val vm = app.vm
    val colors = Evo.colors
    val maximized = split.maximizedPane != null
    Row(
        Modifier.fillMaxWidth().background(colors.surface).statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EvoIconButton(
            Glyphs.Back, "Back",
            onClick = { if (state.canGoBack) vm.goBack() else vm.exitSplit() },
            enabled = state.canGoBack || split != null, size = 40.dp, iconSize = 20.dp,
        )
        EvoIconButton(
            Glyphs.Forward, "Forward",
            onClick = { vm.goForward() },
            enabled = state.canGoForward, size = 40.dp, iconSize = 20.dp,
        )
        Box(
            Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(colors.fill)
                .semantics(mergeDescendants = true) {
                    contentDescription = "Address bar, ${state.label.ifEmpty { "new tab" }}"
                }
                .clickable(role = Role.Button, onClickLabel = "Edit address") { onEdit() }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                when (state.security) {
                    SecurityLevel.SECURE -> EvoIcon(Glyphs.Lock, null, tint = colors.textMuted, size = 13.dp)
                    SecurityLevel.INSECURE, SecurityLevel.DANGEROUS ->
                        EvoIcon(Glyphs.Warning, null, tint = colors.danger, size = 14.dp)
                    SecurityLevel.NONE -> {}
                }
                Text(
                    state.label.ifEmpty { "New tab" },
                    style = Evo.type.body.copy(fontSize = 13.sp),
                    color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (state.loading) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = colors.accent)
                }
            }
        }
        EvoIconButton(
            if (state.loading) Glyphs.Close else Glyphs.Reload,
            if (state.loading) "Stop loading" else "Reload",
            onClick = { if (state.loading) vm.stop() else vm.reload() },
            onLongClick = onReloadLongPress,
            size = 40.dp, iconSize = 19.dp,
        )
        EvoIconButton(
            Glyphs.SwapPanes, "Swap panes",
            onClick = { vm.swapPanes() },
            enabled = !maximized, size = 40.dp, iconSize = 19.dp,
        )
        EvoIconButton(
            if (split.orientation == SplitOrientation.STACKED) Glyphs.SplitSide else Glyphs.SplitStacked,
            if (split.orientation == SplitOrientation.STACKED) "Side by side" else "Top and bottom",
            onClick = {
                vm.setSplitOrientation(
                    if (split.orientation == SplitOrientation.STACKED) SplitOrientation.SIDE_BY_SIDE
                    else SplitOrientation.STACKED,
                )
            },
            enabled = !maximized, size = 40.dp, iconSize = 19.dp,
        )
        EvoIconButton(Glyphs.Close, "Exit split view", onClick = onClose, size = 40.dp, iconSize = 19.dp)
    }
}

private fun SplitState.isSideBySide(): Boolean = orientation == SplitOrientation.SIDE_BY_SIDE

/** The two panes over the remaining screen, with the draggable divider between them. */
@Composable
private fun SplitContent(
    split: SplitState,
    activeSession: EngineSession?,
    secondarySession: EngineSession?,
    onEdit: () -> Unit,
    onOpenTabs: (SplitPaneId) -> Unit,
    videoCrop: Boolean = false,
) {
    val vm = app.vm
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val maximized = split.maximizedPane
    val sideBySide = split.orientation == SplitOrientation.SIDE_BY_SIDE
    val density = LocalDensity.current

    @Composable
    fun pane(paneId: SplitPaneId, modifier: Modifier) {
        val tab = tabs.tab(split.tabId(paneId)) ?: return
        val isActive = split.activePane == paneId
        Box(modifier) {
            SplitPane(
                paneId = paneId,
                tab = tab,
                session = if (isActive) activeSession else secondarySession,
                videoCrop = videoCrop,
                active = isActive,
                maximized = maximized == paneId,
                onActivate = { vm.setActivePane(paneId) },
                onEdit = onEdit,
                onOpenTabs = { onOpenTabs(paneId) },
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Evo.colors.background).clipToBounds()) {
        val containerPx = with(density) { (if (sideBySide) maxWidth else maxHeight).toPx() }
        when {
            maximized != null -> pane(maximized, Modifier.fillMaxSize())
            sideBySide -> Row(Modifier.fillMaxSize()) {
                pane(SplitPaneId.FIRST, Modifier.weight(split.ratio).fillMaxHeight())
                SplitDivider(horizontal = true, containerPx = containerPx)
                pane(SplitPaneId.SECOND, Modifier.weight(1f - split.ratio).fillMaxHeight())
            }
            else -> Column(Modifier.fillMaxSize()) {
                pane(SplitPaneId.FIRST, Modifier.fillMaxWidth().weight(split.ratio))
                SplitDivider(horizontal = false, containerPx = containerPx)
                pane(SplitPaneId.SECOND, Modifier.fillMaxWidth().weight(1f - split.ratio))
            }
        }
    }
}

/** The glass handle between the panes: a thin bar in a generous touch strip. */
@Composable
private fun SplitDivider(horizontal: Boolean, containerPx: Float) {
    val vm = app.vm
    val colors = Evo.colors
    val strip = if (horizontal) Modifier.width(28.dp).fillMaxHeight() else Modifier.height(28.dp).fillMaxWidth()
    Box(
        strip
            .semantics(mergeDescendants = true) {
                contentDescription = "Resize panes"
                customActions = listOf(
                    CustomAccessibilityAction("Make first pane larger") {
                        vm.setSplitRatio((vm.splitState?.ratio ?: SplitPolicy.DEFAULT_RATIO) + 0.1f); true
                    },
                    CustomAccessibilityAction("Make first pane smaller") {
                        vm.setSplitRatio((vm.splitState?.ratio ?: SplitPolicy.DEFAULT_RATIO) - 0.1f); true
                    },
                )
            }
            .pointerInput(horizontal, containerPx) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    val axis = if (horizontal) dragAmount.x else dragAmount.y
                    val current = vm.splitState?.ratio ?: SplitPolicy.DEFAULT_RATIO
                    vm.setSplitRatio(SplitPolicy.draggedRatio(current, axis, containerPx))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val bar = if (horizontal) Modifier.width(6.dp).fillMaxHeight(0.5f)
            else Modifier.height(6.dp).fillMaxWidth(0.3f)
        Box(bar.clip(RoundedCornerShape(3.dp)).background(colors.fill))
    }
}

/** One pane: the page (or its new-tab / error stand-in) under its profile chip. */
@Composable
private fun SplitPane(
    paneId: SplitPaneId,
    tab: Tab,
    session: EngineSession?,
    videoCrop: Boolean = false,
    active: Boolean,
    maximized: Boolean,
    onActivate: () -> Unit,
    onEdit: () -> Unit,
    onOpenTabs: () -> Unit,
) {
    val vm = app.vm
    val settings = settingsState()
    val colors = Evo.colors
    var paneMenu by remember { mutableStateOf(false) }
    val profile = remember(tab.profileId, settings.profiles) {
        settings.profiles.firstOrNull { it.id == tab.profileId }
            ?: settings.profiles.firstOrNull { it.id.isEmpty() }
            ?: ProfileInfo("", "Personal")
    }
    val paneError = vm.ownErrors[tab.id]
    val accentBorder = if (active) colors.accent else colors.separator

    Box(Modifier.fillMaxSize().background(colors.background)) {
        when {
            paneError != null -> ErrorPage(paneError)
            UrlDisplay.isNewTab(tab.url) -> SplitPaneNewTab(
                profileName = if (tab.isPrivate) "Private" else profile.name,
                private = tab.isPrivate,
                onSearch = { onActivate(); onEdit() },
            )
            else -> WebContent(session, vm, settings.edgeHistorySwipe, Modifier.fillMaxSize(), videoCrop = videoCrop)
        }

        if (!active) {
            // EVO2-14: the first touch anywhere on the inactive pane makes it
            // active WITHOUT consuming the gesture — the page under it keeps
            // full use (scroll, fields, links) while focus moves. The old
            // consuming tap detector froze the pane until a tap landed.
            Box(
                Modifier.fillMaxSize().zIndex(1f)
                    .pointerInput(paneId) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            onActivate()
                        }
                    },
            )
            Box(
                Modifier.fillMaxSize().zIndex(1f)
                    .clearAndSetSemantics { }
                    .background(colors.surface.copy(alpha = 0.06f)),
            )
        }

        // The pane's identity: profile avatar and name, its title, and tab actions.
        GlassSurface(
            Modifier.align(Alignment.TopStart).zIndex(2f).padding(10.dp)
                .clickable(role = Role.Button, onClickLabel = "Split view menu") {
                    onActivate()
                    paneMenu = true
                },
            cornerRadius = Evo.glass.corner(18.dp),
            minFill = 0.9f,
        ) {
            Row(
                Modifier.padding(start = 8.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileAvatar(tab, profile, size = 26.dp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.widthIn(max = 150.dp)) {
                    Text(
                        if (tab.isPrivate) "Private" else profile.name,
                        style = Evo.type.body.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        color = if (tab.isPrivate) colors.privateAccent else colors.text,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        UrlDisplay.titleOr(tab.title, tab.url).ifEmpty { "New tab" },
                        style = Evo.type.caption.copy(fontSize = 11.sp),
                        color = colors.textMuted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (active) {
                    Spacer(Modifier.width(4.dp))
                    Box(Modifier.size(7.dp).clip(CircleShape).background(colors.accent))
                    Spacer(Modifier.width(2.dp))
                }
                EvoIconButton(Glyphs.Tabs, "Tabs in this pane", onOpenTabs, size = 36.dp, iconSize = 19.dp)
                EvoIconButton(
                    if (maximized) Glyphs.RestorePane else Glyphs.Expand,
                    if (maximized) "Restore split" else "Maximize pane",
                    onClick = { vm.setPaneMaximized(if (maximized) null else paneId) },
                    enabled = active || maximized == null,
                    size = 36.dp, iconSize = 18.dp,
                )
            }
        }

        // The active pane carries the accent edge; the other settles back.
        Canvas(Modifier.fillMaxSize().zIndex(3f)) {
            val stroke = 2.dp.toPx()
            drawRect(accentBorder, style = Stroke(stroke), topLeft = Offset(stroke / 2, stroke / 2))
        }
    }

    if (paneMenu) {
        SplitPaneMenu(
            paneId = paneId,
            maximized = maximized,
            onDismiss = { paneMenu = false },
            onOpenTabs = {
                paneMenu = false
                onOpenTabs()
            },
        )
    }
}

/** The stand-in a pane shows while its tab has no page yet. */
@Composable
private fun SplitPaneNewTab(
    profileName: String,
    private: Boolean,
    onSearch: () -> Unit,
) {
    val colors = Evo.colors
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        EvoIcon(
            if (private) Glyphs.Private else Glyphs.TabSquare, null,
            tint = if (private) colors.privateAccent else colors.textMuted, size = 44.dp,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "New tab",
            style = Evo.type.title,
            color = colors.text,
            maxLines = 1,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "in $profileName",
            style = Evo.type.body,
            color = colors.textMuted,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(18.dp))
        GlassSurface(cornerRadius = Evo.glass.corner(24.dp), minFill = 0.9f) {
            Row(
                Modifier.clickable(role = Role.Button, onClickLabel = "Search or enter address") { onSearch() }
                    .semantics(mergeDescendants = true) { contentDescription = "Search or enter address" }
                    .padding(horizontal = 18.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EvoIcon(Glyphs.Search, null, tint = colors.textMuted, size = 18.dp)
                Spacer(Modifier.width(10.dp))
                Text("Search or enter address", style = Evo.type.body, color = colors.textMuted, maxLines = 1)
            }
        }
    }
}

private val SPLIT_AVATAR_COLORS: List<Color> = listOf(
    Color(0xFF7C6CF0), Color(0xFF30D158), Color(0xFFFF9F0A), Color(0xFF64D2FF),
    Color(0xFFFF375F), Color(0xFFBF5AF2), Color(0xFF40C8E0), Color(0xFFFFD60A),
)

/** A profile's avatar: its initial on a stable tint; private tabs get the mask. */
@Composable
private fun ProfileAvatar(tab: Tab, profile: ProfileInfo, size: Dp = 36.dp) {
    val colors = Evo.colors
    if (tab.isPrivate) {
        Box(
            Modifier.size(size).clip(CircleShape).background(colors.privateAccent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            EvoIcon(Glyphs.Private, null, tint = colors.privateAccent, size = size * 0.55f)
        }
        return
    }
    val seed = (profile.id.ifEmpty { "personal" } + profile.name).hashCode()
    Box(
        Modifier.size(size).clip(CircleShape).background(SPLIT_AVATAR_COLORS[(seed and 0x7fffffff) % SPLIT_AVATAR_COLORS.size]),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            profile.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
            style = Evo.type.body.copy(fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.44f).sp),
            color = Color.White,
        )
    }
}

/** The split view menu for one pane — and nothing else. */
@Composable
private fun SplitPaneMenu(
    paneId: SplitPaneId,
    maximized: Boolean,
    onDismiss: () -> Unit,
    onOpenTabs: () -> Unit,
) {
    val vm = app.vm
    val split by vm.split.collectAsStateWithLifecycle()
    var inSettings by remember { mutableStateOf(false) }
    // FIX-05 (owner decision): this menu contains exactly Tabs and Split
    // View Settings. There are no profile controls in split view at all:
    // a pane's profile is its tab's, and changes only by picking a
    // different tab for the pane, behind the scenes.
    EvoSheet(if (inSettings) "Split View Settings" else "Split View", onDismiss) { dismiss ->
        if (!inSettings) {
            ListRow("Tabs", glyph = Glyphs.Tabs, subtitle = "Choose this pane's tab", onClick = {
                dismiss()
                onOpenTabs()
            })
            ListRow(
                "Split View Settings",
                glyph = Glyphs.Settings,
                subtitle = "Layout, swap, maximize, exit",
                onClick = { inSettings = true },
            )
        } else {
            val sideBySide = split?.orientation == SplitOrientation.SIDE_BY_SIDE
            ListRow(
                if (sideBySide) "Top and bottom" else "Side by side",
                glyph = if (sideBySide) Glyphs.SplitStacked else Glyphs.SplitSide,
                subtitle = "Layout: " + if (sideBySide) "Side by side" else "Top and bottom",
                onClick = {
                    vm.setSplitOrientation(
                        if (sideBySide) SplitOrientation.STACKED else SplitOrientation.SIDE_BY_SIDE,
                    )
                },
            )
            ListRow("Swap panes", glyph = Glyphs.SwapPanes, onClick = {
                vm.swapPanes()
                dismiss()
            })
            ListRow(
                if (maximized) "Restore split" else "Maximize pane",
                glyph = if (maximized) Glyphs.RestorePane else Glyphs.Expand,
                onClick = {
                    vm.setPaneMaximized(if (maximized) null else paneId)
                    dismiss()
                },
            )
            ListRow("Exit split view", glyph = Glyphs.Close, onClick = {
                dismiss()
                vm.exitSplit()
            })
        }
    }
}

/**
 * EVO2-18: the saved-login picker behind the address-bar key. Locked vaults
 * unlock behind the system prompt; nothing is filled from a locked vault.
 */
@Composable
private fun PasswordPickerDialog(
    host: String?,
    onDismiss: () -> Unit,
    onFill: (`in`.evorez.browser.passwords.PasswordEntry) -> Unit,
) {
    val vm = app.vm
    val unlocked = vm.passwords.unlocked
    var showUnlock by remember { mutableStateOf(false) }
    val entries = androidx.compose.runtime.remember(unlocked, host) {
        if (unlocked && host != null) vm.passwords.findForHost(host) else emptyList()
    }
    // EVO4-18: PIN or system authentication, same prompt as everywhere else.
    if (showUnlock) {
        `in`.evorez.browser.ui.PasswordUnlockPrompt(
            onDismiss = { showUnlock = false },
            onUnlocked = { showUnlock = false },
        )
    }
    EvoDialog(
        title = "Fill password",
        onDismiss = onDismiss,
        confirmText = if (unlocked) null else "Unlock",
        onConfirm = { showUnlock = true },
        dismissText = "Close",
    ) {
        when {
            !unlocked -> Text(
                "Saved passwords are locked. Unlock to see logins for ${host ?: "this site"}.",
                style = Evo.type.body,
                color = Evo.colors.textMuted,
            )
            entries.isEmpty() -> Text(
                "No password saved for ${host ?: "this site"}.",
                style = Evo.type.body,
                color = Evo.colors.textMuted,
            )
            else -> entries.forEach { entry ->
                Text(
                    entry.username.ifEmpty { "(no username)" },
                    style = Evo.type.body,
                    color = Evo.colors.text,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onFill(entry) }
                        .padding(vertical = 10.dp),
                )
            }
        }
    }
}
