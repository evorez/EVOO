package `in`.evorez.browser.ui.browser

import android.graphics.Bitmap
import androidx.compose.animation.core.animate
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoMotion
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.tabs.Tab
import `in`.evorez.browser.tabs.TabsState
import `in`.evorez.browser.ui.SiteBadge
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What a finger on the addressBar does, continuously while it moves and when it lifts. */
interface AddressBarSwipe {
    /** [x] and [y] are the total displacement since the drag began, in pixels. */
    fun onDrag(x: Float, y: Float)
    fun onRelease(x: Float, y: Float, velocityX: Float, velocityY: Float)
    fun onCancel()
}

/** A panel that dragging away from the addressBar's edge pulls open. */
internal interface PanelDrag {
    /** [fraction] of the way open, from 0 to 1. */
    fun drag(fraction: Float)

    /** [velocity] is in fractions per second. */
    fun release(open: Boolean, velocity: Float)
}

/** What the current drag would do, decided by the screen. */
internal class SwipeConfig(
    val tabsState: () -> TabsState,
    val swipeTabs: Boolean,
    /** Swiping away from the addressBar's edge leads to all tabs. */
    val swipeUp: Boolean,
    /** Swiping towards the edge tucks the addressBar away. */
    val swipeDown: Boolean,
    val haptics: Boolean,
    /** -1 with the addressBar at the bottom, so away from its edge is up; 1 with it at the top. */
    val awayFromEdge: Int,
    /** Above 1 needs shorter swipes. */
    val sensitivity: Float,
    val panel: PanelDrag?,
    val selectNeighbour: (Int) -> Unit,
    val openOverview: () -> Unit,
    val collapse: () -> Unit,
    val thumbnail: (String) -> Bitmap?,
)

/**
 * Finger-tracked tab switching: the page follows the addressBar swipe with the neighbouring
 * tab's preview beside it, and a release settles with a velocity-aware spring. Dragging
 * away from the addressBar's edge opens the page panel, or lifts the page towards the tab
 * overview.
 */
