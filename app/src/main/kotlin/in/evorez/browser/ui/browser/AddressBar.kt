package `in`.evorez.browser.ui.browser

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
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

/** Test tag of whichever addressBar carries the controls. */
const val ADDRESS_BAR_TAG = "toolbar"

/** One open tab as the tab bar shows it. */
data class TabBarTab(
    val id: String,
    val url: String,
    val title: String,
    val active: Boolean,
) {
    /** What identifies the tab in words: its title, or the site it is on. */
    val label: String
        get() = title.ifEmpty {
            if (UrlDisplay.isNewTab(url)) "New tab" else hostOf(url)?.removePrefix("www.") ?: "New tab"
        }
}

/** Everything a addressBar shows and can do, so every style behaves the same. */
data class AddressBarState(
    val label: String,
    val security: SecurityLevel,
    val loading: Boolean,
    val blocked: Int,
    val blockingEnabled: Boolean,
    val tabCount: Int,
    val private: Boolean,
    val canGoBack: Boolean,
    val canGoForward: Boolean,
    val onNewTabPage: Boolean,
    val handMode: HandMode,
    /** How long the page took to load, or null while it is loading or when it isn't to be shown. */
    val loadMillis: Long? = null,
    /** Null when the page can't be bookmarked or the star isn't to be shown. */
    val bookmarked: Boolean? = null,
    /** The open tabs, for the tab bar; empty while it is off. */
    val tabBarTabs: List<TabBarTab> = emptyList(),
    /** Live page progress (0..1), read in the draw phase so ticks never recompose. */
    val progress: () -> Float = { 0f },
    /** When the tab bar is off, loading progress is drawn on the address pill instead. */
    val progressOnAddress: Boolean = false,
    /** A custom accent picked from the rainbow swatch: progress is drawn as a rainbow. */
    val rainbowProgress: Boolean = false,
)

class AddressBarActions(
    val edit: () -> Unit,
    val site: () -> Unit,
    val reload: () -> Unit,
    val stop: () -> Unit,
    val back: () -> Unit,
    val forward: () -> Unit,
    val history: () -> Unit,
    val tabs: () -> Unit,
    val newTab: () -> Unit,
    val toolbar: () -> Unit,
    val doubleTap: (() -> Unit)?,
    val swipe: AddressBarSwipe,
    /** Holding the address without moving it. */
    val hold: () -> Unit = {},
    val bookmark: () -> Unit = {},
    /** Moves the pill about; null where it can't go anywhere. */
    val mover: AddressBarMover? = null,
    /** Switches to the tab with this id; only the tab bar uses it. */
    val selectTab: (String) -> Unit = {},
    /** Closes the tab with this id; only the tab bar uses it. */
    val closeTab: (String) -> Unit = {},
    /** Opens the privacy dashboard; Islands shows it there instead of Back while this is set. */
    val privacyPiece: (() -> Unit)? = null,
)

/** "840 ms", or "2.4 s" once a second has passed. */
fun formatLoadTime(millis: Long): String = if (millis < 1_000) "$millis ms" else "%.1f s".format(millis / 1000f)

/**
 * Swipes follow the finger (tabs sideways, panel or overview away from the edge, collapse
 * towards it). A pill floating free of the edges moves with up and down drags instead.
 */
fun Modifier.addressBarGestures(actions: AddressBarActions, movable: Boolean = true): Modifier = this
    .pointerInput(actions.swipe, actions.mover, movable) {
        val velocity = VelocityTracker()
        val mover = actions.mover.takeIf { movable }
        var total = Offset.Zero
        var moving: Boolean? = null
        detectDragGestures(
            onDragStart = {
                total = Offset.Zero
                moving = null
                velocity.resetTracking()
            },
            onDrag = { change, amount ->
                change.consume()
                total += amount
                if (moving == null) {
                    moving = mover != null && mover.free && abs(total.y) > abs(total.x)
                    if (moving == true) mover?.lift()
                }
                if (moving == true) {
                    mover?.dragBy(amount)
                } else {
                    velocity.addPosition(change.uptimeMillis, total)
                    actions.swipe.onDrag(total.x, total.y)
                }
            },
            onDragEnd = {
                if (moving == true) {
                    mover?.drop()
                } else {
                    val speed = velocity.calculateVelocity()
                    actions.swipe.onRelease(total.x, total.y, speed.x, speed.y)
                }
            },
            onDragCancel = { if (moving == true) mover?.cancel() else actions.swipe.onCancel() },
        )
    }
    .pointerInput(actions.doubleTap) {
        val doubleTap = actions.doubleTap ?: return@pointerInput
        detectTapGestures(onDoubleTap = { doubleTap() })
    }

