package `in`.evorez.browser.ui.browser

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import `in`.evorez.browser.design.Backdrop
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.GlassOver
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.engine.SecurityLevel
import `in`.evorez.browser.model.ToolbarStyle
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Test tag of the toolbar. */
const val TOOLBAR_TAG = "toolbar"

/** Everything the toolbar shows. */
data class ToolbarState(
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
    /** How long the page took to load, or null while it is loading. */
    val loadMillis: Long? = null,
    /** Null when the page can't be bookmarked. */
    val bookmarked: Boolean? = null,
    /** A video on the page can move into its own small window. */
    val video: Boolean = false,
    val menuOpen: Boolean = false,
    /** A small tick when the highlighted button changes. */
    val haptics: Boolean = false,
)

class ToolbarActions(
    val edit: () -> Unit,
    val site: () -> Unit,
    val reload: () -> Unit,
    val stop: () -> Unit,
    val home: () -> Unit,
    val back: () -> Unit,
    val forward: () -> Unit,
    val history: () -> Unit,
    val tabs: () -> Unit,
    val newTab: () -> Unit,
    val menu: () -> Unit,
    val swipe: ToolbarSwipe,
    /** Brings the whole toolbar back after it has shrunk. */
    val expand: () -> Unit = {},
    /** Holding the address. */
    val hold: () -> Unit = {},
    val bookmark: () -> Unit = {},
    val pictureInPicture: () -> Unit = {},
    /** Shares the current page; the island's trailing button. */
    val share: () -> Unit = {},
)

/** "840 ms", or "2.4 s" once a second has passed. */
fun formatLoadTime(millis: Long): String = if (millis < 1_000) "$millis ms" else "%.1f s".format(millis / 1000f)

/**
 * In Ghost Mode the pane is gone and only the icons and labels float over the
 * page, so labels get a soft shadow to stay readable whatever is behind them.
 */
@Composable
internal fun TextStyle.withGhostShadow(): TextStyle =
    if (Evo.glass.needsTextShadow) {
        copy(shadow = Shadow(Color.Black.copy(alpha = 0.65f), Offset(0f, 2f), 6f))
    } else {
        this
    }

/** Swipes follow the finger: tabs sideways, all tabs upwards, and the small toolbar downwards. */
internal fun Modifier.toolbarGestures(swipe: ToolbarSwipe): Modifier = pointerInput(swipe) {
    val velocity = VelocityTracker()
    var total = Offset.Zero
    detectDragGestures(
        onDragStart = {
            total = Offset.Zero
            velocity.resetTracking()
        },
        onDrag = { change, amount ->
            change.consume()
            total += amount
            velocity.addPosition(change.uptimeMillis, total)
            swipe.onDrag(total.x, total.y)
        },
        onDragEnd = {
            val speed = velocity.calculateVelocity()
            swipe.onRelease(total.x, total.y, speed.x, speed.y)
        },
        onDragCancel = swipe::onCancel,
    )
}

/** Space between the pieces of the toolbar. */
private val GAP = 8.dp

/** Height of the address, and of every piece once the toolbar has shrunk. */
private val ROW = 48.dp
private val BAR = 60.dp

/** How tall the toolbar is, whole or [small]. The old styles (see OldToolbar.kt) are one pill or bar. */
internal fun toolbarHeight(small: Boolean, short: Boolean, style: ToolbarStyle = ToolbarStyle.ISLAND): Dp = when (style) {
    ToolbarStyle.ISLAND -> if (small || short) ROW else ROW + GAP + BAR
    ToolbarStyle.DOCK, ToolbarStyle.FLOATING -> if (small) OLD_COMPACT_HEIGHT else OLD_HEIGHT
    ToolbarStyle.EXPANDED -> if (small) OLD_COMPACT_HEIGHT else OLD_EXPANDED_HEIGHT
}

/**
 * The toolbar. In the island style, in the manner of Apple Music's: three pieces of glass floating
 * over the page. The address lies above a capsule of labelled buttons with a round ••• beside it.
 * As [collapse] goes from 0 to 1 they gather into a single row, the capsule shrinking to a circle
 * that brings it back and the address sinking in between.
 *
 * The old styles live in OldToolbar.kt: Dock is a solid bar on the bottom edge, Floating is the
 * one-row glass pill, and Expanded adds a navigation row under its address. They morph down to
 * just the site name while reading instead.
 *
 * [dark] says which side the page behind is on. On [short] screens the island has one row from the start.
 */
