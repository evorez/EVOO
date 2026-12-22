package `in`.evorez.browser.ui.browser

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.design.Backdrop
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.engine.SecurityLevel
import `in`.evorez.browser.model.HandMode
import `in`.evorez.browser.model.ToolbarLayout

/** Everything a toolbar shows and can do, so every layout behaves the same. */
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
    val handMode: HandMode,
)

class ToolbarActions(
    val edit: () -> Unit,
    val site: () -> Unit,
    val reload: () -> Unit,
    val stop: () -> Unit,
    val back: () -> Unit,
    val forward: () -> Unit,
    val history: () -> Unit,
    val tabs: () -> Unit,
    val newTab: () -> Unit,
    val menu: () -> Unit,
    val doubleTap: (() -> Unit)?,
    val swipe: ToolbarSwipe,
)

/** Swipes follow the finger (tabs sideways, overview up, collapse down); double tap on empty areas. */
fun Modifier.toolbarGestures(actions: ToolbarActions): Modifier = this
    .pointerInput(actions.swipe) {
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
                actions.swipe.onDrag(total.x, total.y)
            },
            onDragEnd = {
                val speed = velocity.calculateVelocity()
                actions.swipe.onRelease(total.x, total.y, speed.x, speed.y)
            },
            onDragCancel = actions.swipe::onCancel,
        )
    }
    .pointerInput(actions.doubleTap) {
        val doubleTap = actions.doubleTap ?: return@pointerInput
        detectTapGestures(onDoubleTap = { doubleTap() })
    }

