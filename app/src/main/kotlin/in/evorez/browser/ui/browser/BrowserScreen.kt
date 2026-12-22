package `in`.evorez.browser.ui.browser

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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
import `in`.evorez.browser.model.ToolbarLayout
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.settingsState
import `in`.evorez.browser.ui.shareText
import kotlin.math.abs
import kotlin.math.roundToInt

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

    val newTabPage = tab == null || UrlDisplay.isNewTab(tab.url)
    val error = tab?.let { vm.ownErrors[it.id] } ?: page.error
    val collapsed = vm.toolbarCollapsed && !newTabPage && error == null && !findOpen
    val layout = settings.toolbarLayout

    val url = if (newTabPage) "" else error?.url ?: tab?.url.orEmpty()
    val policy = remember(url, settings, siteMap) { vm.policyFor(url) }
    // Counted per page, and only a changed count recomposes.
    val blocked by remember(tab?.id) { derivedStateOf { blockedTick.value; vm.blockedOnPage() } }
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
    )

    fun openTabs() {
        vm.captureThumbnail()
        nav.open(Screen.Tabs)
    }

    val context = scope.activity
    val doubleTap: (() -> Unit)? = when (settings.doubleTapAction) {
        DoubleTapAction.NONE -> null
        DoubleTapAction.SCROLL_TOP -> ({ session?.evaluate("window.scrollTo({top:0,behavior:'smooth'})") })
        DoubleTapAction.RELOAD -> vm::reload
        DoubleTapAction.NEW_TAB -> ({ vm.newTab() })
        DoubleTapAction.TAB_OVERVIEW -> ::openTabs
        DoubleTapAction.READER -> ({ if (tab != null && vm.readerAvailable[tab.id] == true) nav.open(Screen.Reader()) })
        DoubleTapAction.SHARE -> ({ if (url.isNotEmpty()) context.shareText(url) })
    }
    val swipe = rememberTabSwipe(
        SwipeConfig(
            tabsState = { vm.tabs.value },
            swipeTabs = settings.swipeTabs,
            swipeUp = settings.swipeUpOverview,
            swipeDown = settings.swipeDownCollapse && !newTabPage,
            haptics = settings.haptics,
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
        newTab = {
            vm.newTab()
            editing = true
        },
        menu = { menuOpen = true },
        doubleTap = doubleTap,
        swipe = swipe,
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
    val topBar = layout == ToolbarLayout.TOP_BAR || layout == ToolbarLayout.SPLIT

    // The pill layouts float over the page as glass, unless the page needs its bottom edge.
    val density = LocalDensity.current
    var chromeHeight by remember { mutableIntStateOf(0) }
    var pillHeight by remember { mutableIntStateOf(0) }
    var pageWidth by remember { mutableIntStateOf(0) }
    val floatingLayout = (layout == ToolbarLayout.COMPACT_PILL || layout == ToolbarLayout.IMMERSIVE) && !findOpen && !keyboard
    val webPage = !newTabPage && error == null
    val docked = rememberDocked(
        session,
        url,
        active = floatingLayout && webPage,
        javaScript = policy.javaScript,
        toolbarDp = with(density) { pillHeight.toDp().value },
        widthDp = with(density) { pageWidth.toDp().value },
        loading = { pageState.value.loading },
    )
    val floating = floatingLayout && !(webPage && docked)
    val backdrop = rememberBackdrop()
    // The page is only recorded when something will blur it.
    val blurred = backdrop.takeIf { floating && glassSamples() }

    Column(Modifier.fillMaxSize().background(colors.background).imePadding()) {
        if (topBar && !(collapsed && layout == ToolbarLayout.TOP_BAR)) {
            Box(Modifier.fillMaxWidth().background(chrome).statusBarsPadding()) {
                FlatToolbar(state, actions, if (layout == ToolbarLayout.SPLIT) ToolbarLayout.EXPANDED else layout, chrome, showNavigationRow = false)
            }
        } else {
            Spacer(Modifier.fillMaxWidth().background(if (newTabPage) colors.background else chrome).windowInsetsTopHeight(WindowInsets.statusBars))
        }

        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            val below = if (floating) 0.dp else with(density) { chromeHeight.toDp() }
            val inset = if (floating) with(density) { chromeHeight.toDp() } else 0.dp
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
                        newTabPage -> NewTabPage(onSearch = { editing = true }, bottomInset = inset)
                        error != null -> Box(Modifier.fillMaxSize().padding(bottom = inset)) { ErrorPage(error) }
                        else -> {
                            WebContent(session, vm, settings.edgeHistorySwipe)
                            PullIndicator(vm)
                        }
                    }
                }
                SwipePreview(swipe, tabs, thumbnail = { vm.thumbnails[it] })
                if (showProgress && !newTabPage) {
                    LinearProgressIndicator(
                        progress = { pageState.value.progress / 100f },
                        modifier = Modifier.fillMaxWidth().height(2.dp).align(Alignment.TopCenter),
                        color = colors.accent,
                        trackColor = Color.Transparent,
                        drawStopIndicator = {},
                    )
                }
            }

            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged {
                    chromeHeight = it.height
                    if (!collapsed && !findOpen && it.height > 0) pillHeight = it.height
                },
            ) {
                if (findOpen) {
                    FindBar(session, onClose = { findOpen = false })
                } else if (!keyboard) {
                    BottomChrome(
                        layout, state, actions, collapsed, chrome, newTabPage,
                        floating = floating,
                        backdrop = blurred,
                        tint = matchingTheme?.takeIf { floating },
                        onExpand = { vm.toolbarCollapsed = false },
                    )
                }
            }
        }
    }

    if (editing) AddressEditor(initial = url, onClose = { editing = false })
    if (menuOpen) {
        MenuSheet(onDismiss = { menuOpen = false }, onFind = { findOpen = true }, onSite = { siteOpen = true })
    }
    if (siteOpen) SiteSheet(url, onDismiss = { siteOpen = false })
    vm.contextTarget?.let { (source, target) -> ContextMenuSheet(source, target) }
}

