package `in`.evorez.browser.ui.browser

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import `in`.evorez.browser.model.AnimationIntensity
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import `in`.evorez.browser.design.Backdrop
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.engine.SecurityLevel
import `in`.evorez.browser.model.HandMode
import `in`.evorez.browser.model.PillAlignment
import `in`.evorez.browser.model.hostOf
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.R
import `in`.evorez.browser.ui.SiteBadge
import `in`.evorez.browser.model.PillContent
import `in`.evorez.browser.model.AddressBarSettings
import `in`.evorez.browser.model.AddressBarStyle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A single tap waits to see whether another follows; this keeps the wait too short to notice. */
@Composable
internal fun QuickDoubleTap(content: @Composable () -> Unit) {
    val current = LocalViewConfiguration.current
    val quick = remember(current) {
        object : ViewConfiguration by current {
            override val doubleTapTimeoutMillis: Long get() = 200
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides quick, content = content)
}

@Composable
internal fun BackButton(state: AddressBarState, actions: AddressBarActions, metrics: AddressBarMetrics) {
    EvoIconButton(
        Glyphs.Back, "Back", actions.back, enabled = state.canGoBack, onLongClick = actions.history,
        size = metrics.button, iconSize = metrics.icon,
    )
}

@Composable
internal fun ToolbarButton(actions: AddressBarActions, metrics: AddressBarMetrics) {
    EvoIconButton(Glyphs.Menu, "Toolbar", actions.toolbar, size = metrics.button, iconSize = metrics.icon)
}

/** Site settings shortcut in the pill rows: the Evo logo. The blocked count
 *  lives in the spoken description and the privacy UI, not as a badge here. */
@Composable
internal fun SiteSettingsButton(state: AddressBarState, actions: AddressBarActions, metrics: AddressBarMetrics) {
    val description = if (state.blockingEnabled) "Protection: ${state.blocked} blocked" else "Protection off for this site"
    val fraction = state.downloadFraction
    val pulse = remember { Animatable(1f) }
    var previousFraction by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(fraction) {
        val previous = previousFraction
        if (previous != null && previous >= 0.99f && fraction == null) {
            pulse.snapTo(1f)
            pulse.animateTo(1.28f, spring(dampingRatio = 0.5f, stiffness = 300f))
            pulse.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 300f))
        }
        previousFraction = fraction
    }
    Box(
        Modifier
            .size(metrics.button)
            .clickable(role = Role.Button, onClick = actions.site)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (fraction != null || state.downloadFailed) {
            // Batch 3: the progress ring hugs the logo's own circular boundary
            // (just outside the emblem), not the whole button's outer edge.
            Box(Modifier.size(metrics.button * 0.62f)) {
                EvoOrbitRing(fraction = fraction, failed = state.downloadFailed, private = state.private)
            }
        }
        Image(
            painterResource(R.drawable.evo_logo),
            contentDescription = null,
            modifier = Modifier.height(metrics.button * 0.42f).graphicsLayer {
                scaleX = pulse.value
                scaleY = pulse.value
            },
            contentScale = ContentScale.FillHeight,
        )
    }
}

/**
 * Evo Orbit (EVO2-16): a thin ring inside the logo button showing the
 * frontmost download — byte-weighted arc for known sizes, three chasing
 * dots ahead of the arc for unknown sizes, frozen while paused, and a
 * single subtle error dot after a failure. Nothing animates while idle.
 */