/** Touch targets and icon sizes, following the addressBar settings. */
@Immutable
internal data class AddressBarMetrics(val height: Dp, val button: Dp, val icon: Dp, val spacing: Dp) {
    /** Drops buttons that wouldn't leave the address enough room to be read. */
    fun fitting(content: PillContent, width: Dp): PillContent =
        PillContent.entries.drop(content.ordinal).firstOrNull { width >= (button + spacing) * buttonsOf(it) + MIN_ADDRESS }
            ?: PillContent.MINIMAL

    /** The same for separate pieces, whose outer buttons are as wide as they are tall. */
    fun fittingIslands(content: PillContent, width: Dp): PillContent =
        PillContent.entries.drop(content.ordinal).firstOrNull {
            width >= when (it) {
                PillContent.FULL -> height * 3 + ISLAND_GAP * 2
                PillContent.COMPACT -> height * 2 + ISLAND_GAP * 2
                PillContent.MINIMAL -> height + ISLAND_GAP
            } + MIN_ADDRESS
        } ?: PillContent.MINIMAL

    private fun buttonsOf(content: PillContent) = when (content) {
        PillContent.FULL -> 4
        PillContent.COMPACT -> 3
        PillContent.MINIMAL -> 1
    }

    private companion object {
        val MIN_ADDRESS = 150.dp
    }
}

internal fun AddressBarSettings.metrics() = AddressBarMetrics(
    height = height.dp,
    button = min(height - 4, max(44, iconSize + 22)).dp,
    icon = iconSize.dp,
    spacing = spacing.dp,
)

/** The EVO shield standing in for the lock on secure pages: accent-filled with the emblem, so it reads at a glance. */
@Composable
private fun EvoShieldMark(size: Dp) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        val accent = Evo.colors.accent
        Canvas(Modifier.size(size).clip(CircleShape)) {
            val w = this.size.width
            val h = this.size.height
            val shield = Path().apply {
                moveTo(w * 0.5f, h * 0.04f)
                cubicTo(w * 0.67f, h * 0.11f, w * 0.83f, h * 0.13f, w * 0.93f, h * 0.15f)
                cubicTo(w * 0.93f, h * 0.48f, w * 0.87f, h * 0.76f, w * 0.5f, h * 0.96f)
                cubicTo(w * 0.13f, h * 0.76f, w * 0.07f, h * 0.48f, w * 0.07f, h * 0.15f)
                cubicTo(w * 0.17f, h * 0.13f, w * 0.33f, h * 0.11f, w * 0.5f, h * 0.04f)
                close()
            }
            withTransform({ scale(0.92f, 0.92f, Offset(w * 0.5f, h * 0.5f)) }) { drawPath(shield, accent) }
        }
        Image(
            painterResource(R.mipmap.ic_launcher_foreground_monochrome),
            contentDescription = null,
            colorFilter = ColorFilter.tint(Evo.colors.onAccent),
            modifier = Modifier.padding(bottom = size * 0.06f).size(size * 0.6f),
            contentScale = ContentScale.FillBounds,
        )
    }
}