@Composable
fun Toolbar(
    state: ToolbarState,
    actions: ToolbarActions,
    collapse: () -> Float,
    dark: Boolean,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    short: Boolean = false,
    style: ToolbarStyle = ToolbarStyle.ISLAND,
) {
    val current by rememberUpdatedState(collapse)
    // Only what can be seen is composed at rest, so hidden buttons can't be touched or spoken.
    val whole by remember { derivedStateOf { current() < 0.99f } }
    val small by remember { derivedStateOf { current() > 0.01f } }
    val docked = style == ToolbarStyle.DOCK
    BoxWithConstraints(
        modifier.fillMaxWidth().padding(horizontal = if (docked) 0.dp else 16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        // The old pills may stretch to 640dp, as they did before the island capped the width at 480dp.
        val width = when {
            docked -> maxWidth
            style == ToolbarStyle.ISLAND -> min(maxWidth, if (short) 860.dp else 480.dp)
            else -> min(maxWidth, 640.dp)
        }
        val buttons = if (short) 272.dp else width - BAR - GAP
        GlassOver(dark) {
            if (style != ToolbarStyle.ISLAND) {
                when (style) {
                    ToolbarStyle.DOCK -> OldEdgeBar(state, actions, current, width)
                    ToolbarStyle.FLOATING -> OldFloatingToolbar(state, actions, current, backdrop, width)
                    ToolbarStyle.EXPANDED -> OldExpandedToolbar(state, actions, current, backdrop, width)
                    ToolbarStyle.ISLAND -> error("unreachable: island handled below")
                }
                return@GlassOver
            }
            val bar: @Composable () -> Unit = {
                GlassSurface(cornerRadius = BAR, backdrop = backdrop) {
                    if (whole) {
                        // Keeps its full width and is cut off by the shrinking glass.
                        Buttons(
                            state, actions, labels = !short,
                            Modifier.fillMaxHeight().wrapContentWidth(Alignment.Start, unbounded = true).width(buttons)
                                .graphicsLayer { alpha = (1f - current() * 2.5f).coerceIn(0f, 1f) },
                        )
                    }
                    if (small) {
                        Round("Show toolbar", actions.expand, Modifier.graphicsLayer { alpha = (current() * 2.5f - 1.5f).coerceIn(0f, 1f) }) {
                            TabCount(state, Evo.colors.accent)
                        }
                    }
                }
            }
            val address: @Composable () -> Unit = {
                GlassSurface(cornerRadius = ROW, backdrop = backdrop) { Address(state, actions, roomy = !small) }
            }
            val end: @Composable () -> Unit = {
                GlassSurface(cornerRadius = BAR, backdrop = backdrop) {
                    // ••• opens the menu (which has New tab); long-press still makes a new tab.
                    Round("Menu. Long press for a new tab", actions.menu, onLongClick = actions.newTab) {
                        EvoIcon(Glyphs.More, null, size = 25.dp)
                    }
                }
            }
            Layout(
                contents = listOf(bar, end, address),
                modifier = Modifier.width(width).toolbarGestures(actions.swipe).testTag(TOOLBAR_TAG),
            ) { (bars, ends, addresses), constraints ->
                val fraction = current().coerceIn(0f, 1f)
                val total = constraints.maxWidth
                val gap = GAP.roundToPx()
                val row = ROW.roundToPx()
                val tall = if (short) row else BAR.roundToPx()
                val height = between(if (short) row else row + gap + tall, row, fraction)
                val round = between(tall, row, fraction)
                // The capsule gets out of the way before the address comes down.
                val barWidth = between(buttons.roundToPx(), row, (fraction / 0.6f).coerceAtMost(1f))
                val sunk = ((fraction - 0.15f) / 0.85f).coerceAtLeast(0f)
                val from = if (short) buttons.roundToPx() + gap else 0
                val left = between(from, row + gap, sunk)
                val right = between(if (short) row + gap else 0, row + gap, sunk)
                val barPiece = bars.first().measure(Constraints.fixed(barWidth, round))
                val endPiece = ends.first().measure(Constraints.fixed(round, round))
                val addressPiece = addresses.first().measure(Constraints.fixed((total - left - right).coerceAtLeast(0), row))
                layout(total, height) {
                    barPiece.place(0, height - round)
                    endPiece.place(total - round, height - round)
                    addressPiece.place(left, 0)
                }
            }
        }
    }
}

private fun between(start: Int, end: Int, fraction: Float) = start + ((end - start) * fraction).roundToInt()

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Round(
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Box(
        modifier.fillMaxSize().clip(CircleShape)
            .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun Buttons(state: ToolbarState, actions: ToolbarActions, labels: Boolean, modifier: Modifier) {
    // The highlighted button (Home on the start page) carries a fluid bubble
    // behind it: it stretches towards its next button while travelling, with a
    // specular line along its top edge, and clicks a small tick into the finger
    // as it lands.
    val selectedIndex = if (state.onNewTabPage) 0 else -1
    val place by animateFloatAsState(
        selectedIndex.coerceAtLeast(0).toFloat(), Evo.motion.spatial(0.001f), label = "bar bubble",
    )
    val hapticsFeedback = LocalHapticFeedback.current
    var announced by remember { mutableStateOf(selectedIndex) }
    LaunchedEffect(selectedIndex) {
        if (state.haptics && selectedIndex >= 0 && selectedIndex != announced) {
            hapticsFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        announced = selectedIndex
    }
    val bubbleBase = Evo.colors.text
    Row(
        modifier.padding(4.dp).drawBehind {
            if (selectedIndex < 0) return@drawBehind
            val cell = size.width / 5f
            val inset = 1.dp.toPx()
            val stretch = 1f + min(0.4f, abs(place - selectedIndex) * 0.32f)
            val bubbleWidth = ((cell - inset * 2) * stretch).coerceAtMost(size.width - inset * 2)
            val center = (place + 0.5f) * cell
            val x = if (layoutDirection == LayoutDirection.Ltr) center - bubbleWidth / 2 else size.width - center - bubbleWidth / 2
            val radius = CornerRadius(size.height / 2)
            drawRoundRect(
                Brush.verticalGradient(
                    0f to bubbleBase.copy(alpha = 0.16f),
                    1f to bubbleBase.copy(alpha = 0.07f),
                ),
                Offset(x, inset), Size(bubbleWidth, size.height - inset * 2), radius,
            )
            drawRoundRect(
                Brush.linearGradient(
                    0f to Color.White.copy(alpha = 0.5f),
                    0.55f to Color.White.copy(alpha = 0.16f),
                    1f to Color.White.copy(alpha = 0.3f),
                    start = Offset(x, inset),
                    end = Offset(x + bubbleWidth, inset),
                ),
                Offset(x + 1.dp.toPx(), inset + 0.75.dp.toPx()),
                Size((bubbleWidth - 2.dp.toPx()).coerceAtLeast(0f), (size.height - inset * 2 - 1.5.dp.toPx()).coerceAtLeast(0f)),
                CornerRadius(radius.y),
                style = Stroke(0.75.dp.toPx()),
            )
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarItem("Home", "Home", labels, actions.home, selected = state.onNewTabPage && !state.menuOpen) { EvoIcon(Glyphs.Home, null, tint = it) }
        BarItem("Back", "Back", labels, actions.back, enabled = state.canGoBack, onLongClick = actions.history) { EvoIcon(Glyphs.Back, null, tint = it) }
        BarItem("Forward", "Forward", labels, actions.forward, enabled = state.canGoForward) { EvoIcon(Glyphs.Forward, null, tint = it) }
        BarItem("Tabs", "Tabs: ${state.tabCount} open. Long press for a new tab", labels, actions.tabs, onLongClick = actions.newTab) {
            TabCount(state, if (state.private) Evo.colors.privateAccent else it)
        }
        // The capsule's trailing slot shares the page; the round ••• bubble
        // beside the capsule remains the main menu.
        BarItem("Share", "Share", labels, actions.share, enabled = !state.onNewTabPage) { EvoIcon(Glyphs.Share, null, tint = it) }
    }
}

/** A symbol over its name; the chosen one is lit in the accent colour, over the bubble drawn by [Buttons]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.BarItem(
    label: String,
    description: String,
    labels: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    icon: @Composable (Color) -> Unit,
) {
    val colors = Evo.colors
    val tint = if (selected) colors.accent else if (enabled) colors.text else colors.text.copy(alpha = 0.3f)
    Column(
        Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
            .combinedClickable(enabled = enabled, role = Role.Button, onClick = onClick, onLongClick = onLongClick)
            .semantics {
                contentDescription = description
                if (selected) this.selected = true
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        icon(tint)
        if (labels) {
            Spacer(Modifier.height(2.dp))
            Text(
                label, style = Evo.type.caption.copy(fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium).withGhostShadow(), color = tint,
                maxLines = 1, softWrap = false, modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}

/** How many tabs are open, in a tab. */
@Composable
private fun TabCount(state: ToolbarState, tint: Color) {
    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
        EvoIcon(Glyphs.TabSquare, null, tint = tint)
        Text(
            state.tabCount.toString(),
            style = Evo.type.caption.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.SemiBold), color = tint,
            maxLines = 1, softWrap = false, modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
internal fun securityIcon(state: ToolbarState): Pair<Glyph, Color> = when {
    state.onNewTabPage -> Glyphs.Search to Evo.colors.textMuted
    !state.blockingEnabled -> Glyphs.ShieldOff to Evo.colors.warning
    state.security == SecurityLevel.SECURE -> Glyphs.Lock to Evo.colors.textMuted
    state.security == SecurityLevel.INSECURE -> Glyphs.Warning to Evo.colors.warning
    state.security == SecurityLevel.DANGEROUS -> Glyphs.Warning to Evo.colors.danger
    else -> Glyphs.Info to Evo.colors.textMuted
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Address(state: ToolbarState, actions: ToolbarActions, roomy: Boolean) {
    val colors = Evo.colors
    val (icon, tint) = securityIcon(state)
    val details = listOfNotNull(
        state.blocked.takeIf { it > 0 && state.blockingEnabled && !state.onNewTabPage }?.let { "$it blocked" },
        state.loadMillis?.let(::formatLoadTime),
    ).joinToString("  ·  ")
    Row(
        Modifier.fillMaxSize()
            .then(if (state.private) Modifier.border(1.dp, colors.privateAccent.copy(alpha = 0.7f), CircleShape) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EvoIconButton(
            icon,
            if (state.onNewTabPage) "Search" else "Site information: " + state.security.name.lowercase(),
            if (state.onNewTabPage) actions.edit else actions.site,
            tint = tint, size = ROW, iconSize = 17.dp,
        )
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .combinedClickable(role = Role.Button, onClick = actions.edit, onLongClick = actions.hold)
                .semantics {
                    contentDescription = "Address: " + state.label.ifEmpty { "empty" }
                    if (details.isNotEmpty()) stateDescription = details
                    onLongClick("Page actions") { actions.hold(); true }
                },
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                state.label.ifEmpty { if (state.private) "Search privately" else "Search or address" },
                style = Evo.type.headline.copy(fontSize = 15.5.sp, lineHeight = 19.sp).withGhostShadow(),
                color = if (state.label.isEmpty()) colors.textMuted else colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            if (details.isNotEmpty()) {
                Text(
                    details, style = Evo.type.caption.copy(fontSize = 10.5.sp, lineHeight = 13.sp), color = colors.textMuted, maxLines = 1,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
        if (state.video) {
            Small(Glyphs.PictureInPicture, "Picture in picture", actions.pictureInPicture, colors.accent)
        } else if (state.bookmarked != null && !state.loading && roomy) {
            Small(
                if (state.bookmarked) Glyphs.StarFilled else Glyphs.Star,
                if (state.bookmarked) "Delete bookmark" else "Add bookmark",
                actions.bookmark,
                if (state.bookmarked) colors.accent else colors.textMuted,
            )
        }
        when {
            // Balances the search button on the other side.
            state.onNewTabPage -> Spacer(Modifier.width(ROW))
            state.loading -> Small(Glyphs.Close, "Stop loading", actions.stop, colors.text)
            else -> Small(Glyphs.Reload, "Reload", actions.reload, colors.text)
        }
        if (!state.onNewTabPage) Spacer(Modifier.width(4.dp))
    }
}

@Composable
private fun Small(glyph: Glyph, description: String, onClick: () -> Unit, tint: Color) =
    EvoIconButton(glyph, description, onClick, tint = tint, size = 40.dp, iconSize = 18.dp)