@Composable
private fun EvoOrbitRing(fraction: Float?, failed: Boolean, private: Boolean) {
    val accent = if (private) Evo.colors.privateAccent else Evo.colors.accent
    val reduced = Evo.motion.intensity == AnimationIntensity.NONE
    val rotation = if (fraction == null || reduced) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "orbit")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
            label = "orbitAngle",
        )
        angle
    }
    val dangerColor = Evo.colors.danger
    Canvas(Modifier.fillMaxSize()) {
        val stroke = 2.dp.toPx()
        val radius = (size.minDimension - stroke) / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        when {
            fraction != null && fraction >= 0f -> {
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = 360f * fraction.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
            fraction != null -> {
                // Unknown size: three dots chasing around the ring.
                val dotR = stroke * 0.9f
                for (step in 0..2) {
                    val radians = Math.toRadians((rotation + step * 42f - 90f).toDouble())
                    val dotCenter = Offset(
                        center.x + (radius * kotlin.math.cos(radians)).toFloat(),
                        center.y + (radius * kotlin.math.sin(radians)).toFloat(),
                    )
                    drawCircle(accent.copy(alpha = 1f - step * 0.25f), radius = dotR, center = dotCenter)
                }
            }
            failed -> {
                val dotCenter = Offset(center.x, center.y - radius)
                drawCircle(dangerColor, radius = stroke * 1.1f, center = dotCenter)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TabsButton(state: AddressBarState, actions: AddressBarActions, metrics: AddressBarMetrics) {
    Box(
        Modifier
            .size(metrics.button)
            .clip(CircleShape)
            .combinedClickable(role = Role.Button, onClick = actions.tabs, onLongClick = actions.newTab)
            .semantics { contentDescription = "Tabs: ${state.tabCount} open. Long press for a new tab" },
        contentAlignment = Alignment.Center,
    ) {
        EvoIcon(Glyphs.Tabs, null, tint = if (state.private) Evo.colors.privateAccent else Evo.colors.text, size = metrics.icon)
    }
}

/** Orders the outer controls for the preferred hand. */
@Composable
internal fun RowScope.Sides(handMode: HandMode, start: @Composable RowScope.() -> Unit, middle: @Composable RowScope.() -> Unit, end: @Composable RowScope.() -> Unit) {
    if (handMode == HandMode.RIGHT) {
        start()
        middle()
        end()
    } else {
        end()
        middle()
        start()
    }
}

/** One row of controls around the address, for the floating pill and the edge bar. */
@Composable
internal fun RowScope.PillControls(
    state: AddressBarState,
    actions: AddressBarActions,
    content: PillContent,
    metrics: AddressBarMetrics,
    filledAddress: Boolean,
    barStyle: Boolean = false,
) {
    Sides(
        state.handMode,
        start = {
            if (content != PillContent.MINIMAL) {
                // In the bar style, Back stands inside the address field on the left.
                if (!barStyle) BackButton(state, actions, metrics)
                SiteSettingsButton(state, actions, metrics)
            }
        },
        middle = {
            AddressField(
                state, actions, Modifier.weight(1f), filled = filledAddress,
                minHeight = min(44.dp, metrics.height - 8.dp),
                barBack = barStyle,
            )
        },
        end = {
            if (content != PillContent.MINIMAL) TabsButton(state, actions, metrics)
            ToolbarButton(actions, metrics)
        },
    )
}

/** The navigation buttons of the expanded and split styles. */
@Composable
internal fun NavigationRow(
    state: AddressBarState,
    actions: AddressBarActions,
    content: PillContent,
    metrics: AddressBarMetrics,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        val items = buildList<@Composable () -> Unit> {
            add { BackButton(state, actions, metrics) }
            if (content != PillContent.MINIMAL) {
                add {
                    EvoIconButton(
                        Glyphs.Forward, "Forward", actions.forward, enabled = state.canGoForward,
                        size = metrics.button, iconSize = metrics.icon,
                    )
                }
            }
            if (content == PillContent.FULL) {
                add { EvoIconButton(Glyphs.Plus, "New tab", actions.newTab, size = metrics.button, iconSize = metrics.icon) }
            }
            if (content != PillContent.MINIMAL) {
                add { SiteSettingsButton(state, actions, metrics) }
            }
            add { TabsButton(state, actions, metrics) }
            add { ToolbarButton(actions, metrics) }
        }
        (if (state.handMode == HandMode.RIGHT) items else items.asReversed()).forEach { it() }
    }
}
