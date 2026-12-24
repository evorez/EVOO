package `in`.evorez.browser.ui.browser

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.design.Backdrop
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.SegmentedControl
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.tabs.Tab
import `in`.evorez.browser.tabs.TabsState
import `in`.evorez.browser.ui.AppMark
import `in`.evorez.browser.ui.SiteBadge
import kotlin.math.roundToInt

/** Height of the horizontal tab strip, and of the profiles strip above the toolbar. */
internal val TAB_BAR_HEIGHT = 40.dp
internal val PROFILES_STRIP_HEIGHT = 38.dp

private val TAB_PILL_WIDTH = 132.dp
private val TAB_PILL_HEIGHT = 48.dp
private val TAB_BAR_WIDTH = 60.dp

/**
 * The profiles section: the two identities side by side, Personal and Stealth,
 * with their tab counts. It rides directly above the toolbar and follows the
 * toolbar's glass (material, transparency, shadow) like every other pane, and
 * it goes away when the toolbar shrinks or a sheet takes the toolbar's place.
 */
@Composable
internal fun ProfilesStrip(tabs: TabsState, haptics: Boolean, backdrop: Backdrop?, onMode: (Boolean) -> Unit) {
    GlassSurface(cornerRadius = 19.dp, backdrop = backdrop) {
        SegmentedControl(
            listOf(
                false to "Personal · ${tabs.normalTabs.size}",
                true to "Stealth · ${tabs.privateTabs.size}",
            ),
            tabs.privateMode, onMode,
            Modifier.padding(4.dp).widthIn(max = 300.dp),
            height = PROFILES_STRIP_HEIGHT - 8.dp,
            track = androidx.compose.ui.graphics.Color.Transparent,
            pane = Evo.colors.fill,
            haptics = haptics,
        )
    }
}

/**
 * The tab bar: every tab as a glass pill, in the current profile first and the
 * other profile's tabs after them (badged, tap to step across and use them).
 * Long-press a pill of the current profile and drag sideways (or up/down on a
 * vertical bar) to reorder it; the move lands on release. Pills are glass like
 * the toolbar — same transparency, shadow and solid/Ghost behaviour — and the
 * bar comes and goes with the toolbar.
 */