@Stable
internal class TabSwipe(
    private val scope: CoroutineScope,
    private val density: Density,
    private val haptic: HapticFeedback,
) : AddressBarSwipe {
    lateinit var config: SwipeConfig
    var motion by mutableStateOf<EvoMotion?>(null)

    /** Page width in pixels. */
    var width = 1f

    val awayFromEdge: Int get() = config.awayFromEdge

    var offsetX by mutableFloatStateOf(0f)
        private set

    /** 0 at rest, 1 when the page is fully lifted towards the overview. */
    var lift by mutableFloatStateOf(0f)
        private set

    /** The preview of the tab just switched to, fading out once its page draws. */
    var handoff by mutableStateOf<Bitmap?>(null)
        private set
    var handoffAlpha by mutableFloatStateOf(0f)
        private set

    private var settling: Job? = null

    /** A switch decided on release but not yet made, while its animation runs. */
    private var pending: Int? = null
    private var horizontal: Boolean? = null
    private var armed = false

    override fun onDrag(x: Float, y: Float) {
        if (horizontal == null) {
            settling?.cancel()
            // A quick second swipe must not lose the first one.
            pending?.let { switchTo(it, preview = false) }
            horizontal = abs(x) > abs(y)
        }
        // With motion off the page stays put, but the gesture still counts and still clicks.
        val animated = motion?.enabled == true
        if (horizontal == true) {
            if (!config.swipeTabs) return
            val neighbour = neighbourFor(x)
            // Past the last tab the page resists, so the end can be felt.
            if (animated) offsetX = if (neighbour != null) x else x * 0.22f
            arm(neighbour != null && abs(x) > width * COMMIT_FRACTION / config.sensitivity)
        } else {
            val away = y * config.awayFromEdge
            val panel = config.panel
            if (panel != null) {
                if (animated) panel.drag((away / distance(PANEL_DISTANCE)).coerceIn(0f, 1f))
                arm(config.swipeUp && away > distance(OVERVIEW_DISTANCE))
            } else if (config.swipeUp) {
                val progress = liftProgress(away)
                if (animated) lift = progress
                arm(progress > COMMIT_LIFT)
            }
        }
    }

    /** A gesture distance in pixels, shorter the more sensitive the user set gestures. */
    private fun distance(value: Dp) = with(density) { value.toPx() } / config.sensitivity

    private fun liftProgress(away: Float) = (away / distance(LIFT_DISTANCE)).coerceIn(0f, 1f)

    override fun onRelease(x: Float, y: Float, velocityX: Float, velocityY: Float) {
        val wasHorizontal = horizontal ?: (abs(x) > abs(y))
        horizontal = null
        armed = false
        val fling = distance(FLING)
        val minimum = with(density) { 24.dp.toPx() }
        if (wasHorizontal) {
            val far = abs(x) > width * COMMIT_FRACTION / config.sensitivity
            val flung = abs(velocityX) > fling && sign(velocityX) == sign(x) && abs(x) > minimum
            val commit = config.swipeTabs && (far || flung) && neighbourFor(x) != null
            settleHorizontal(if (commit) x else 0f, velocityX)
            return
        }
        val away = y * config.awayFromEdge
        val speed = velocityY * config.awayFromEdge
        val flung = speed > fling && away > minimum
        val panel = config.panel
        when {
            away > 0 && panel != null -> {
                val overview = config.swipeUp && away > distance(OVERVIEW_DISTANCE)
                panel.release(open = !overview && (flung || away > distance(PANEL_COMMIT)), velocity = speed / distance(PANEL_DISTANCE))
                if (overview) config.openOverview()
            }
            away > 0 && config.swipeUp && (liftProgress(away) > COMMIT_LIFT || flung) -> {
                config.openOverview()
                settleLift()
            }
            away < 0 && config.swipeDown && (-away > distance(28.dp) || -speed > fling) -> {
                panel?.release(open = false, velocity = 0f)
                config.collapse()
            }
            else -> {
                panel?.release(open = false, velocity = 0f)
                settleLift()
            }
        }
    }

    override fun onCancel() {
        horizontal = null
        armed = false
        config.panel?.release(open = false, velocity = 0f)
        settleHorizontal(0f, 0f)
        settleLift()
    }

    private fun neighbourFor(x: Float): Tab? = if (x == 0f) null else config.tabsState().neighbour(if (x < 0) 1 else -1)

    private fun settleHorizontal(target: Float, velocity: Float) {
        val currentMotion = motion ?: return
        val spec = currentMotion.spatial(0.5f)
        settling?.cancel()
        val direction = if (target == 0f) null else if (target < 0) 1 else -1
        pending = direction
        settling = scope.launch {
            val end = if (direction == null) 0f else -direction * width
            if (motion?.enabled == true && offsetX != end) {
                animate(offsetX, end, initialVelocity = velocity, animationSpec = spec) { value, _ -> offsetX = value }
            }
            if (direction == null) {
                offsetX = 0f
                return@launch
            }
            switchTo(direction, preview = motion?.enabled == true)
            if (handoff != null) {
                // The new page needs a frame or two before it can replace its preview.
                delay(120)
                animate(1f, 0f, animationSpec = currentMotion.effects()) { value, _ -> handoffAlpha = value }
                handoff = null
            }
        }
    }

    private fun switchTo(direction: Int, preview: Boolean) {
        pending = null
        handoff = if (preview) config.tabsState().neighbour(direction)?.let { config.thumbnail(it.id) } else null
        handoffAlpha = 1f
        config.selectNeighbour(direction)
        offsetX = 0f
    }

    private fun settleLift() {
        val spec = motion?.spatial(0.001f) ?: return
        if (lift == 0f) return
        scope.launch { animate(lift, 0f, animationSpec = spec) { value, _ -> lift = value } }
    }

    private fun arm(commits: Boolean) {
        if (commits && !armed && config.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        armed = commits
    }

    private companion object {
        const val COMMIT_FRACTION = 0.35f
        const val COMMIT_LIFT = 0.45f
        val LIFT_DISTANCE = 180.dp
        val FLING = 800.dp
        val PANEL_DISTANCE = 260.dp
        val PANEL_COMMIT = 56.dp
        val OVERVIEW_DISTANCE = 340.dp
    }
}

@Composable
internal fun rememberTabSwipe(config: SwipeConfig): TabSwipe {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val motion = Evo.motion
    val swipe = remember(density) { TabSwipe(scope, density, haptic) }
    swipe.config = config
    swipe.motion = motion
    return swipe
}

/** The page's transform while a swipe is in progress. */
internal fun Modifier.followSwipe(swipe: TabSwipe): Modifier = graphicsLayer {
    translationX = swipe.offsetX
    val lift = swipe.lift
    if (lift > 0f) {
        scaleX = 1f - 0.12f * lift
        scaleY = 1f - 0.12f * lift
        translationY = swipe.awayFromEdge * 48.dp.toPx() * lift
    }
}

/** The neighbouring tab sliding in beside the page, and the fading preview after a switch. */
@Composable
internal fun SwipePreview(swipe: TabSwipe, tabs: TabsState, thumbnail: (String) -> Bitmap?) {
    val direction by remember(swipe) { derivedStateOf { sign(swipe.offsetX).toInt() } }
    if (direction != 0) {
        tabs.neighbour(-direction)?.let { neighbour ->
            TabPreview(
                neighbour,
                thumbnail(neighbour.id),
                Modifier.graphicsLayer { translationX = swipe.offsetX - direction * swipe.width },
            )
        }
    }
    swipe.handoff?.let { bitmap ->
        Image(
            bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillWidth,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = swipe.handoffAlpha },
        )
    }
}

@Composable
private fun TabPreview(tab: Tab, thumbnail: Bitmap?, modifier: Modifier) {
    Box(modifier.fillMaxSize().background(Evo.colors.background)) {
        if (thumbnail != null) {
            Image(
                thumbnail.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillWidth,
                alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize(),
            )
        } else {
            val newTab = UrlDisplay.isNewTab(tab.url)
            val title = if (newTab) "New tab" else UrlDisplay.titleOr(tab.title, tab.url)
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (!newTab) {
                    SiteBadge(tab.url, tab.title, size = 56.dp)
                    Spacer(Modifier.height(16.dp))
                }
                Text(title, style = Evo.type.title, color = Evo.colors.text, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