@Composable
internal fun securityIcon(state: AddressBarState) = when {
    state.onNewTabPage -> Glyphs.Search to Evo.colors.textMuted
    state.security == SecurityLevel.SECURE -> Glyphs.Lock to Evo.colors.textMuted
    state.security == SecurityLevel.INSECURE -> Glyphs.Warning to Evo.colors.warning
    state.security == SecurityLevel.DANGEROUS -> Glyphs.Warning to Evo.colors.danger
    else -> Glyphs.Info to Evo.colors.textMuted
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AddressField(
    state: AddressBarState,
    actions: AddressBarActions,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    minHeight: Dp = 44.dp,
) {
    // The star and Reload both fit beside the address only when there is room to spare.
    BoxWithConstraints(modifier) { AddressRow(state, actions, filled, minHeight, roomy = maxWidth >= 205.dp) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AddressRow(state: AddressBarState, actions: AddressBarActions, filled: Boolean, minHeight: Dp, roomy: Boolean) {
    val colors = Evo.colors
    val (icon, tint) = securityIcon(state)
    val button = min(40.dp, minHeight)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .then(if (filled) Modifier.background(colors.fill) else Modifier)
            .then(if (state.private) Modifier.border(1.dp, colors.privateAccent.copy(alpha = 0.55f), CircleShape) else Modifier)
            .then(if (state.progressOnAddress) Modifier.borderProgress(state, 999.dp) else Modifier)
            .defaultMinSize(minHeight = minHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!state.onNewTabPage && state.security == SecurityLevel.SECURE) {
            // The EVO shield in the lock's place: same 17dp footprint, accent-filled so it stands out.
            Box(
                Modifier
                    .size(button)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = "Site information: secure", onClick = actions.site)
                    .semantics { contentDescription = "Site information: secure" },
                contentAlignment = Alignment.Center,
            ) {
                EvoShieldMark(17.dp)
            }
        } else {
            EvoIconButton(
                icon,
                if (state.onNewTabPage) "Search" else "Site information: " + state.security.name.lowercase(),
                if (state.onNewTabPage) actions.edit else actions.site,
                tint = tint,
                size = button,
                iconSize = 17.dp,
            )
        }
        QuickDoubleTap {
            Column(
                Modifier
                    .weight(1f)
                    .holdGesture(actions.mover, actions.hold)
                    .combinedClickable(role = Role.Button, onClick = actions.edit, onDoubleClick = actions.doubleTap)
                    .semantics {
                        contentDescription = "Address: " + state.label.ifEmpty { "empty" }
                        state.loadMillis?.let { stateDescription = "Loaded in " + formatLoadTime(it) }
                        onLongClick("Page actions") { actions.hold(); true }
                    }
                    .defaultMinSize(minHeight = minHeight),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    state.label.ifEmpty { if (state.private) "Search privately" else "Search or address" },
                    style = Evo.type.body.copy(fontSize = 16.sp),
                    color = if (state.label.isEmpty()) colors.textMuted else colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                state.loadMillis?.let {
                    Text(
                        formatLoadTime(it),
                        style = Evo.type.caption.copy(fontSize = 10.sp, lineHeight = 12.sp),
                        color = colors.textMuted,
                        maxLines = 1,
                    )
                }
            }
        }
        val star = state.bookmarked
        if (star != null && !state.loading) {
            EvoIconButton(
                if (star) Glyphs.StarFilled else Glyphs.Star,
                if (star) "Delete bookmark" else "Add bookmark",
                actions.bookmark,
                tint = if (star) colors.accent else colors.textMuted,
                size = button,
                iconSize = 17.dp,
            )
        }
        when {
            // Nothing to balance the search button with: the placeholder needs the room.
            state.onNewTabPage -> Spacer(Modifier.width(8.dp))
            state.loading -> EvoIconButton(Glyphs.Close, "Stop loading", actions.stop, size = button, iconSize = 17.dp)
            star == null || roomy -> EvoIconButton(Glyphs.Reload, "Reload", actions.reload, size = button, iconSize = 17.dp)
        }
    }
}

/** A single tap waits to see whether another follows; this keeps the wait too short to notice. */
@Composable
private fun QuickDoubleTap(content: @Composable () -> Unit) {
    val current = LocalViewConfiguration.current
    val quick = remember(current) {
        object : ViewConfiguration by current {
            override val doubleTapTimeoutMillis: Long get() = 200
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides quick, content = content)
}

@Composable
private fun BackButton(state: AddressBarState, actions: AddressBarActions, metrics: AddressBarMetrics) {
    EvoIconButton(
        Glyphs.Back, "Back", actions.back, enabled = state.canGoBack, onLongClick = actions.history,
        size = metrics.button, iconSize = metrics.icon,
    )
}

@Composable
private fun ToolbarButton(actions: AddressBarActions, metrics: AddressBarMetrics) {
    EvoIconButton(Glyphs.Menu, "Toolbar", actions.toolbar, size = metrics.button, iconSize = metrics.icon)
}

@Composable
/** Site settings shortcut in the pill rows, with the blocked count riding along. */
private fun SiteSettingsButton(state: AddressBarState, actions: AddressBarActions, metrics: AddressBarMetrics) {
    Box(contentAlignment = Alignment.TopEnd) {
        EvoIconButton(
            Glyphs.Sliders,
            if (state.blockingEnabled) "Protection: ${state.blocked} blocked" else "Protection off for this site",
            actions.site,
            tint = if (state.blocked > 0) Evo.colors.accent else Evo.colors.text,
            size = metrics.button,
            iconSize = metrics.icon,
        )
        if (state.blocked > 0 && state.blockingEnabled) {
            Text(
                if (state.blocked > 99) "99+" else state.blocked.toString(),
                style = BADGE,
                color = Evo.colors.onAccent,
                modifier = Modifier.padding(top = 2.dp).clip(CircleShape).background(Evo.colors.accent).padding(horizontal = 6.dp),
            )
        }
    }
}

/** The winged EVO badge that stands where Back would: tap it for the privacy dashboard. */
@Composable
private fun PrivacyPiece(onPrivacy: () -> Unit, metrics: AddressBarMetrics) {
    val emblemContext = LocalContext.current
    val emblem = remember {
        ContextCompat.getDrawable(emblemContext, R.mipmap.ic_launcher_foreground_monochrome)?.let { drawable ->
            val width = drawable.intrinsicWidth.coerceAtLeast(1)
            val height = drawable.intrinsicHeight.coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, width, height)
            drawable.draw(android.graphics.Canvas(bitmap))
            bitmap.asImageBitmap()
        }
    }
    val edge = if (Evo.colors.isDark) Color.White.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.18f)
    Box(
        Modifier
            .size(metrics.button)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = "Privacy dashboard", onClick = onPrivacy)
            .semantics { contentDescription = "Privacy dashboard" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(metrics.button * 0.84f)) {
            val w = size.width
            val h = size.height
            val shield = Path().apply {
                moveTo(w * 0.5f, h * 0.03f)
                cubicTo(w * 0.68f, h * 0.13f, w * 0.82f, h * 0.17f, w * 0.93f, h * 0.19f)
                lineTo(w * 0.93f, h * 0.46f)
                cubicTo(w * 0.93f, h * 0.72f, w * 0.74f, h * 0.88f, w * 0.5f, h * 0.97f)
                cubicTo(w * 0.26f, h * 0.88f, w * 0.07f, h * 0.72f, w * 0.07f, h * 0.46f)
                lineTo(w * 0.07f, h * 0.19f)
                cubicTo(w * 0.18f, h * 0.17f, w * 0.32f, h * 0.13f, w * 0.5f, h * 0.03f)
                close()
            }
            drawPath(shield, Color.Black)
            // Wings first, so the emblem sits over their roots.
            val wing = Color.White.copy(alpha = 0.92f)
            fun feathers(mirror: Boolean) {
                val fx = { x: Float -> if (mirror) w - x else x }
                drawPath(Path().apply {
                    moveTo(fx(w * 0.54f), h * 0.40f)
                    quadraticTo(fx(w * 0.74f), h * 0.26f, fx(w * 0.92f), h * 0.24f)
                    quadraticTo(fx(w * 0.78f), h * 0.38f, fx(w * 0.60f), h * 0.48f)
                    close()
                }, wing)
                drawPath(Path().apply {
                    moveTo(fx(w * 0.54f), h * 0.51f)
                    quadraticTo(fx(w * 0.72f), h * 0.41f, fx(w * 0.90f), h * 0.41f)
                    quadraticTo(fx(w * 0.76f), h * 0.53f, fx(w * 0.60f), h * 0.57f)
                    close()
                }, wing)
            }
            feathers(mirror = false)
            feathers(mirror = true)
            emblem?.let { bmp ->
                drawImage(
                    bmp,
                    dstOffset = IntOffset((w * 0.29f).roundToInt(), (h * 0.15f).roundToInt()),
                    dstSize = IntSize((w * 0.42f).roundToInt(), (h * 0.42f).roundToInt()),
                    colorFilter = ColorFilter.tint(Color.White),
                )
            }
            clipPath(shield) {
                drawOval(
                    Color.White.copy(alpha = 0.16f),
                    topLeft = Offset(w * 0.18f, -h * 0.18f),
                    size = Size(w * 0.64f, h * 0.34f),
                )
            }
            drawPath(shield, edge, style = Stroke(width = 1.2.dp.toPx()))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabsButton(state: AddressBarState, actions: AddressBarActions, metrics: AddressBarMetrics) {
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
private fun RowScope.Sides(handMode: HandMode, start: @Composable RowScope.() -> Unit, middle: @Composable RowScope.() -> Unit, end: @Composable RowScope.() -> Unit) {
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
private fun RowScope.PillControls(
    state: AddressBarState,
    actions: AddressBarActions,
    content: PillContent,
    metrics: AddressBarMetrics,
    filledAddress: Boolean,
) {
    Sides(
        state.handMode,
        start = {
            if (content != PillContent.MINIMAL) BackButton(state, actions, metrics)
            if (content == PillContent.FULL) SiteSettingsButton(state, actions, metrics)
        },
        middle = {
            AddressField(
                state, actions, Modifier.weight(1f), filled = filledAddress,
                minHeight = min(44.dp, metrics.height - 8.dp),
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
private fun NavigationRow(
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
                add { SiteSettingsButton(state, actions, metrics) }
            }
            add { TabsButton(state, actions, metrics) }
            add { ToolbarButton(actions, metrics) }
        }
        (if (state.handMode == HandMode.RIGHT) items else items.asReversed()).forEach { it() }
    }
}

/** Test tag of the tab bar pill, wherever it docks. */
const val TAB_BAR_TAG = "tab-bar"

/** The size of one tab circle in the tab bar, following the bar's own height. */
internal fun tabItemSize(barHeight: Dp): Dp = (barHeight - 6.dp).coerceIn(38.dp, 60.dp)

/** One open tab in the tab bar: its site badge in a circle, ringed while it is showing. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabPill(tab: TabBarTab, actions: AddressBarActions, itemSize: Dp, privateMode: Boolean) {
    val colors = Evo.colors
    val ring = if (tab.active) (if (privateMode) colors.privateAccent else colors.accent) else colors.separator
    val freshTab = UrlDisplay.isNewTab(tab.url)
    // The showing tab's bubble springs up a touch larger, like the other watery indicators.
    val bubble by animateFloatAsState(if (tab.active) 1f else 0.9f, Evo.motion.spatial(0.001f), label = "tab-bubble")
    Box(Modifier.size(itemSize).testTag("tabbar-tab-" + tab.id), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(itemSize - 6.dp)
                .graphicsLayer {
                    scaleX = bubble
                    scaleY = bubble
                }
                .clip(CircleShape)
                .background(if (freshTab) Color.Black else Color.Transparent)
                .border(if (tab.active) 2.dp else 1.dp, ring, CircleShape)
                .combinedClickable(role = Role.Tab, onClick = { actions.selectTab(tab.id) })
                .semantics { contentDescription = (if (tab.active) "Current tab: " else "Tab: ") + tab.label },
            contentAlignment = Alignment.Center,
        ) {
            if (freshTab) {
                // A fresh tab has no site yet: the app emblem stands in for the globe.
                Image(
                    painterResource(R.mipmap.ic_launcher_foreground_monochrome),
                    contentDescription = null,
                    modifier = Modifier.size((itemSize - 6.dp) * 0.84f),
                    contentScale = ContentScale.FillBounds,
                    colorFilter = ColorFilter.tint(if (tab.active) colors.accent else Color.White),
                )
            } else {
                SiteBadge(tab.url, tab.title, size = itemSize - 6.dp, circleShape = true)
            }
        }
        if (tab.active) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-2).dp, y = 2.dp)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(colors.accent)
                    .combinedClickable(role = Role.Button, onClick = { actions.closeTab(tab.id) })
                    .semantics { contentDescription = "Close tab: " + tab.label },
                contentAlignment = Alignment.Center,
            ) {
                EvoIcon(Glyphs.Close, null, tint = colors.onAccent, size = 8.dp)
            }
        }
    }
}

/** The + at the end of the tab bar: a new tab, in accent so it is the obvious next step. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabBarPlus(actions: AddressBarActions, itemSize: Dp) {
    val colors = Evo.colors
    Box(
        Modifier
            .size(itemSize - 4.dp)
            .clip(CircleShape)
            .background(colors.accent)
            .testTag(TAB_BAR_PLUS_TAG)
            .combinedClickable(role = Role.Button, onClick = actions.newTab)
            .semantics { contentDescription = "New tab" },
        contentAlignment = Alignment.Center,
    ) {
        EvoIcon(Glyphs.Plus, null, tint = colors.onAccent, size = 20.dp)
    }
}

/** Test tag of the tab bar's + button. */
const val TAB_BAR_PLUS_TAG = "tab-bar-plus"

/**
 * The open tabs in a row, latest calls the scroll: the active tab is brought into
 * view whenever the selection changes, and the + stays pinned at the end.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TabBarRow(state: AddressBarState, actions: AddressBarActions, itemSize: Dp, modifier: Modifier = Modifier) {
    val tabs = state.tabBarTabs
    val listState = rememberLazyListState()
    val activeIndex = tabs.indexOfFirst { it.active }
    LaunchedEffect(activeIndex, tabs.size) {
        if (activeIndex >= 0) listState.animateScrollToItem(activeIndex)
    }
    Row(
        modifier
            .fillMaxWidth()
            .semantics {
                onLongClick("Open tabs") { actions.tabs(); true }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LazyRow(
            Modifier.weight(1f),
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(tabs, key = { it.id }) { tab -> TabPill(tab, actions, itemSize, state.private) }
        }
        if (tabs.isNotEmpty()) {
            Box(
                Modifier
                    .padding(horizontal = 6.dp)
                    .width(1.dp)
                    .height(itemSize - 14.dp)
                    .background(Evo.colors.outline.copy(alpha = 0.55f)),
            )
        }
        Box(Modifier.padding(end = 2.dp), contentAlignment = Alignment.Center) {
            TabBarPlus(actions, itemSize)
        }
    }
}

/** The open tabs in a column, for a tab bar standing along the left or right edge. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TabBarColumn(state: AddressBarState, actions: AddressBarActions, itemSize: Dp, modifier: Modifier = Modifier) {
    val tabs = state.tabBarTabs
    val listState = rememberLazyListState()
    val activeIndex = tabs.indexOfFirst { it.active }
    LaunchedEffect(activeIndex, tabs.size) {
        if (activeIndex >= 0) listState.animateScrollToItem(activeIndex)
    }
    Column(
        modifier
            .semantics {
                onLongClick("Open tabs") { actions.tabs(); true }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LazyColumn(
            Modifier.weight(1f, fill = false),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(tabs, key = { it.id }) { tab -> TabPill(tab, actions, itemSize, state.private) }
        }
        if (tabs.isNotEmpty()) {
            Box(
                Modifier
                    .padding(vertical = 6.dp)
                    .height(1.dp)
                    .width(itemSize - 14.dp)
                    .background(Evo.colors.outline.copy(alpha = 0.55f)),
            )
        }
        Box(Modifier.padding(bottom = 2.dp), contentAlignment = Alignment.Center) {
            TabBarPlus(actions, itemSize)
        }
    }
}

/** Over arbitrary page content the body keeps a floor, higher when nothing blurs it. */
@Composable
internal fun floatingFill(floating: Boolean, backdrop: Backdrop?): Float = when {
    !floating -> 0f
    backdrop != null && Evo.glass.blur > 0.dp -> 0.15f
    // Without blur, keep sharp page text from competing with the addressBar's labels.
    else -> 0.95f
}

/**
 * Page-loading progress drawn along this element's own border, clipped inside it: the stroke
 * sits half a width inside the edge, so nothing is ever painted outside the border. Reading
 * [AddressBarState.progress] in the draw phase keeps ticks off the composition. A custom accent
 * (picked from the rainbow swatch in Settings) draws the progress as a rainbow.
 */
@Composable
internal fun Modifier.borderProgress(state: AddressBarState, corner: Dp): Modifier {
    val accent = Evo.colors.accent
    val rainbow = remember { Brush.sweepGradient((0..6).map { Color.hsv(it * 60f % 360f, 0.7f, 0.95f) }) }
    val brush: Brush = if (state.rainbowProgress) rainbow else SolidColor(accent)
    return drawWithContent {
        drawContent()
        if (!state.loading) return@drawWithContent
        val fraction = state.progress().coerceIn(0f, 1f)
        if (fraction <= 0f || fraction >= 1f) return@drawWithContent
        val stroke = 2.dp.toPx()
        val inset = stroke / 2f
        val width = size.width - stroke
        val height = size.height - stroke
        if (width <= 0f || height <= 0f) return@drawWithContent
        val radius = min(corner.toPx(), min(width, height) / 2f).coerceAtLeast(0f)
        val outline = android.graphics.Path().apply {
            addRoundRect(inset, inset, size.width - inset, size.height - inset, radius, radius, android.graphics.Path.Direction.CW)
        }
        val measure = android.graphics.PathMeasure(outline, false)
        val shown = android.graphics.Path()
        measure.getSegment(0f, measure.length * fraction, shown, true)
        drawPath(shown.asComposePath(), brush, style = Stroke(width = stroke, cap = StrokeCap.Round))
    }
}

/**
 * The addressBar as glass: ISLANDS is in pieces, FLOATING one row, EXPANDED adds a navigation row,
 * and SPLIT keeps only navigation (its address sits in a bar at the top). While reading,
 * [collapse] shrinks it to the site name.
 */
@Composable
fun GlassAddressBar(
    state: AddressBarState,
    actions: AddressBarActions,
    look: AddressBarSettings,
    collapse: () -> Float,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    floating: Boolean = false,
    tint: Color? = null,
) {
    val alignment = when (look.alignment) {
        PillAlignment.LEFT -> Alignment.CenterStart
        PillAlignment.CENTER -> Alignment.Center
        PillAlignment.RIGHT -> Alignment.CenterEnd
    }
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = look.sideMargin.dp), contentAlignment = alignment) {
        val width = min(maxWidth * (look.widthPercent / 100f), 640.dp)
        val mover = actions.mover?.takeIf { it.enabled }
        GlassPill(
            state, actions, look, width, collapse, onExpand,
            modifier = if (mover != null) Modifier.carriedBy(mover) else Modifier,
            backdrop = backdrop, floating = floating, tint = tint,
        )
    }
}

/** The pill itself, [width] wide until it collapses. */
@Composable
internal fun GlassPill(
    state: AddressBarState,
    actions: AddressBarActions,
    look: AddressBarSettings,
    width: Dp,
    collapse: () -> Float,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    floating: Boolean = false,
    tint: Color? = null,
) {
    val metrics = look.metrics()
    val mover = actions.mover
    // Raised a little while it is carried.
    val lift by animateFloatAsState(if (mover?.lifted == true) 1.04f else 1f, Evo.motion.spatial(0.001f), label = "lift")
    val carried = modifier
        .graphicsLayer {
            scaleX = lift
            scaleY = lift
        }
        .addressBarGestures(actions)
        .testTag(ADDRESS_BAR_TAG)
    val base = tint ?: Evo.colors.glassTint
    val fill = floatingFill(floating, backdrop)
    if (look.style == AddressBarStyle.ISLANDS) {
        Islands(state, actions, metrics, look.content, width, collapse, onExpand, carried) { piece ->
            GlassSurface(cornerRadius = Evo.glass.corner(28.dp), backdrop = backdrop, base = base, minFill = fill) { piece() }
        }
        return
    }
    val content = metrics.fitting(look.content, width)
    GlassSurface(carried, cornerRadius = Evo.glass.corner(28.dp), backdrop = backdrop, base = base, minFill = fill) {
        Morph(
            collapse,
            full = { FullPill(state, actions, look.style, content, metrics, Modifier.width(width)) },
            compact = { CompactLabel(state, onExpand) },
        )
    }
}

@Composable
private fun FullPill(
    state: AddressBarState,
    actions: AddressBarActions,
    style: AddressBarStyle,
    content: PillContent,
    metrics: AddressBarMetrics,
    modifier: Modifier,
) {
    when (style) {
        AddressBarStyle.EXPANDED -> Column(modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = metrics.height - 8.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                AddressField(state, actions, Modifier.weight(1f), filled = true, minHeight = min(44.dp, metrics.height - 8.dp))
            }
            NavigationRow(state, actions, content, metrics)
        }
        AddressBarStyle.SPLIT -> NavigationRow(state, actions, content, metrics, modifier.heightIn(min = metrics.height).padding(horizontal = 4.dp))
        AddressBarStyle.ISLANDS, AddressBarStyle.FLOATING, AddressBarStyle.BAR -> Row(
            modifier.height(metrics.height).padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(metrics.spacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillControls(state, actions, content, metrics, filledAddress = false)
        }
    }
}

/** Space between the pieces of the addressBar. */
private val ISLAND_GAP = 8.dp

private val BADGE = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 10.sp, lineHeight = 13.sp)

/**
 * The addressBar in pieces, each its own [piece] of glass: back — or site settings, while
 * it is on — the address, and tabs with the menu.
 * While reading, the outer ones melt into the address as that shrinks to the site name.
 */
@Composable
private fun Islands(
    state: AddressBarState,
    actions: AddressBarActions,
    metrics: AddressBarMetrics,
    wanted: PillContent,
    width: Dp,
    collapse: () -> Float,
    onExpand: () -> Unit,
    modifier: Modifier,
    piece: @Composable (@Composable () -> Unit) -> Unit,
) {
    val current by rememberUpdatedState(collapse)
    val whole by remember { derivedStateOf { current() < 0.99f } }
    val content = metrics.fittingIslands(wanted, width)
    val round = metrics.copy(button = metrics.height)
    val inner = metrics.copy(button = metrics.height - 4.dp)
    val back: @Composable () -> Unit = {
        if (whole && content != PillContent.MINIMAL) {
            piece {
                val privacyPiece = actions.privacyPiece
                if (privacyPiece != null) PrivacyPiece(privacyPiece, round) else BackButton(state, actions, round)
            }
        }
    }
    val more: @Composable () -> Unit = {
        if (whole) {
            piece {
                if (content == PillContent.FULL) {
                    Row(Modifier.height(metrics.height).padding(horizontal = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        TabsButton(state, actions, inner)
                        ToolbarButton(actions, inner)
                    }
                } else {
                    ToolbarButton(actions, round)
                }
            }
        }
    }
    val address: @Composable () -> Unit = {
        piece {
            Morph(
                collapse,
                full = { AddressField(state, actions, Modifier.fillMaxWidth(), filled = false, minHeight = metrics.height) },
                compact = { CompactLabel(state, onExpand) },
            )
        }
    }
    val right = state.handMode == HandMode.RIGHT
    Layout(contents = listOf(if (right) back else more, address, if (right) more else back), modifier) { (starts, middles, ends), constraints ->
        val f = current().coerceIn(0f, 1f)
        val gap = ISLAND_GAP.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val start = starts.firstOrNull()?.measure(loose)
        val end = ends.firstOrNull()?.measure(loose)
        val left = if (start != null) start.width + gap else 0
        val sides = left + if (end != null) end.width + gap else 0
        val room = width.roundToPx().coerceAtMost(constraints.maxWidth) - sides
        val middle = middles.first().measure(loose.copy(maxWidth = room.coerceAtLeast(0)))
        val total = middle.width + between(sides, 0, f)
        val height = between(maxOf(middle.height, start?.height ?: 0, end?.height ?: 0), middle.height, f)
        layout(total, height) {
            val fade: GraphicsLayerScope.() -> Unit = {
                alpha = (1f - f * 1.8f).coerceIn(0f, 1f)
                // Each part fades by itself, so the shadows aren't cut off at the edges of a layer.
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            start?.placeWithLayer(0, (height - start.height) / 2, layerBlock = fade)
            end?.placeWithLayer(total - end.width, (height - end.height) / 2, layerBlock = fade)
            middle.place(between(left, 0, f), (height - middle.height) / 2)
        }
    }
}

/** What remains of a addressBar while reading: the site name. */
@Composable
private fun CompactLabel(state: AddressBarState, onExpand: () -> Unit) {
    Row(
        Modifier.clickable(role = Role.Button, onClickLabel = "Show address bar", onClick = onExpand)
            .padding(horizontal = 18.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A secure page needs no mark; anything else keeps its warning in sight.
        if (state.security != SecurityLevel.SECURE) {
            val (icon, tint) = securityIcon(state)
            EvoIcon(icon, null, tint = tint, size = 12.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            state.label, style = Evo.type.caption, color = Evo.colors.text, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp),
        )
    }
}

/** Morphs between the [full] pill and the [compact] one as [fraction] goes from 0 to 1. */
@Composable
private fun Morph(fraction: () -> Float, full: @Composable () -> Unit, compact: @Composable () -> Unit) {
    val current by rememberUpdatedState(fraction)
    // Only the visible one is composed at rest, so hidden buttons can't be touched or spoken.
    val showFull by remember { derivedStateOf { current() < 0.99f } }
    val showCompact by remember { derivedStateOf { current() > 0.01f } }
    val shownFull: @Composable () -> Unit = { if (showFull) full() }
    val shownCompact: @Composable () -> Unit = { if (showCompact) compact() }
    Layout(contents = listOf(shownFull, shownCompact)) { (fulls, compacts), constraints ->
        val f = current().coerceIn(0f, 1f)
        val wide = fulls.firstOrNull()?.measure(constraints)
        val small = compacts.firstOrNull()?.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val wideWidth = wide?.width ?: small?.width ?: 0
        val wideHeight = wide?.height ?: small?.height ?: 0
        val width = between(wideWidth, small?.width ?: wideWidth, f)
        val height = between(wideHeight, small?.height ?: wideHeight, f)
        layout(width, height) {
            wide?.placeWithLayer((width - wide.width) / 2, (height - wide.height) / 2) { alpha = (1f - f * 2f).coerceIn(0f, 1f) }
            small?.placeWithLayer((width - small.width) / 2, (height - small.height) / 2) { alpha = (f * 2f - 1f).coerceIn(0f, 1f) }
        }
    }
}

private fun between(start: Int, end: Int, fraction: Float) = start + ((end - start) * fraction).roundToInt()

/** The addressBar as a solid bar on a screen edge; while reading it narrows to the site name. */
@Composable
fun EdgeBar(
    state: AddressBarState,
    actions: AddressBarActions,
    look: AddressBarSettings,
    color: Color,
    collapsed: Boolean,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val metrics = look.metrics()
    BoxWithConstraints(
        modifier.fillMaxWidth().background(color).addressBarGestures(actions).testTag(ADDRESS_BAR_TAG),
        contentAlignment = Alignment.Center,
    ) {
        val content = metrics.fitting(look.content, maxWidth)
        if (collapsed) {
            CompactLabel(state, onExpand)
        } else {
            Row(
                Modifier.fillMaxWidth().heightIn(min = metrics.height).padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(metrics.spacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PillControls(state, actions, content, metrics, filledAddress = true)
            }
        }
    }
}

/** The split style's address bar at the top of the screen. */
@Composable
fun AddressBand(state: AddressBarState, actions: AddressBarActions, color: Color, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().background(color).addressBarGestures(actions).padding(horizontal = 12.dp, vertical = 6.dp)) {
        AddressField(state, actions, Modifier.weight(1f))
    }
}

/** Brings back a addressBar that slid away while reading. */
@Composable
fun ToolbarHandle(actions: AddressBarActions, onExpand: () -> Unit, backdrop: Backdrop?, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(width = 120.dp, height = 28.dp)
            .addressBarGestures(actions, movable = false)
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = "Show address bar", onClick = onExpand)
            .semantics { contentDescription = "Show address bar" },
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(Modifier.size(width = 44.dp, height = 5.dp), cornerRadius = 2.5.dp, shadow = 0f, backdrop = backdrop, minFill = 0.6f) {}
    }
}


