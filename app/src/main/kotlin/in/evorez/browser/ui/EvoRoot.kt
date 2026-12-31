package `in`.evorez.browser.ui

import android.content.pm.PackageManager
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.AppContainer
import `in`.evorez.browser.MainActivity
import `in`.evorez.browser.browser.BrowserViewModel
import `in`.evorez.browser.design.ButtonEmphasis
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoButton
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoTheme
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.FullscreenMode
import `in`.evorez.browser.model.ThemeId
import `in`.evorez.browser.model.AddressBarStyle
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.ui.browser.BrowserScreen
import `in`.evorez.browser.ui.browser.nearTop
import `in`.evorez.browser.ui.library.BookmarksScreen
import `in`.evorez.browser.ui.library.DownloadsScreen
import `in`.evorez.browser.ui.library.HistoryScreen
import `in`.evorez.browser.ui.library.ReadingListScreen
import `in`.evorez.browser.ui.privacy.PrivacyScreen
import `in`.evorez.browser.ui.reader.ReaderScreen
import `in`.evorez.browser.ui.settings.SettingsScreen
import `in`.evorez.browser.ui.tabs.TabOverview
import `in`.evorez.browser.ui.welcome.Welcome
import kotlinx.coroutines.delay

sealed interface Screen {
    data object Browser : Screen
    /** [forPane] picks a tab for one split pane instead of switching the browser to it. */
    data class Tabs(val forPane: String? = null) : Screen
    data object Bookmarks : Screen
    data object History : Screen
    data object Downloads : Screen
    data object ReadingList : Screen
    /** [savedId] opens a saved article; otherwise the current page is read. */
    data class Reader(val savedId: String? = null) : Screen
    data class Settings(val page: String? = null) : Screen
    data object Privacy : Screen
}

class Navigator {
    val stack = mutableStateListOf<Screen>(Screen.Browser)
    val current: Screen get() = stack.lastOrNull() ?: Screen.Browser

    /** Monotonic clock for the duplicate-pop guard; tests substitute a fake. */
    internal var nowMs: () -> Long = { SystemClock.uptimeMillis() }
    private var lastPopAt = Long.MIN_VALUE

    fun open(screen: Screen) {
        // A fresh push starts a new navigation cycle: the next back is a new
        // user action even if it lands inside the previous pop's guard window
        // (fast tap→back→tap→back sequences must not lose the second pop).
        lastPopAt = Long.MIN_VALUE
        if (current != screen) stack.add(screen)
    }

    /**
     * Pops one screen and reports whether it did. A second pop within
     * [POP_GUARD_MS] is treated as a duplicate dispatch of the same back
     * action (predictive-back delivery plus a toolbar-arrow tap, or a
     * gesture completing while its transition is still running) and ignored:
     * one user action must produce exactly one navigation transition, and the
     * stack must never be popped out from under a screen that is still
     * leaving the composition.
     */
    fun back(): Boolean {
        if (stack.size <= 1) return false
        val now = nowMs()
        if (lastPopAt != Long.MIN_VALUE && now - lastPopAt < POP_GUARD_MS) return false
        lastPopAt = now
        stack.removeAt(stack.lastIndex)
        return true
    }

    /** Returns to the browser, for example after opening a link from a library screen. */
    fun home() {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        lastPopAt = nowMs()
    }

    private companion object {
        const val POP_GUARD_MS = 250L
    }
}

class AppScope(val vm: BrowserViewModel, val container: AppContainer, val activity: MainActivity, val nav: Navigator)

val LocalApp = staticCompositionLocalOf<AppScope> { error("AppScope missing") }

val app: AppScope
    @Composable @ReadOnlyComposable get() = LocalApp.current

@Composable
fun settingsState(): BrowserSettings {
    val settings by app.container.settingsOrNull.collectAsStateWithLifecycle()
    return settings ?: BrowserSettings()
}

