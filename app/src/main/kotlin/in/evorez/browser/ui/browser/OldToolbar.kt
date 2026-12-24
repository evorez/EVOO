package `in`.evorez.browser.ui.browser

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import kotlin.math.roundToInt

/**
 * The old toolbar styles from before the island, restored from the 0.2 design: Dock is a solid
 * bar on the bottom edge, Floating is one row of glass ([Home · Shield · Address · Tabs · Menu],
 * sideways swipes walk the page's history instead of arrows), and Expanded puts a navigation
 * row under a filled address. While reading, each morphs down to just the site name
 * ([OldCompactLabel]) instead of gathering into a row.
 *
 * The old navigation row had a round + for a new tab; it is gone, as on the island — the menu
 * (•••) has New tab, and long-pressing Tabs makes one too.
 */

/** Whole height of the one-row pill and the edge bar. */
internal val OLD_HEIGHT = 50.dp

/** Whole height of the expanded pill: filled address row plus its navigation row. */
internal val OLD_ADDRESS_MIN = 42.dp
internal val OLD_COMPACT_HEIGHT = 36.dp
internal val OLD_EXPANDED_HEIGHT = OLD_ADDRESS_MIN + 44.dp + 8.dp

private val OLD_BUTTON = 44.dp
private val OLD_ICON = 21.dp
private val OLD_SPACING = 2.dp
private val OLD_MIN_ADDRESS = 150.dp

private val BADGE = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 10.sp, lineHeight = 13.sp)

/** How much of the old pill fits the width available to it. */
internal enum class OldContent { FULL, COMPACT, MINIMAL }

/** Drops outer buttons first, so the address always keeps [OLD_MIN_ADDRESS] to be read in. */
internal fun oldContentFitting(width: Dp): OldContent = when {
    width >= (OLD_BUTTON + OLD_SPACING) * 4 + OLD_MIN_ADDRESS -> OldContent.FULL
    width >= (OLD_BUTTON + OLD_SPACING) * 3 + OLD_MIN_ADDRESS -> OldContent.COMPACT
    else -> OldContent.MINIMAL
}

/**
 * Over a page the glass keeps a low floor while it blurs it, and a high one when
 * it cannot. The floor never exceeds the style's own fill, so the transparency
 * slider reaching 100% really does clear the pill instead of leaving a patch.
 */
@Composable
private fun oldFloatingFill(backdrop: Backdrop?): Float = when {
    backdrop != null && Evo.glass.blur > 0.dp -> minOf(0.15f, Evo.glass.fill)
    else -> 0.95f
}

/** The old floating style: a single row of glass over the page. */
@Composable
internal fun OldFloatingToolbar(
    state: ToolbarState,
    actions: ToolbarActions,
    collapse: () -> Float,
    backdrop: Backdrop?,
    width: Dp,
) {
    GlassSurface(
        modifier = Modifier.toolbarGestures(actions.swipe).testTag(TOOLBAR_TAG),
        cornerRadius = 28.dp, backdrop = backdrop, minFill = oldFloatingFill(backdrop),
    ) {
        OldMorph(
            collapse,
            full = { OldPillRow(state, actions, width, filledAddress = false) },
            compact = { OldCompactLabel(state, actions.expand) },
        )
    }
}

/** The old dock style: a solid bar flush with the bottom edge of the screen. */
@Composable
internal fun OldEdgeBar(
    state: ToolbarState,
    actions: ToolbarActions,
    collapse: () -> Float,
    width: Dp,
) {
    Box(
        Modifier.fillMaxWidth().background(Evo.colors.surface)
            .toolbarGestures(actions.swipe).testTag(TOOLBAR_TAG),
        contentAlignment = Alignment.Center,
    ) {
        OldMorph(
            collapse,
            full = {
                Row(
                    Modifier.width(width).height(OLD_HEIGHT).padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(OLD_SPACING),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OldPillControls(state, actions, oldContentFitting(width), filledAddress = true)
                }
            },
            compact = { OldCompactLabel(state, actions.expand) },
        )
    }
}