@Composable
private fun securityIcon(state: ToolbarState) = when {
    state.onNewTabPage -> Glyphs.Search to Evo.colors.textMuted
    state.security == SecurityLevel.SECURE -> Glyphs.Lock to Evo.colors.textMuted
    state.security == SecurityLevel.INSECURE -> Glyphs.Warning to Evo.colors.warning
    state.security == SecurityLevel.DANGEROUS -> Glyphs.Warning to Evo.colors.danger
    else -> Glyphs.Info to Evo.colors.textMuted
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AddressField(state: ToolbarState, actions: ToolbarActions, modifier: Modifier = Modifier, filled: Boolean = true) {
    val colors = Evo.colors
    val (icon, tint) = securityIcon(state)
    Row(
        modifier
            .clip(CircleShape)
            .then(if (filled) Modifier.background(colors.text.copy(alpha = 0.06f)) else Modifier)
            .then(if (state.private) Modifier.border(1.dp, colors.privateAccent.copy(alpha = 0.55f), CircleShape) else Modifier)
            .defaultMinSize(minHeight = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EvoIconButton(
            icon,
            if (state.onNewTabPage) "Search" else "Site information: " + state.security.name.lowercase(),
            if (state.onNewTabPage) actions.edit else actions.site,
            tint = tint,
            size = 40.dp,
            iconSize = 17.dp,
        )
        Box(
            Modifier
                .weight(1f)
                .combinedClickable(role = Role.Button, onClick = actions.edit, onLongClick = actions.history)
                .semantics { contentDescription = "Address: " + state.label.ifEmpty { "empty" } }
                .padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                state.label.ifEmpty { if (state.private) "Search privately" else "Search or type URL" },
                style = Evo.type.label,
                color = if (state.label.isEmpty()) colors.textMuted else colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        when {
            state.onNewTabPage -> Spacer(Modifier.width(40.dp))
            state.loading -> EvoIconButton(Glyphs.Close, "Stop loading", actions.stop, size = 40.dp, iconSize = 17.dp)
            else -> EvoIconButton(Glyphs.Reload, "Reload", actions.reload, size = 40.dp, iconSize = 17.dp)
        }
    }
}

@Composable
private fun ShieldButton(state: ToolbarState, actions: ToolbarActions) {
    Box(contentAlignment = Alignment.TopEnd) {
        EvoIconButton(
            if (state.blockingEnabled) Glyphs.Shield else Glyphs.ShieldOff,
            if (state.blockingEnabled) "Protection: ${state.blocked} blocked" else "Protection off for this site",
            actions.site,
            tint = if (state.blocked > 0) Evo.colors.accent else Evo.colors.text,
        )
        if (state.blocked > 0 && state.blockingEnabled) {
            Text(
                if (state.blocked > 99) "99+" else state.blocked.toString(),
                style = Evo.type.overline,
                color = Evo.colors.onAccent,
                modifier = Modifier.padding(top = 4.dp).clip(CircleShape).background(Evo.colors.accent).padding(horizontal = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabsButton(state: ToolbarState, actions: ToolbarActions) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .combinedClickable(role = Role.Button, onClick = actions.tabs, onLongClick = actions.newTab)
            .semantics { contentDescription = "Tabs: ${state.tabCount} open. Long press for a new tab" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .border(1.6.dp, if (state.private) Evo.colors.privateAccent else Evo.colors.text, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (state.tabCount > 99) ":)" else state.tabCount.toString(),
                style = Evo.type.overline,
                color = if (state.private) Evo.colors.privateAccent else Evo.colors.text,
            )
        }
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

@Composable
private fun NavigationButtons(state: ToolbarState, actions: ToolbarActions) {
    EvoIconButton(Glyphs.Back, "Back", actions.back, enabled = state.canGoBack, onLongClick = actions.history)
}

/** Over arbitrary page content the tint keeps a floor, higher when nothing blurs it. */
private fun floatingAlpha(floating: Boolean, backdrop: Backdrop?): Float = when {
    !floating -> 0f
    backdrop != null -> 0.45f
    else -> 0.88f
}

/** The liquid-glass pill. When [floating] over a page, [backdrop] is that page, to blur. */
@Composable
fun PillToolbar(
    state: ToolbarState,
    actions: ToolbarActions,
    modifier: Modifier = Modifier,
    floating: Boolean = false,
    backdrop: Backdrop? = null,
    tint: Color? = null,
) {
    GlassSurface(
        modifier.widthIn(max = 640.dp).fillMaxWidth().toolbarGestures(actions),
        backdrop = backdrop,
        tint = tint ?: Evo.colors.glassTint,
        minAlpha = floatingAlpha(floating, backdrop),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Sides(
                state.handMode,
                start = {
                    NavigationButtons(state, actions)
                    ShieldButton(state, actions)
                },
                middle = { AddressField(state, actions, Modifier.weight(1f), filled = false) },
                end = {
                    TabsButton(state, actions)
                    EvoIconButton(Glyphs.Menu, "Menu", actions.menu)
                },
            )
        }
    }
}

/** What remains of the pill while reading: the site name. */
@Composable
fun CollapsedPill(
    state: ToolbarState,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
    floating: Boolean = false,
    backdrop: Backdrop? = null,
    tint: Color? = null,
) {
    GlassSurface(
        modifier,
        cornerRadius = 16.dp,
        shadow = 8.dp,
        backdrop = backdrop,
        tint = tint ?: Evo.colors.glassTint,
        minAlpha = floatingAlpha(floating, backdrop),
    ) {
        Row(
            Modifier.clickable(role = Role.Button, onClickLabel = "Show toolbar", onClick = onExpand).padding(horizontal = 16.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val (icon, tint) = securityIcon(state)
            EvoIcon(icon, null, tint = tint, size = 12.dp)
            Spacer(Modifier.width(6.dp))
            Text(state.label, style = Evo.type.caption, color = Evo.colors.text, maxLines = 1)
        }
    }
}

/** Edge-to-edge bar for the top/bottom layouts. [color] may carry the page's theme colour. */
@Composable
fun FlatToolbar(state: ToolbarState, actions: ToolbarActions, layout: ToolbarLayout, color: Color, showNavigationRow: Boolean, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(color).toolbarGestures(actions)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val compact = layout == ToolbarLayout.TOP_BAR || layout == ToolbarLayout.BOTTOM_BAR
            Sides(
                state.handMode,
                start = { if (compact) NavigationButtons(state, actions) else Spacer(Modifier.width(8.dp)) },
                middle = { AddressField(state, actions, Modifier.weight(1f)) },
                end = {
                    if (compact) {
                        ShieldButton(state, actions)
                        TabsButton(state, actions)
                        EvoIconButton(Glyphs.Menu, "Menu", actions.menu)
                    } else {
                        Spacer(Modifier.width(8.dp))
                    }
                },
            )
        }
        if (showNavigationRow) NavigationRow(state, actions)
        Spacer(Modifier.height(2.dp))
    }
}

/** Back, forward, new tab, tabs and menu in a full-width row (expanded and split layouts). */
@Composable
fun NavigationRow(state: ToolbarState, actions: ToolbarActions, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        val items: List<@Composable () -> Unit> = listOf(
            { NavigationButtons(state, actions) },
            { EvoIconButton(Glyphs.Forward, "Forward", actions.forward, enabled = state.canGoForward) },
            { EvoIconButton(Glyphs.Plus, "New tab", actions.newTab) },
            { ShieldButton(state, actions) },
            { TabsButton(state, actions) },
            { EvoIconButton(Glyphs.Menu, "Menu", actions.menu) },
        )
        (if (state.handMode == HandMode.RIGHT) items else items.reversed()).forEach { it() }
    }
}
