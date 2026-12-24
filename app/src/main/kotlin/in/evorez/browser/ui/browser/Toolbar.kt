package `in`.evorez.browser.ui.browser

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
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
)

/** "840 ms", or "2.4 s" once a second has passed. */
fun formatLoadTime(millis: Long): String = if (millis < 1_000) "$millis ms" else "%.1f s".format(millis / 1000f)

/** Swipes follow the finger: tabs sideways, all tabs upwards, and the small toolbar downwards. */
private fun Modifier.toolbarGestures(swipe: ToolbarSwipe): Modifier = pointerInput(swipe) {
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

/** How tall the toolbar is, whole or [small]. Dock and floating are one card, so no gap between rows. */
internal fun toolbarHeight(small: Boolean, short: Boolean, style: ToolbarStyle = ToolbarStyle.ISLAND): Dp =
    if (small || short) ROW else ROW + BAR + if (style == ToolbarStyle.ISLAND) GAP else 0.dp

/**
 * The toolbar. In the island style, in the manner of Apple Music's: three pieces of glass floating
 * over the page. The address lies above a capsule of labelled buttons with a round ••• beside it.
 * As [collapse] goes from 0 to 1 they gather into a single row, the capsule shrinking to a circle
 * that brings it back and the address sinking in between.
 *
 * Dock is one full-width card flush with the bottom edge, and floating is one card with margins:
 * address above the labelled buttons in a single surface, shrinking to one row the same way.
 *
 * [dark] says which side the page behind is on. On [short] screens there is one row from the start.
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
        val width = if (docked) maxWidth else min(maxWidth, if (short) 860.dp else 480.dp)
        val buttons = if (short) 272.dp else width - BAR - GAP
        GlassOver(dark) {
            if (style != ToolbarStyle.ISLAND) {
                UnifiedToolbar(state, actions, current, backdrop, docked, short, width)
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

/**
 * Dock and floating: one glass card. Address above the labelled buttons;
 * while [collapse] goes to 1 the card shrinks to a single row with the tab
 * count on the left (brings it back) and ••• on the right.
 */
@Composable
private fun UnifiedToolbar(
    state: ToolbarState,
    actions: ToolbarActions,
    collapse: () -> Float,
    backdrop: Backdrop?,
    docked: Boolean,
    short: Boolean,
    width: Dp,
) {
    val fraction = collapse().coerceIn(0f, 1f)
    val shownWhole = fraction < 0.99f
    val shownSmall = fraction > 0.01f
    val fullHeight = if (short) ROW else ROW + BAR
    val height = ROW + (fullHeight - ROW) * (1f - fraction)
    val corner = if (docked) 0.dp else 28.dp
    Box(
        Modifier.width(width).height(height).toolbarGestures(actions.swipe).testTag(TOOLBAR_TAG),
    ) {
        GlassSurface(Modifier.fillMaxSize(), cornerRadius = corner, backdrop = backdrop) {
            if (shownWhole) {
                Box(
                    Modifier.fillMaxWidth().height(fullHeight).align(Alignment.TopCenter)
                        .graphicsLayer { alpha = (1f - fraction * 2.5f).coerceIn(0f, 1f) },
                ) {
                    if (short) {
                        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                            Buttons(state, actions, labels = false, Modifier.fillMaxHeight().width(272.dp))
                            Box(Modifier.weight(1f).fillMaxHeight()) { Address(state, actions, roomy = true) }
                            Box(Modifier.width(ROW).fillMaxHeight()) { MoreRound(actions) }
                        }
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxWidth().height(ROW)) { Address(state, actions, roomy = true) }
                            Box(Modifier.fillMaxWidth().weight(1f)) {
                                Buttons(state, actions, labels = true, Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            }
            if (shownSmall) {
                Row(
                    Modifier.fillMaxWidth().height(ROW).align(Alignment.TopCenter)
                        .graphicsLayer { alpha = (fraction * 2.5f - 1.5f).coerceIn(0f, 1f) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(ROW).fillMaxHeight()) {
                        Round("Show toolbar", actions.expand) { TabCount(state, Evo.colors.accent) }
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) { Address(state, actions, roomy = false) }
                    Box(Modifier.width(ROW).fillMaxHeight()) { MoreRound(actions) }
                }
            }
        }
    }
}

/** The ••• end button: menu on tap, new tab on long-press. */
@Composable
private fun MoreRound(actions: ToolbarActions) {
    Round("Menu. Long press for a new tab", actions.menu, onLongClick = actions.newTab) {
        EvoIcon(Glyphs.More, null, size = 25.dp)
    }
}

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
    Row(modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        BarItem("Home", "Home", labels, actions.home, selected = state.onNewTabPage && !state.menuOpen) { EvoIcon(Glyphs.Home, null, tint = it) }
        BarItem("Back", "Back", labels, actions.back, enabled = state.canGoBack, onLongClick = actions.history) { EvoIcon(Glyphs.Back, null, tint = it) }
        BarItem("Forward", "Forward", labels, actions.forward, enabled = state.canGoForward) { EvoIcon(Glyphs.Forward, null, tint = it) }
        BarItem("Tabs", "Tabs: ${state.tabCount} open. Long press for a new tab", labels, actions.tabs, onLongClick = actions.newTab) {
            TabCount(state, if (state.private) Evo.colors.privateAccent else it)
        }
        BarItem("Menu", "Menu", labels, actions.menu, selected = state.menuOpen) { EvoIcon(Glyphs.Menu, null, tint = it) }
    }
}

/** A symbol over its name; the chosen one is lit in the accent colour on a capsule of its own. */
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
            .then(if (selected) Modifier.background(colors.text.copy(alpha = 0.1f)) else Modifier)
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
                label, style = Evo.type.caption.copy(fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium), color = tint,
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
private fun securityIcon(state: ToolbarState): Pair<Glyph, Color> = when {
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
                style = Evo.type.headline.copy(fontSize = 15.5.sp, lineHeight = 19.sp),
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