@Composable
internal fun TabBar(
    tabs: TabsState,
    vertical: Boolean,
    haptics: Boolean,
    backdrop: Backdrop?,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    onMove: (String, Int) -> Unit,
    onNewTab: () -> Unit,
) {
    val density = LocalDensity.current
    val stepPx = with(density) { (if (vertical) TAB_PILL_HEIGHT else TAB_PILL_WIDTH).toPx() }
    val haptic = LocalHapticFeedback.current
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val ordered = tabs.tabsOf(tabs.privateMode) + tabs.tabsOf(!tabs.privateMode)

    @Composable
    fun pill(tab: Tab) = TabPill(
        tab = tab,
        vertical = vertical,
        selected = tab.id == tabs.selectedId,
        currentProfile = tab.isPrivate == tabs.privateMode,
        dragging = draggingId == tab.id,
        dragOffset = if (draggingId == tab.id) dragOffset else 0f,
        backdrop = backdrop,
        onSelect = { onSelect(tab.id) },
        onClose = { onClose(tab.id) },
        onDragStart = {
            draggingId = tab.id
            dragOffset = 0f
            if (haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        },
        onDragBy = { dragOffset += it },
        onDragEnd = {
            val modeTabs = tabs.tabsOf(tab.isPrivate)
            val index = modeTabs.indexOfFirst { it.id == tab.id }
            val target = (index + (dragOffset / stepPx).roundToInt())
                .coerceIn(0, modeTabs.lastIndex.coerceAtLeast(0))
            draggingId = null
            dragOffset = 0f
            if (index >= 0 && target != index) onMove(tab.id, target)
        },
        onDragCancel = {
            draggingId = null
            dragOffset = 0f
        },
    )

    if (vertical) {
        LazyColumn(
            Modifier.width(TAB_BAR_WIDTH).wrapContentHeight(),
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(ordered, key = { it.id }) { tab -> pill(tab) }
            item { NewTabPill(vertical = true, backdrop = backdrop, onNewTab = onNewTab) }
        }
    } else {
        LazyRow(
            Modifier.fillMaxWidth().height(TAB_BAR_HEIGHT),
            contentPadding = PaddingValues(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(ordered, key = { it.id }) { tab -> pill(tab) }
            item { NewTabPill(vertical = false, backdrop = backdrop, onNewTab = onNewTab) }
        }
    }
}

/** One tab as a glass pill; long-press and drag reorders it within its profile. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabPill(
    tab: Tab,
    vertical: Boolean,
    selected: Boolean,
    currentProfile: Boolean,
    dragging: Boolean,
    dragOffset: Float,
    backdrop: Backdrop?,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onDragStart: () -> Unit,
    onDragBy: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val colors = Evo.colors
    val title = UrlDisplay.titleOr(tab.title, tab.url)
        .ifBlank { if (UrlDisplay.isNewTab(tab.url)) "New tab" else tab.url }
    val ring = if (selected) (if (tab.isPrivate) colors.privateAccent else colors.accent) else null
    GlassSurface(
        modifier = Modifier
            .graphicsLayer {
                if (dragging) {
                    translationX = if (vertical) 0f else dragOffset
                    translationY = if (vertical) dragOffset else 0f
                }
            }
            .then(if (ring != null) Modifier.border(1.5.dp, ring, RoundedCornerShape(20.dp)) else Modifier)
            .pointerInput(tab.id, currentProfile) {
                // Only the current profile's pills reorder; the other profile's
                // pills are there to step across and use, not to rearrange.
                if (currentProfile) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { onDragStart() },
                        onDrag = { change, amount ->
                            onDragBy(if (vertical) amount.y else amount.x)
                            change.consume()
                        },
                        onDragEnd = onDragEnd,
                        onDragCancel = onDragCancel,
                    )
                }
            }
            .combinedClickable(role = Role.Button, onClick = onSelect)
            .semantics {
                contentDescription = "Tab: $title"
                this.selected = selected
            },
        cornerRadius = 20.dp,
        backdrop = backdrop,
    ) {
        if (vertical) {
            Box(
                Modifier.width(TAB_BAR_WIDTH - 4.dp).height(TAB_PILL_HEIGHT),
                contentAlignment = Alignment.Center,
            ) {
                TabBadge(tab, 24.dp)
                if (tab.isPrivate) {
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 4.dp)
                            .size(7.dp).clip(CircleShape).background(colors.privateAccent),
                    )
                }
            }
        } else {
            Row(
                Modifier.width(TAB_PILL_WIDTH).height(TAB_BAR_HEIGHT).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (tab.isPrivate) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(colors.privateAccent))
                    Spacer(Modifier.width(6.dp))
                }
                TabBadge(tab, 18.dp)
                Spacer(Modifier.width(7.dp))
                Text(
                    title,
                    style = Evo.type.caption,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!vertical) {
                    Box(
                        Modifier.size(22.dp).clip(CircleShape)
                            .combinedClickable(role = Role.Button, onClick = onClose)
                            .semantics { contentDescription = "Close tab: $title" },
                        contentAlignment = Alignment.Center,
                    ) {
                        EvoIcon(Glyphs.Close, null, tint = colors.textMuted, size = 12.dp)
                    }
                }
            }
        }
    }
}

/** A tab's face: the app mark on the start page, the site's badge on a page. */
@Composable
private fun TabBadge(tab: Tab, size: Dp) {
    if (UrlDisplay.isNewTab(tab.url)) AppMark(size) else SiteBadge(tab.url, tab.title, size = size)
}

/** The pill at the strip's end that opens a tab in the current profile. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NewTabPill(vertical: Boolean, backdrop: Backdrop?, onNewTab: () -> Unit) {
    GlassSurface(
        modifier = Modifier
            .combinedClickable(role = Role.Button, onClick = onNewTab)
            .semantics { contentDescription = "New tab" },
        cornerRadius = 20.dp,
        backdrop = backdrop,
    ) {
        Box(
            Modifier
                .then(if (vertical) Modifier.width(TAB_BAR_WIDTH - 4.dp).height(TAB_PILL_HEIGHT)
                      else Modifier.width(44.dp).height(TAB_BAR_HEIGHT)),
            contentAlignment = Alignment.Center,
        ) {
            EvoIcon(Glyphs.Plus, null, tint = Evo.colors.text, size = 18.dp)
        }
    }
}