/** The old expanded style: a filled address over a row of navigation buttons, in one pill. */
@Composable
internal fun OldExpandedToolbar(
    state: ToolbarState,
    actions: ToolbarActions,
    collapse: () -> Float,
    backdrop: Backdrop?,
    width: Dp,
) {
    GlassSurface(
        modifier = Modifier.toolbarGestures(actions.swipe).testTag(TOOLBAR_TAG),
        cornerRadius = 28.dp, backdrop = backdrop, minFill = oldFloatingFill(backdrop),
    ) {
        OldMorph(
            collapse,
            full = {
                Column(Modifier.width(width).padding(horizontal = 4.dp, vertical = 4.dp)) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = OLD_ADDRESS_MIN).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OldAddressField(state, actions, Modifier.weight(1f), filled = true, minHeight = OLD_ADDRESS_MIN)
                    }
                    OldNavigationRow(state, actions, oldContentFitting(width))
                }
            },
            compact = { OldCompactLabel(state, actions.expand) },
        )
    }
}

/**
 * One row. The Floating pill leads with a single Home button in the slot the
 * Back arrow used to hold (centred in the pill's height, like every button
 * here); Back and Forward are a sideways swipe away — right goes back, left
 * goes forward (see TabSwipe's history swipe). Every other style keeps arrows.
 */
@Composable
private fun OldPillRow(state: ToolbarState, actions: ToolbarActions, width: Dp, filledAddress: Boolean) {
    Row(
        Modifier.width(width).height(OLD_HEIGHT).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(OLD_SPACING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OldPillControls(state, actions, oldContentFitting(width), filledAddress, floating = true)
    }
}

@Composable
private fun RowScope.OldPillControls(
    state: ToolbarState,
    actions: ToolbarActions,
    content: OldContent,
    filledAddress: Boolean,
    floating: Boolean = false,
) {
    if (content != OldContent.MINIMAL) {
        if (floating) OldHomeButton(actions) else OldBackButton(state, actions)
    }
    if (content == OldContent.FULL) OldShieldButton(state, actions)
    OldAddressField(state, actions, Modifier.weight(1f), filled = filledAddress)
    if (content != OldContent.MINIMAL) OldTabsButton(state, actions)
    OldMenuButton(actions)
}

/** The navigation buttons under the expanded pill's address. */
@Composable
private fun OldNavigationRow(state: ToolbarState, actions: ToolbarActions, content: OldContent) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OldBackButton(state, actions)
        if (content != OldContent.MINIMAL) {
            EvoIconButton(
                Glyphs.Forward, "Forward", actions.forward, enabled = state.canGoForward,
                size = OLD_BUTTON, iconSize = OLD_ICON,
            )
        }
        if (content == OldContent.FULL) OldShieldButton(state, actions)
        OldTabsButton(state, actions)
        OldMenuButton(actions)
    }
}