@Composable
fun EvoRoot(vm: BrowserViewModel, activity: MainActivity) {
    val container = activity.container
    val stored by container.settingsOrNull.collectAsStateWithLifecycle()
    val settings = stored ?: return
    val nav = remember { Navigator() }
    val scope = remember(vm, activity) { AppScope(vm, container, activity, nav) }
    val tabs by vm.tabs.collectAsStateWithLifecycle()

    EvoTheme(settings) {
        CompositionLocalProvider(LocalApp provides scope) {
            val secure = settings.appLock || (tabs.privateMode && settings.privateScreenshotProtection)
            WindowPolicy(secure, settings.fullscreenMode == FullscreenMode.IMMERSIVE && nav.current == Screen.Browser)
            RefreshRatePolicy(settings)

            // Arriving through a link, or with pages already open, skips the welcome for good.
            val skipWelcome = activity.openedFromOutside || tabs.tabs.any { !UrlDisplay.isNewTab(it.url) }
            LaunchedEffect(settings.onboardingDone, skipWelcome) {
                if (!settings.onboardingDone && skipWelcome) container.updateSettings { it.copy(onboardingDone = true) }
            }

            LaunchedEffect(activity.requestedScreen) {
                if (activity.requestedScreen == MainActivity.ACTION_SHOW_DOWNLOADS) {
                    nav.open(Screen.Downloads)
                    activity.requestedScreen = null
                }
            }
            // With the System theme, websites follow an OS light/dark change as well.
            val systemDark = isSystemInDarkTheme()
            LaunchedEffect(settings.theme, systemDark) {
                if (settings.theme == ThemeId.SYSTEM && settings.websiteDarkMode != systemDark) {
                    container.updateSettings { it.copy(websiteDarkMode = systemDark) }
                }
            }

            Box(Modifier.fillMaxSize().background(Evo.colors.background)) {
                val fullscreen = vm.fullscreen
                // In picture-in-picture the small window shows the video and nothing else — but
                // the page and the fullscreen view stay composed and attached underneath it
                // (the fullscreen frame is opaque). Detaching the page WebView, or moving the
                // video view to a new parent, makes Chromium pause the video.
                val pip = activity.inPictureInPicture
                // Nothing from a private tab may show before it is unlocked.
                val privateLocked = !pip && tabs.privateMode && settings.privateTabLock && !activity.privateUnlocked
                when {
                    settings.appLock && !activity.appUnlocked && !pip -> LockScreen("EVO is locked", "Unlock EVO") { activity.appUnlocked = true }
                    // Until the session is back, pages that would skip the welcome aren't known.
                    !pip && !settings.onboardingDone && !skipWelcome && !vm.restored && tabs.tabs.isEmpty() -> {}
                    !pip && !settings.onboardingDone && !skipWelcome -> {
                        Welcome()
                        MessageHost(Modifier.align(Alignment.BottomCenter))
                    }
                    else -> {
                        BackHandler(enabled = nav.stack.size > 1) { nav.back() }
                        val motion = Evo.motion
                        AnimatedContent(
                            targetState = nav.current,
                            transitionSpec = {
                                (fadeIn(motion.effects()) + slideInVertically(motion.offset()) { it / 24 }) togetherWith fadeOut(motion.effects())
                            },
                            label = "screen",
                        ) { screen ->
                            val showsTabs = screen == Screen.Browser || screen is Screen.Tabs ||
                                screen is Screen.Reader && screen.savedId == null
                            if (privateLocked && showsTabs) {
                                val leave = {
                                    vm.setPrivateMode(false)
                                    if (screen is Screen.Reader) nav.back()
                                }
                                LockScreen("Private tabs are locked", "Unlock private tabs", onCancel = leave) {
                                    activity.privateUnlocked = true
                                }
                            } else {
                                when (screen) {
                                    Screen.Browser -> BrowserScreen()
                                    is Screen.Tabs -> TabOverview(screen.forPane)
                                    Screen.Bookmarks -> BookmarksScreen()
                                    Screen.History -> HistoryScreen()
                                    Screen.Downloads -> DownloadsScreen()
                                    Screen.ReadingList -> ReadingListScreen()
                                    is Screen.Reader -> ReaderScreen(screen.savedId)
                                    is Screen.Settings -> SettingsScreen(screen.page)
                                    Screen.Privacy -> PrivacyScreen()
                                }
                            }
                        }
                        if (!privateLocked && !pip) PromptHost()
                        if (fullscreen != null && !privateLocked) {
                            BackHandler { vm.dismissFullscreen() }
                            FullscreenView()
                        }
                        if (!pip) MessageHost(Modifier.align(Alignment.BottomCenter))
                        // FIX-02: hidden (faded, not uncomposed) while Downloads is showing.
                        DownloadIsland(
                            active = !privateLocked && !pip,
                            hiddenByScreen = nav.current == Screen.Downloads,
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    }
                }
            }
        }
    }
}

/** Status/navigation bar contrast, screenshot protection and immersive fullscreen video. */
@Composable
private fun WindowPolicy(secure: Boolean, immersive: Boolean = false) {
    val view = LocalView.current
    val activity = app.activity
    val window = activity.window
    val dark = Evo.colors.isDark
    val fullscreen = app.vm.fullscreen
    DisposableEffect(secure) {
        if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    // A disposable effect, so that it applies before the reader's own, composed later.
    DisposableEffect(dark) {
        activity.applySystemBars(dark)
        onDispose {}
    }
    // A website's own fullscreen video, and the immersive browsing mode, hide the system bars.
    LaunchedEffect(fullscreen, immersive) {
        val controller = WindowCompat.getInsetsController(window, view)
        if (fullscreen != null || immersive) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars(),
            )
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/** The page's fullscreen video surface, rotated to landscape for wide video when enabled. */
@Composable
private fun FullscreenView() {
    val fullscreen = app.vm.fullscreen ?: return
    val activity = app.activity
    val landscape = settingsState().landscapeFullscreenVideo
    DisposableEffect(fullscreen) {
        val previous = activity.requestedOrientation
        val media = fullscreen.session.state.value.media
        if (landscape && media.width > media.height) {
            activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        fullscreen.view.keepScreenOn = true
        onDispose {
            activity.requestedOrientation = previous
            fullscreen.view.keepScreenOn = false
        }
    }
    // The picture-in-picture button shows for a few seconds after entering and after each tap.
    var touches by remember { mutableIntStateOf(0) }
    var controls by remember { mutableStateOf(false) }
    LaunchedEffect(fullscreen, touches) {
        controls = true
        delay(3_500)
        controls = false
    }
    val canPip = remember { activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }
    val page by fullscreen.session.state.collectAsStateWithLifecycle()
    // An old WebView can't say what's playing; fullscreen there is nearly always video.
    val video = page.media.isVideo || !app.container.engine.capabilities.mediaBridge
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            // Watches touches without taking them from the video's own controls.
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                touches++
            }
        },
    ) {
        AndroidView(
            factory = { context -> android.widget.FrameLayout(context).apply { setBackgroundColor(android.graphics.Color.BLACK) } },
            update = { frame ->
                if (fullscreen.view.parent !== frame) {
                    (fullscreen.view.parent as? android.view.ViewGroup)?.removeView(fullscreen.view)
                    frame.removeAllViews()
                    frame.addView(fullscreen.view, android.view.ViewGroup.LayoutParams(-1, -1))
                }
            },
            onRelease = { it.removeAllViews() },
            modifier = Modifier.fillMaxSize(),
        )
        if (canPip && video && controls && !activity.inPictureInPicture) {
            EvoIconButton(
                Glyphs.PictureInPicture,
                "Picture in picture",
                { activity.enterPip(page.media.width, page.media.height) },
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp)
                    .clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)),
                tint = Color.White,
            )
        }
    }
}