/** The bottom toolbar: a glass pill over the page when [floating], else a solid band. */
@Composable
private fun BottomChrome(
    layout: ToolbarLayout,
    state: ToolbarState,
    actions: ToolbarActions,
    collapsed: Boolean,
    chrome: Color,
    newTabPage: Boolean,
    floating: Boolean,
    backdrop: Backdrop?,
    tint: Color?,
    onExpand: () -> Unit,
) {
    val background = if (newTabPage) Evo.colors.background else chrome
    Box(
        Modifier.fillMaxWidth()
            .then(if (floating) Modifier else Modifier.background(background))
            .navigationBarsPadding()
            .animateContentSize(Evo.motion.size()),
        contentAlignment = Alignment.BottomCenter,
    ) {
        when {
            layout == ToolbarLayout.TOP_BAR -> Spacer(Modifier.height(0.dp))
            collapsed && layout == ToolbarLayout.IMMERSIVE -> Box(
                Modifier.fillMaxWidth().height(14.dp).toolbarGestures(actions),
                contentAlignment = Alignment.Center,
            ) {
                GlassSurface(Modifier.size(width = 44.dp, height = 5.dp), cornerRadius = 3.dp, shadow = 0f, backdrop = backdrop, minFill = 0.6f) {}
            }
            collapsed && layout != ToolbarLayout.SPLIT ->
                CollapsedPill(state, onExpand, Modifier.padding(vertical = 3.dp), floating = floating, backdrop = backdrop, tint = tint)
            layout == ToolbarLayout.COMPACT_PILL || layout == ToolbarLayout.IMMERSIVE ->
                PillToolbar(state, actions, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), floating = floating, backdrop = backdrop, tint = tint)
            layout == ToolbarLayout.BOTTOM_BAR -> FlatToolbar(state, actions, layout, background, showNavigationRow = false)
            layout == ToolbarLayout.EXPANDED -> FlatToolbar(state, actions, layout, background, showNavigationRow = true)
            layout == ToolbarLayout.SPLIT -> NavigationRow(state, actions, Modifier.padding(vertical = 4.dp))
        }
    }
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
private fun PullIndicator(vm: BrowserViewModel) {
    val pull = vm.pullDistance
    if (pull <= 0f) return
    val density = LocalDensity.current
    val threshold = with(density) { BrowserViewModel.PULL_THRESHOLD_DP.dp.toPx() }
    val fraction = (pull / threshold).coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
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