/** The address as the old styles drew it: security mark, centred host, load time beneath. */
@Composable
private fun OldAddressField(
    state: ToolbarState,
    actions: ToolbarActions,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    minHeight: Dp = OLD_ADDRESS_MIN,
) {
    BoxWithConstraints(modifier) {
        OldAddressRow(state, actions, filled, minHeight, roomy = maxWidth >= 205.dp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OldAddressRow(
    state: ToolbarState,
    actions: ToolbarActions,
    filled: Boolean,
    minHeight: Dp,
    roomy: Boolean,
) {
    val colors = Evo.colors
    val (icon, tint) = securityIcon(state)
    val button = min(40.dp, minHeight)
    Row(
        Modifier.fillMaxWidth().clip(CircleShape)
            // The filled address is a tint over the glass; at full transparency
            // and in Ghost Mode it must vanish with the rest of the pane.
            .then(if (filled && Evo.glass.fill > 0.02f) Modifier.background(colors.fill) else Modifier)
            .then(if (state.private) Modifier.border(1.dp, colors.privateAccent.copy(alpha = 0.55f), CircleShape) else Modifier)
            .defaultMinSize(minHeight = minHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EvoIconButton(
            icon,
            if (state.onNewTabPage) "Search" else "Site information: " + state.security.name.lowercase(),
            if (state.onNewTabPage) actions.edit else actions.site,
            tint = tint, size = button, iconSize = 17.dp,
        )
        Column(
            Modifier.weight(1f)
                .combinedClickable(role = Role.Button, onClick = actions.edit)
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
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
        if (state.video) {
            EvoIconButton(
                Glyphs.PictureInPicture, "Picture in picture", actions.pictureInPicture,
                tint = colors.accent, size = button, iconSize = 17.dp,
            )
        } else if (state.bookmarked != null && !state.loading) {
            EvoIconButton(
                if (state.bookmarked) Glyphs.StarFilled else Glyphs.Star,
                if (state.bookmarked) "Delete bookmark" else "Add bookmark",
                actions.bookmark,
                tint = if (state.bookmarked) colors.accent else colors.textMuted,
                size = button, iconSize = 17.dp,
            )
        }
        when {
            // Nothing to balance the search button with: the placeholder needs the room.
            state.onNewTabPage -> Spacer(Modifier.width(8.dp))
            state.loading -> EvoIconButton(Glyphs.Close, "Stop loading", actions.stop, size = button, iconSize = 17.dp)
            state.bookmarked == null || roomy -> EvoIconButton(Glyphs.Reload, "Reload", actions.reload, size = button, iconSize = 17.dp)
        }
    }
}

@Composable
private fun OldBackButton(state: ToolbarState, actions: ToolbarActions) {
    EvoIconButton(
        Glyphs.Back, "Back", actions.back, enabled = state.canGoBack, onLongClick = actions.history,
        size = OLD_BUTTON, iconSize = OLD_ICON,
    )
}

/** The Floating pill's single centred button: Home, where Back and Forward used to be. */
@Composable
private fun OldHomeButton(actions: ToolbarActions) {
    EvoIconButton(
        Glyphs.Home, "Home", actions.home, onLongClick = actions.history,
        size = OLD_BUTTON, iconSize = OLD_ICON,
    )
}

@Composable
private fun OldMenuButton(actions: ToolbarActions) {
    // Glyphs.Menu is the horizontal •••.
    EvoIconButton(Glyphs.Menu, "Menu", actions.menu, size = OLD_BUTTON, iconSize = OLD_ICON)
}

@Composable
private fun OldShieldButton(state: ToolbarState, actions: ToolbarActions) {
    Box(contentAlignment = Alignment.TopEnd) {
        EvoIconButton(
            if (state.blockingEnabled) Glyphs.Shield else Glyphs.ShieldOff,
            if (state.blockingEnabled) "Protection: ${state.blocked} blocked" else "Protection off for this site",
            actions.site,
            tint = if (state.blocked > 0) Evo.colors.accent else Evo.colors.text,
            size = OLD_BUTTON, iconSize = OLD_ICON,
        )
        if (state.blocked > 0 && state.blockingEnabled) {
            Text(
                if (state.blocked > 99) "99+" else state.blocked.toString(),
                style = BADGE,
                color = Evo.colors.onAccent,
                modifier = Modifier.padding(top = 2.dp).clip(CircleShape).background(Evo.colors.accent).padding(horizontal = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OldTabsButton(state: ToolbarState, actions: ToolbarActions) {
    Box(
        Modifier.size(OLD_BUTTON).clip(CircleShape)
            .combinedClickable(role = Role.Button, onClick = actions.tabs, onLongClick = actions.newTab)
            .semantics { contentDescription = "Tabs: ${state.tabCount} open. Long press for a new tab" },
        contentAlignment = Alignment.Center,
    ) {
        EvoIcon(
            Glyphs.Tabs, null,
            tint = if (state.private) Evo.colors.privateAccent else Evo.colors.text,
            size = OLD_ICON,
        )
    }
}

/** What remains of an old-style toolbar while reading: the site name, tap to bring it back. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OldCompactLabel(state: ToolbarState, onExpand: () -> Unit) {
    Row(
        Modifier.clip(CircleShape)
            .combinedClickable(role = Role.Button, onClick = onExpand)
            .semantics { contentDescription = "Show toolbar" }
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
            state.label,
            style = Evo.type.caption.withGhostShadow(), color = Evo.colors.text, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp),
        )
    }
}

/**
 * Morphs between the [full] toolbar and the [compact] site name as [fraction] goes from 0 to 1.
 * Only the visible one is composed at rest, so hidden buttons can't be touched or spoken.
 */
@Composable
private fun OldMorph(fraction: () -> Float, full: @Composable () -> Unit, compact: @Composable () -> Unit) {
    val current by rememberUpdatedState(fraction)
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
        val width = oldBetween(wideWidth, small?.width ?: wideWidth, f)
        val height = oldBetween(wideHeight, small?.height ?: wideHeight, f)
        layout(width, height) {
            wide?.placeWithLayer((width - wide.width) / 2, (height - wide.height) / 2) {
                alpha = (1f - f * 2f).coerceIn(0f, 1f)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            small?.placeWithLayer((width - small.width) / 2, (height - small.height) / 2) {
                alpha = (f * 2f - 1f).coerceIn(0f, 1f)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
        }
    }
}

private fun oldBetween(start: Int, end: Int, fraction: Float) = start + ((end - start) * fraction).roundToInt()