@Composable
private fun LockScreen(title: String, action: String, onCancel: (() -> Unit)? = null, onUnlocked: () -> Unit) {
    val activity = app.activity
    val unlock = { authenticate(activity, title, onSuccess = onUnlocked) }
    LaunchedEffect(Unit) { unlock() }
    Column(
        Modifier.fillMaxSize().background(Evo.colors.background).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        EvoIcon(Glyphs.Lock, null, tint = Evo.colors.accent, size = 40.dp)
        Spacer(Modifier.height(18.dp))
        Text(title, style = Evo.type.display, color = Evo.colors.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        EvoButton(action, unlock, emphasis = ButtonEmphasis.PRIMARY, glyph = Glyphs.Fingerprint)
        if (onCancel != null) {
            Spacer(Modifier.height(8.dp))
            EvoButton("Back to normal tabs", onCancel, emphasis = ButtonEmphasis.PLAIN)
        }
    }
}

@Composable
private fun MessageHost(modifier: Modifier = Modifier) {
    val vm = app.vm
    val message = vm.message
    LaunchedEffect(message) {
        if (message != null) {
            delay(if (message.action != null) 5_000 else 2_800)
            if (vm.message === message) vm.message = null
        }
    }
    val motion = Evo.motion
    // Clear of a addressBar along the bottom, whatever its size.
    val addressBar = settingsState().addressBar
    val rows = if (addressBar.style == AddressBarStyle.EXPANDED && !addressBar.nearTop()) 2 else 1
    AnimatedVisibility(
        message != null,
        modifier = modifier.navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = (addressBar.height * rows + addressBar.edgeGap + 18).dp),
        enter = fadeIn(motion.effects()) + slideInVertically(motion.offset()) { it / 2 },
        exit = fadeOut(motion.effects()) + slideOutVertically(motion.offset()) { it / 2 },
    ) {
        val shown = remember { mutableStateListOf<Any>() }
        if (message != null) {
            shown.clear()
            shown.add(message)
        }
        val value = shown.firstOrNull() as? `in`.evorez.browser.browser.UiMessage ?: return@AnimatedVisibility
        GlassSurface(Modifier.widthIn(max = 520.dp).semantics { liveRegion = LiveRegionMode.Polite }, cornerRadius = 999.dp, minFill = 0.94f) {
            Row(Modifier.padding(start = 18.dp, end = if (value.actionLabel != null) 8.dp else 18.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(value.text, style = Evo.type.label, color = Evo.colors.text, modifier = Modifier.weight(1f, fill = false).padding(vertical = 10.dp))
                val label = value.actionLabel
                if (label != null) {
                    EvoButton(label, {
                        value.action?.invoke()
                        vm.message = null
                    }, emphasis = ButtonEmphasis.PLAIN)
                }
            }
        }
    }
}
