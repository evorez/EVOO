package `in`.evorez.browser.ui.tabs

import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import `in`.evorez.browser.design.Chip
import kotlin.math.roundToInt
import androidx.compose.ui.unit.DpSize
import android.graphics.Bitmap
import androidx.compose.animation.core.animate
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.design.BarButton
import `in`.evorez.browser.design.ButtonEmphasis
import `in`.evorez.browser.design.EmptyState
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoButton
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.GroupedItem
import `in`.evorez.browser.design.LEADING_INSET
import `in`.evorez.browser.design.LEADING_SIZE
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.design.SegmentedControl
import `in`.evorez.browser.design.backdropSource
import `in`.evorez.browser.design.rememberBackdrop
import `in`.evorez.browser.model.HomeBackdrop
import `in`.evorez.browser.model.TabOverviewStyle
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.model.ProfileInfo
import `in`.evorez.browser.tabs.SplitPaneId
import `in`.evorez.browser.tabs.Tab
import `in`.evorez.browser.tabs.TabGroup
import `in`.evorez.browser.tabs.TabsState
import `in`.evorez.browser.ui.AppMark
import `in`.evorez.browser.ui.SiteBadge
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.browser.homeBackdrop
import `in`.evorez.browser.ui.copyText
import `in`.evorez.browser.ui.formatRelative
import `in`.evorez.browser.ui.settingsState
import `in`.evorez.browser.ui.shareText
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import `in`.evorez.browser.browser.UiMessage

private val GroupColors = listOf(Color(0xFF4F7DF3), Color(0xFF9B6BE8), Color(0xFFE05C6E), Color(0xFF2FAE7A), Color(0xFFD59A2A), Color(0xFF2BA7B8), Color(0xFFE07A3F), Color(0xFF7C8494))

private val GroupColorNames = listOf("Blue", "Violet", "Red", "Green", "Amber", "Teal", "Orange", "Grey")

private val BAR_HEIGHT = 50.dp

/** The bar lies over pictures of pages, which would show through the words on it. */
private const val BAR_FILL = 0.6f

internal sealed interface Entry {
    data class Header(val group: TabGroup, val count: Int) : Entry
    data class Item(val tab: Tab) : Entry
}

/**
 * One header per group, before its first tab. The reducer keeps groups
 * contiguous, but this also guards with an emitted-set: a split group (from
 * any present or future path, or restored legacy state) must still emit a
 * single header — two headers shared one Lazy key and crashed the overview.
 */
internal fun entries(tabs: List<Tab>, state: TabsState, honorCollapse: Boolean = true): List<Entry> = buildList {
    val emitted = mutableSetOf<String>()
    for (tab in tabs) {
        val group = state.groups.firstOrNull { it.id == tab.groupId }
        if (group != null && emitted.add(group.id)) {
            add(Entry.Header(group, tabs.count { it.groupId == group.id }))
        }
        // FIX-06: a collapsed group contributes only its header (the count in
        // it stays accurate). Search passes honorCollapse = false so matches
        // inside collapsed groups still show.
        if (group == null || !honorCollapse || !group.collapsed) add(Entry.Item(tab))
    }
}

/**
 * Block ordinal of [groupId]'s header within [entries]: one block per group
 * header and per ungrouped item (FIX-06 group reorder, dialog moves).
 * Returns -1 when the header is absent.
 */
internal fun groupBlockIndex(entries: List<Entry>, groupId: String): Int {
    var block = -1
    for (entry in entries) {
        when (entry) {
            is Entry.Header -> {
                block++
                if (entry.group.id == groupId) return block
            }
            is Entry.Item -> if (entry.tab.groupId == null) block++
        }
    }
    return -1
}

/**
 * Post-removal block index for dropping [draggedGroupId]'s block at
 * [dropEntryIndex] (FIX-06 header drag): counts block starts before the drop
 * entry, excluding the dragged group's own header.
 */
internal fun groupBlockTarget(entries: List<Entry>, dropEntryIndex: Int, draggedGroupId: String): Int {
    var blocks = 0
    for (i in 0 until dropEntryIndex.coerceIn(0, entries.size)) {
        when (val entry = entries[i]) {
            is Entry.Header -> if (entry.group.id != draggedGroupId) blocks++
            is Entry.Item -> if (entry.tab.groupId == null) blocks++
        }
    }
    return blocks
}

/** Chip key for the Private segment of the profile selector (drop target). */
private const val PRIVATE_CHIP_KEY = "\u0001private"

/**
 * Live state of a tab drag in the overview: long-press a tab (LIST/GRID),
 * drag to reorder, or drop it on a profile chip below to move it there.
 * Created once per overview and shared by every item's drag modifier.
 */
private class TabDragHolder {
    var draggedId by mutableStateOf<String?>(null)
    var totalDrag by mutableStateOf(Offset.Zero)
    var startLocal by mutableStateOf(Offset.Zero)
    var startRoot by mutableStateOf(Offset.Zero)
    var startRect by mutableStateOf<Rect?>(null)
    var hoveredChip by mutableStateOf<String?>(null)
    /** Screen-space bounds of each profile chip, recorded while composed. */
    val chipBounds = mutableStateMapOf<String, Rect>()
    // FIX-06 group drag + tab-drag group highlight.
    var draggedGroupId by mutableStateOf<String?>(null)
    var groupTotalDrag by mutableStateOf(Offset.Zero)
    var groupStartLocal by mutableStateOf(Offset.Zero)
    var groupStartRoot by mutableStateOf(Offset.Zero)
    var groupStartRect by mutableStateOf<Rect?>(null)
    var hoveredGroupId by mutableStateOf<String?>(null)
    /** Root-space bounds of each group header, recorded while composed. */
    val headerRects = mutableStateMapOf<String, Rect>()
}

/**
 * Long-press drag for one tab item. The caller translates the dragged item
 * by [TabDragHolder.totalDrag] and supplies screen-space rects of the other
 * visible tabs plus a reading-order predicate, so LIST (1-D) and GRID (2-D)
 * share this detector. A long-press released without moving opens the tab
 * actions instead (callers disable their own long-click while this is on).
 * Cancelling the gesture never commits a reorder or a profile move.
 */
@Composable
private fun Modifier.tabDragOrder(
    tabId: String,
    holder: TabDragHolder,
    enabled: Boolean,
    rectsProvider: () -> List<Rect>,
    draggedRectProvider: () -> Rect?,
    before: (Rect, Offset) -> Boolean,
    autoScroll: (Offset) -> Unit,
    onReorder: (targetAmongOthers: Int) -> Unit,
    onDropChip: (chip: String) -> Unit,
    onLongPressOnly: () -> Unit,
): Modifier {
    val haptics = LocalHapticFeedback.current
    var itemRoot by remember(tabId) { mutableStateOf(Offset.Zero) }
    val rectsNow by rememberUpdatedState(rectsProvider)
    val draggedRectNow by rememberUpdatedState(draggedRectProvider)
    val beforeNow by rememberUpdatedState(before)
    val autoScrollNow by rememberUpdatedState(autoScroll)
    val reorderNow by rememberUpdatedState(onReorder)
    val dropNow by rememberUpdatedState(onDropChip)
    val longPressNow by rememberUpdatedState(onLongPressOnly)
    if (!enabled) return this
    return this
        .onGloballyPositioned { itemRoot = it.positionInRoot() }
        .pointerInput(tabId) {
            // EVO4-29: detectDragGesturesAfterLongPress never calls onDragEnd
            // for a long-press released without crossing touch slop, so a
            // stationary hold opened nothing at all. This detector owns the
            // lifecycle: nothing is consumed (tap and scroll stay live)
            // until the long-press timeout elapses with the finger still
            // down inside touch slop; from there it is a drag, and
            // releasing inside slop opens the actions.
            awaitPointerEventScope {
                while (true) {
                    val down = awaitPointerEvent(PointerEventPass.Initial)
                        .changes.firstOrNull { it.changedToDownIgnoreConsumed() } ?: continue
                    val pointerId = down.id
                    val pressStartNs = System.nanoTime()
                    var previous = down.position
                    var total = Offset.Zero
                    var longPressed = false
                    var finished = false
                    while (!finished) {
                        val event = if (longPressed) {
                            awaitPointerEvent(PointerEventPass.Initial)
                        } else {
                            // Deadline measured with System.nanoTime on
                            // both sides: event timestamps run on a
                            // different clock under synthetic input, and a
                            // zero-length withTimeoutOrNull keeps returning
                            // buffered move events without suspending, so
                            // the long-press would never fire. Past the
                            // deadline it fires outright instead.
                            val remaining = viewConfiguration.longPressTimeoutMillis -
                                (System.nanoTime() - pressStartNs) / 1_000_000L
                            if (remaining <= 0L) null
                            else withTimeoutOrNull(remaining) { awaitPointerEvent(PointerEventPass.Initial) }
                        }
                        if (event == null) {
                            longPressed = true
                            holder.draggedId = tabId
                            holder.totalDrag = Offset.Zero
                            holder.startLocal = down.position
                            holder.startRoot = itemRoot
                            holder.startRect = draggedRectNow()
                            holder.hoveredChip = null
                            holder.hoveredGroupId = null
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            continue
                        }
                        val tracked = event.changes.firstOrNull { it.id == pointerId }
                        if (event.changes.any { it.id != pointerId && it.changedToDownIgnoreConsumed() }) {
                            if (longPressed) {
                                holder.draggedId = null
                                holder.totalDrag = Offset.Zero
                                holder.hoveredChip = null
                                holder.hoveredGroupId = null
                            }
                            finished = true
                            break
                        }
                        val change = tracked ?: continue
                        when {
                            change.changedToUpIgnoreConsumed() -> {
                                if (longPressed) {
                                    val chip = holder.hoveredChip
                                    val start = holder.startRect
                                    holder.draggedId = null
                                    holder.totalDrag = Offset.Zero
                                    holder.hoveredChip = null
                                    holder.hoveredGroupId = null
                                    when {
                                        chip != null -> dropNow(chip)
                                        total.getDistance() < viewConfiguration.touchSlop -> longPressNow()
                                        start != null -> {
                                            val center = start.center + total
                                            reorderNow(rectsNow().count { beforeNow(it, center) })
                                        }
                                    }
                                }
                                finished = true
                            }
                            !change.pressed -> { // canceled (clean up handled above)
                                if (longPressed) {
                                    holder.draggedId = null
                                    holder.totalDrag = Offset.Zero
                                    holder.hoveredChip = null
                                    holder.hoveredGroupId = null
                                }
                                finished = true
                            }
                            else -> {
                                val delta = change.position - previous
                                previous = change.position
                                if (!longPressed) {
                                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                        finished = true
                                    }
                                } else {
                                    change.consume()
                                    total += delta
                                    holder.totalDrag = total
                                    val pointerRoot = holder.startRoot + holder.startLocal + total
                                    val chip = holder.chipBounds.entries.firstOrNull { (_, bounds) -> pointerRoot in bounds }?.key
                                    if (chip != holder.hoveredChip) {
                                        holder.hoveredChip = chip
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    val group = holder.headerRects.entries.firstOrNull { (_, bounds) -> pointerRoot in bounds }?.key
                                    if (group != holder.hoveredGroupId) {
                                        holder.hoveredGroupId = group
                                        if (group != null) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    autoScrollNow(pointerRoot)
                                }
                            }
                        }
                    }
                }
            }
        }
}

/**
 * Long-press drag for one group header (FIX-06 group reorder, LIST): drag the
 * header up/down, drop it and the whole block moves. A long-press released
 * without moving opens the group editor (same contract as tab drag). The
 * caller supplies the entry index under the drop centre via
 * [dropEntryIndexProvider], computed from the same layout info the tab drag
 * uses, so both gestures share one coordinate system.
 */
@Composable
private fun Modifier.groupDragOrder(
    groupId: String,
    holder: TabDragHolder,
    enabled: Boolean,
    draggedRectProvider: () -> Rect?,
    dropEntryIndexProvider: (Offset) -> Int,
    autoScroll: (Offset) -> Unit,
    onMoveGroup: (dropEntryIndex: Int) -> Unit,
    onLongPressOnly: () -> Unit,
): Modifier {
    val haptics = LocalHapticFeedback.current
    var itemRoot by remember(groupId) { mutableStateOf(Offset.Zero) }
    val draggedRectNow by rememberUpdatedState(draggedRectProvider)
    val dropIndexNow by rememberUpdatedState(dropEntryIndexProvider)
    val autoScrollNow by rememberUpdatedState(autoScroll)
    val moveNow by rememberUpdatedState(onMoveGroup)
    val longPressNow by rememberUpdatedState(onLongPressOnly)
    if (!enabled) return this
    return this
        .onGloballyPositioned { itemRoot = it.positionInRoot() }
        .pointerInput(groupId) {
            // EVO4-29: same lifecycle as tabDragOrder (see there) — a
            // stationary long-press opens the group editor on release.
            awaitPointerEventScope {
                while (true) {
                    val down = awaitPointerEvent(PointerEventPass.Initial)
                        .changes.firstOrNull { it.changedToDownIgnoreConsumed() } ?: continue
                    val pointerId = down.id
                    val pressStartNs = System.nanoTime()
                    var previous = down.position
                    var total = Offset.Zero
                    var longPressed = false
                    var finished = false
                    while (!finished) {
                        val event = if (longPressed) {
                            awaitPointerEvent(PointerEventPass.Initial)
                        } else {
                            // Deadline measured with System.nanoTime on
                            // both sides: event timestamps run on a
                            // different clock under synthetic input, and a
                            // zero-length withTimeoutOrNull keeps returning
                            // buffered move events without suspending, so
                            // the long-press would never fire. Past the
                            // deadline it fires outright instead.
                            val remaining = viewConfiguration.longPressTimeoutMillis -
                                (System.nanoTime() - pressStartNs) / 1_000_000L
                            if (remaining <= 0L) null
                            else withTimeoutOrNull(remaining) { awaitPointerEvent(PointerEventPass.Initial) }
                        }
                        if (event == null) {
                            longPressed = true
                            holder.draggedGroupId = groupId
                            holder.groupTotalDrag = Offset.Zero
                            holder.groupStartLocal = down.position
                            holder.groupStartRoot = itemRoot
                            holder.groupStartRect = draggedRectNow()
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            continue
                        }
                        val tracked = event.changes.firstOrNull { it.id == pointerId }
                        if (event.changes.any { it.id != pointerId && it.changedToDownIgnoreConsumed() }) {
                            if (longPressed) {
                                holder.draggedGroupId = null
                                holder.groupTotalDrag = Offset.Zero
                            }
                            finished = true
                            break
                        }
                        val change = tracked ?: continue
                        when {
                            change.changedToUpIgnoreConsumed() -> {
                                if (longPressed) {
                                    val start = holder.groupStartRect
                                    holder.draggedGroupId = null
                                    holder.groupTotalDrag = Offset.Zero
                                    when {
                                        total.getDistance() < viewConfiguration.touchSlop -> longPressNow()
                                        start != null -> moveNow(dropIndexNow(start.center + total))
                                    }
                                }
                                finished = true
                            }
                            !change.pressed -> { // canceled (clean up handled above)
                                if (longPressed) {
                                    holder.draggedGroupId = null
                                    holder.groupTotalDrag = Offset.Zero
                                }
                                finished = true
                            }
                            else -> {
                                val delta = change.position - previous
                                previous = change.position
                                if (!longPressed) {
                                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                        finished = true
                                    }
                                } else {
                                    change.consume()
                                    total += delta
                                    holder.groupTotalDrag = total
                                    autoScrollNow(holder.groupStartRoot + holder.groupStartLocal + total)
                                }
                            }
                        }
                    }
                }
            }
        }
}

@Composable
fun TabOverview(forPane: String? = null) {
    val scope = app
    val vm = scope.vm
    val settings = settingsState()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var actionsFor by remember { mutableStateOf<String?>(null) }
    // EVO2-29 Select Tabs: multi-select with bulk actions.
    var selecting by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf(emptySet<String>()) }
    var selectSheet by remember { mutableStateOf<String?>(null) }
    fun exitSelection() {
        selecting = false
        selection = emptySet()
    }
    fun toggleSelection(id: String) {
        selection = if (id in selection) selection - id else selection + id
    }
    var overflow by remember { mutableStateOf(false) }
    var recentlyClosed by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<TabGroup?>(null) }

    val visible = tabs.visibleTabs.filter {
        query.isBlank() || it.title.contains(query.trim(), true) || it.url.contains(query.trim(), true)
    }

    fun open(tab: Tab) {
        if (selecting) {
            toggleSelection(tab.id)
            return
        }
        // Picking a tab for a split pane fills that pane; the browser stays split.
        val pane = forPane?.let { runCatching { SplitPaneId.valueOf(it) }.getOrNull() }
        if (pane != null && vm.splitState != null) {
            vm.setSplitTab(pane, tab.id)
        } else {
            vm.select(tab.id)
        }
        scope.nav.back()
    }

    fun close(tab: Tab) = vm.closeTab(tab.id)

    // Drag & drop: long-press a tab in LIST/GRID to reorder it, or drop it
    // on a profile chip below to move it to that profile. Disabled while
    // picking a tab for a split pane and while the search filter is active
    // (the visible list is then a filtered subset, so positions mislead).
    val dragHolder = remember { TabDragHolder() }
    val dragEnabled = forPane == null && query.isBlank() && !selecting
    // Profile switching is disabled while split view is on (and in the pane
    // tab picker): each pane keeps the profile it was opened with, and no
    // chip tap can disturb the split panes.
    val profileLocked = forPane != null || tabs.split != null
    val listRoot = remember { mutableStateOf(Offset.Zero) }
    val contentRoot = remember { mutableStateOf(Offset.Zero) }
    val gridRoot = remember { mutableStateOf(Offset.Zero) }

    /**
     * Commits a tab drag drop (FIX-06): [targetAmongOthers] counts the shown
     * (expanded) tabs before the drop point. The tab also takes the group of
     * the tab below the drop point (or above it at the very end), so dragging
     * across groups joins the new group and dragging out to ungrouped tabs
     * ungroups — atomically, via [TabReducer.place]. Dropping back between
     * the same neighbours is a no-op and keeps the current group.
     */
    fun commitReorder(tabId: String, targetAmongOthers: Int) {
        val tabNow = tabs.tab(tabId) ?: return
        val shown = entries(visible, tabs, honorCollapse = query.isBlank())
            .filterIsInstance<Entry.Item>().map { it.tab }
        val currentAt = shown.indexOfFirst { it.id == tabId }
        val others = shown.filter { it.id != tabId }
        val next = others.getOrNull(targetAmongOthers)
        val prev = others.getOrNull(targetAmongOthers - 1)
        if (currentAt >= 0 && next?.id == shown.getOrNull(currentAt + 1)?.id &&
            prev?.id == shown.getOrNull(currentAt - 1)?.id
        ) return
        vm.placeTab(tabId, beforeId = next?.id, groupId = next?.groupId ?: prev?.groupId)
    }

    /** Commits a group-header drag (FIX-06): [dropEntryIndex] is in entries coordinates. */
    fun commitGroupDrag(groupId: String, dropEntryIndex: Int) {
        val current = entries(visible, tabs, honorCollapse = query.isBlank())
        val target = groupBlockTarget(current, dropEntryIndex, groupId)
        if (target != groupBlockIndex(current, groupId)) vm.moveGroup(groupId, target)
    }

    /** Dialog move earlier/later (FIX-06): block index ±1 (post-removal semantics). */
    fun moveGroupBy(groupId: String, delta: Int) {
        val current = entries(visible, tabs, honorCollapse = query.isBlank())
        val index = groupBlockIndex(current, groupId)
        if (index >= 0) vm.moveGroup(groupId, index + delta)
    }

    /** Commits a drop on a profile chip (or the Private segment). */
    fun dropOnChip(tabId: String, chip: String) {
        val tabNow = tabs.tab(tabId) ?: return
        if (chip == PRIVATE_CHIP_KEY) {
            // Nothing crosses into or out of Private browsing by dropping:
            // a private tab gets the standard refusal, a normal tab a clear no.
            if (tabNow.isPrivate) vm.openInProfile(tabId, "")
            else vm.message = UiMessage("Tabs can't move into Private browsing")
            return
        }
        val name = settings.profiles.firstOrNull { it.id == chip }?.name
        if (vm.openInProfile(tabId, chip) && name != null) {
            vm.message = UiMessage("Moved to $name")
        }
    }

    fun newTab() {
        vm.newTab(private = tabs.privateMode)
        scope.nav.back()
    }

    val background = rememberBackdrop()
    // The last row of tabs can be scrolled clear of the bar that floats over them.
    val below = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + BAR_HEIGHT + 32.dp
    Box(Modifier.fillMaxSize().background(Evo.colors.background)) {
        Column(Modifier.fillMaxSize().backdropSource(background).background(Evo.colors.background).statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                EvoTextField(query, { query = it }, "Search tabs", Modifier.weight(1f), glyph = Glyphs.Search)
                Spacer(Modifier.width(10.dp))
                BarButton(Glyphs.More, "Tab options", { overflow = true })
            }
            if (selecting) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (selection.isEmpty()) "Tap tabs to select" else "${selection.size} selected",
                        style = Evo.type.body, color = Evo.colors.text, modifier = Modifier.weight(1f),
                    )
                    Text(
                        "Select all", style = Evo.type.label, color = Evo.colors.accent,
                        modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) {
                            selection = visible.map { it.id }.toSet()
                        }.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                    Text(
                        "Done", style = Evo.type.label, color = Evo.colors.accent,
                        modifier = Modifier.clip(CircleShape).clickable(role = Role.Button) { exitSelection() }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
            Box(
                Modifier.weight(1f).fillMaxWidth()
                    .onGloballyPositioned { contentRoot.value = it.positionInRoot() },
            ) {
                // EVO2-29: while dragging, a ghost copy of the card floats at
                // root level following the finger. The LazyGrid/List cell
                // itself stays (invisible) so the gesture target never leaves
                // composition when auto-scroll recycles cells — the thumbnail
                // used to vanish partway down the screen for exactly that reason.
                val dragTab = dragHolder.draggedId?.let { id -> visible.firstOrNull { it.id == id } }
                val dragStart = dragHolder.startRect
                if (dragTab != null && dragStart != null) {
                    val density = LocalDensity.current
                    val origin = dragStart.topLeft - contentRoot.value + dragHolder.totalDrag
                    Box(
                        Modifier
                            .offset { IntOffset(origin.x.roundToInt(), origin.y.roundToInt()) }
                            .size(with(density) { DpSize(dragStart.width.toDp(), dragStart.height.toDp()) })
                            .graphicsLayer {
                                scaleX = 1.04f
                                scaleY = 1.04f
                                shadowElevation = 14.dp.toPx()
                            }
                            .zIndex(10f),
                    ) {
                        TabCard(
                            dragTab, dragTab.id == tabs.selectedId, vm.thumbnails[dragTab.id],
                            groupColor(tabs, dragTab),
                            onOpen = {}, onClose = {}, onActions = {},
                            swipeEnabled = false, actionsOnLongClick = false,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                if (visible.isEmpty()) {
                    val activeProfileName = settings.profiles.firstOrNull { it.id == tabs.activeProfileId }?.name
                    EmptyState(
                        if (tabs.privateMode) Glyphs.Private else Glyphs.TabSquare,
                        if (query.isNotBlank()) "No matching tabs"
                        else if (tabs.privateMode) "No private tabs"
                        else if (activeProfileName != null) "No tabs in $activeProfileName" else "No tabs",
                        if (query.isNotBlank()) "Try another search." else if (tabs.privateMode) "What you do in private tabs isn't kept." else "Open one with the plus button.",
                        Modifier.align(Alignment.Center).padding(bottom = below),
                    )
                } else {
                    val list = entries(visible, tabs, honorCollapse = query.isBlank())
                    when (settings.tabOverviewStyle) {
                        TabOverviewStyle.GRID -> {
                            val selectedIndex = list.indexOfFirst { it is Entry.Item && it.tab.id == tabs.selectedId }
                            val grid = rememberLazyGridState(initialFirstVisibleItemIndex = (selectedIndex - 2).coerceAtLeast(0))
                            LazyVerticalGrid(
                                modifier = Modifier.onGloballyPositioned { gridRoot.value = it.positionInRoot() },
                                columns = GridCells.Adaptive(160.dp),
                                state = grid,
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = below),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                // The list overload, not size-plus-index into a captured list:
                                // a tab added from this very screen (the + below) changes the
                                // list while the grid is still composed on its way out, and
                                // count, keys and spans must all come from one snapshot.
                                items(
                                    list,
                                    key = { entry -> if (entry is Entry.Header) "g" + entry.group.id else (entry as Entry.Item).tab.id },
                                    span = { entry -> if (entry is Entry.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                                ) { entry ->
                                    when (entry) {
                                        is Entry.Header -> GroupHeader(
                                            entry,
                                            modifier = Modifier.animateItem().onGloballyPositioned { coords ->
                                                dragHolder.headerRects[entry.group.id] = Rect(
                                                    coords.positionInRoot(),
                                                    Size(coords.size.width.toFloat(), coords.size.height.toFloat()),
                                                )
                                            },
                                            highlighted = dragHolder.hoveredGroupId == entry.group.id,
                                            onToggleCollapse = { vm.setGroupCollapsed(entry.group.id, !entry.group.collapsed) },
                                        ) { editingGroup = entry.group }
                                        is Entry.Item -> {
                                            val dragging = dragHolder.draggedId == entry.tab.id
                                            TabCard(
                                                entry.tab, entry.tab.id == tabs.selectedId, vm.thumbnails[entry.tab.id],
                                                groupColor(tabs, entry.tab),
                                                checked = selecting && entry.tab.id in selection,
                                                onOpen = { open(entry.tab) }, onClose = { close(entry.tab) },
                                                onActions = { if (selecting) toggleSelection(entry.tab.id) else actionsFor = entry.tab.id },
                                                swipeEnabled = !dragging,
                                                actionsOnLongClick = !dragEnabled,
                                                swipeVertically = false,
                                                modifier = Modifier.animateItem()
                                                    .zIndex(if (dragging) 1f else 0f)
                                                    .graphicsLayer {
                                                        // EVO2-29: the cell stays put (and keeps
                                                        // the gesture); a ghost copy rides at root
                                                        // level so the thumbnail never clips away.
                                                        if (dragging) alpha = 0f
                                                    }
                                                    .tabDragOrder(
                                                        tabId = entry.tab.id,
                                                        holder = dragHolder,
                                                        enabled = dragEnabled,
                                                        rectsProvider = {
                                                            val ids = visible.mapTo(HashSet()) { it.id }
                                                            val root = gridRoot.value
                                                            grid.layoutInfo.visibleItemsInfo
                                                                .filter { it.key in ids && it.key != entry.tab.id }
                                                                .map {
                                                                    Rect(
                                                                        Offset(root.x + it.offset.x, root.y + it.offset.y),
                                                                        Size(it.size.width.toFloat(), it.size.height.toFloat()),
                                                                    )
                                                                }
                                                        },
                                                        draggedRectProvider = {
                                                            val root = gridRoot.value
                                                            grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == entry.tab.id }?.let {
                                                                Rect(
                                                                    Offset(root.x + it.offset.x, root.y + it.offset.y),
                                                                    Size(it.size.width.toFloat(), it.size.height.toFloat()),
                                                                )
                                                            }
                                                        },
                                                        before = { r, c ->
                                                            r.center.y < c.y - r.height / 2f ||
                                                                (abs(r.center.y - c.y) <= r.height / 2f && r.center.x < c.x)
                                                        },
                                                        autoScroll = { pointer ->
                                                            val info = grid.layoutInfo
                                                            val top = gridRoot.value.y + info.viewportStartOffset
                                                            val bottom = gridRoot.value.y + info.viewportEndOffset
                                                            when {
                                                                pointer.y < top + 90f -> scope.container.scope.launch {
                                                                    val first = grid.layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: return@launch
                                                                    if (first > 0) grid.scrollToItem(first - 1)
                                                                }
                                                                pointer.y > bottom - 90f -> scope.container.scope.launch {
                                                                    val items = grid.layoutInfo
                                                                    val last = items.visibleItemsInfo.lastOrNull()?.index ?: return@launch
                                                                    if (last < items.totalItemsCount - 1) grid.scrollToItem(last + 1)
                                                                }
                                                            }
                                                        },
                                                        onReorder = { commitReorder(entry.tab.id, it) },
                                                        onDropChip = { dropOnChip(entry.tab.id, it) },
                                                        onLongPressOnly = { actionsFor = entry.tab.id },
                                                    ),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        TabOverviewStyle.LIST -> {
                            val state = rememberLazyListState()
                            LazyColumn(
                                modifier = Modifier.onGloballyPositioned { listRoot.value = it.positionInRoot() },
                                state = state, contentPadding = PaddingValues(top = 8.dp, bottom = below),
                            ) {
                                itemsIndexed(list, key = { _, entry -> if (entry is Entry.Header) "g" + entry.group.id else (entry as Entry.Item).tab.id }) { i, entry ->
                                    when (entry) {
                                        is Entry.Header -> {
                                            val draggingGroup = dragHolder.draggedGroupId == entry.group.id
                                            GroupHeader(
                                                entry,
                                                modifier = Modifier.animateItem()
                                                    .padding(horizontal = 16.dp).padding(top = 8.dp)
                                                    .onGloballyPositioned { coords ->
                                                        dragHolder.headerRects[entry.group.id] = Rect(
                                                            coords.positionInRoot(),
                                                            Size(coords.size.width.toFloat(), coords.size.height.toFloat()),
                                                        )
                                                    }
                                                    .zIndex(if (draggingGroup) 1f else 0f)
                                                    .graphicsLayer { if (draggingGroup) translationY = dragHolder.groupTotalDrag.y }
                                                    .groupDragOrder(
                                                        groupId = entry.group.id,
                                                        holder = dragHolder,
                                                        enabled = dragEnabled,
                                                        draggedRectProvider = {
                                                            val root = listRoot.value
                                                            state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "g" + entry.group.id }?.let {
                                                                Rect(Offset(root.x, root.y + it.offset), Size(1f, it.size.toFloat()))
                                                            }
                                                        },
                                                        dropEntryIndexProvider = { center ->
                                                            val info = state.layoutInfo
                                                            val items = info.visibleItemsInfo
                                                            val rootY = listRoot.value.y
                                                            items.firstOrNull {
                                                                val top = rootY + it.offset
                                                                center.y >= top && center.y < top + it.size
                                                            }?.index
                                                                ?: if (items.isEmpty()) 0
                                                                else if (center.y < rootY + items.first().offset) items.first().index
                                                                else items.last().index + 1
                                                        },
                                                        autoScroll = { pointer ->
                                                            val info = state.layoutInfo
                                                            val top = listRoot.value.y + info.viewportStartOffset
                                                            val bottom = listRoot.value.y + info.viewportEndOffset
                                                            when {
                                                                pointer.y < top + 90f -> scope.container.scope.launch {
                                                                    val first = state.layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: return@launch
                                                                    if (first > 0) state.scrollToItem(first - 1)
                                                                }
                                                                pointer.y > bottom - 90f -> scope.container.scope.launch {
                                                                    val items = state.layoutInfo
                                                                    val last = items.visibleItemsInfo.lastOrNull()?.index ?: return@launch
                                                                    if (last < items.totalItemsCount - 1) state.scrollToItem(last + 1)
                                                                }
                                                            }
                                                        },
                                                        onMoveGroup = { commitGroupDrag(entry.group.id, it) },
                                                        onLongPressOnly = { editingGroup = entry.group },
                                                    ),
                                                highlighted = dragHolder.hoveredGroupId == entry.group.id,
                                                onToggleCollapse = { vm.setGroupCollapsed(entry.group.id, !entry.group.collapsed) },
                                            ) { editingGroup = entry.group }
                                        }
                                        is Entry.Item -> {
                                            val dragging = dragHolder.draggedId == entry.tab.id
                                            TabRow(
                                                // A header starts another card.
                                                first = i == 0 || list[i - 1] is Entry.Header,
                                                last = i == list.lastIndex || list[i + 1] is Entry.Header,
                                                entry.tab, entry.tab.id == tabs.selectedId, groupColor(tabs, entry.tab),
                                                checked = selecting && entry.tab.id in selection,
                                                onOpen = { open(entry.tab) }, onClose = { close(entry.tab) },
                                                onActions = { if (selecting) toggleSelection(entry.tab.id) else actionsFor = entry.tab.id },
                                                swipeEnabled = !dragging,
                                                actionsOnLongClick = !dragEnabled,
                                                modifier = Modifier.animateItem()
                                                    .zIndex(if (dragging) 1f else 0f)
                                                    .graphicsLayer {
                                                        // EVO2-29: the cell stays put (and keeps
                                                        // the gesture); a ghost copy rides at root
                                                        // level so the thumbnail never clips away.
                                                        if (dragging) alpha = 0f
                                                    }
                                                    .tabDragOrder(
                                                        tabId = entry.tab.id,
                                                        holder = dragHolder,
                                                        enabled = dragEnabled,
                                                        rectsProvider = {
                                                            val ids = visible.mapTo(HashSet()) { it.id }
                                                            val root = listRoot.value
                                                            state.layoutInfo.visibleItemsInfo
                                                                .filter { it.key in ids && it.key != entry.tab.id }
                                                                .map {
                                                                    Rect(
                                                                        Offset(root.x, root.y + it.offset),
                                                                        Size(1f, it.size.toFloat()),
                                                                    )
                                                                }
                                                        },
                                                        draggedRectProvider = {
                                                            val root = listRoot.value
                                                            state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == entry.tab.id }?.let {
                                                                Rect(Offset(root.x, root.y + it.offset), Size(1f, it.size.toFloat()))
                                                            }
                                                        },
                                                        before = { r, c -> r.center.y < c.y },
                                                        autoScroll = { pointer ->
                                                            val info = state.layoutInfo
                                                            val top = listRoot.value.y + info.viewportStartOffset
                                                            val bottom = listRoot.value.y + info.viewportEndOffset
                                                            when {
                                                                pointer.y < top + 90f -> scope.container.scope.launch {
                                                                    val first = state.layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: return@launch
                                                                    if (first > 0) state.scrollToItem(first - 1)
                                                                }
                                                                pointer.y > bottom - 90f -> scope.container.scope.launch {
                                                                    val items = state.layoutInfo
                                                                    val last = items.visibleItemsInfo.lastOrNull()?.index ?: return@launch
                                                                    if (last < items.totalItemsCount - 1) state.scrollToItem(last + 1)
                                                                }
                                                            }
                                                        },
                                                        onReorder = { commitReorder(entry.tab.id, it) },
                                                        onDropChip = { dropOnChip(entry.tab.id, it) },
                                                        onLongPressOnly = { actionsFor = entry.tab.id },
                                                    ),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        TabOverviewStyle.CAROUSEL -> {
                            val pager = rememberPagerState(
                                initialPage = visible.indexOfFirst { it.id == tabs.selectedId }.coerceAtLeast(0),
                            ) { visible.size }
                            HorizontalPager(
                                pager,
                                // Keyed by tab, so a card swiped away doesn't pass its offset to the next one.
                                key = { visible.getOrNull(it)?.id ?: it },
                                contentPadding = PaddingValues(horizontal = 56.dp),
                                pageSpacing = 18.dp,
                                modifier = Modifier.fillMaxSize().padding(bottom = below),
                            ) { page ->
                                val tab = visible.getOrNull(page) ?: return@HorizontalPager
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    TabCard(
                                        tab, tab.id == tabs.selectedId, vm.thumbnails[tab.id], groupColor(tabs, tab),
                                        onOpen = { open(tab) }, onClose = { close(tab) }, onActions = { if (selecting) toggleSelection(tab.id) else actionsFor = tab.id },
                                        swipeVertically = true,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)
                .widthIn(max = 520.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlassSurface(cornerRadius = Evo.glass.corner(28.dp), backdrop = background, minFill = BAR_FILL) {
                EvoIconButton(Glyphs.Plus, if (tabs.privateMode) "New private tab" else "New tab", ::newTab, size = BAR_HEIGHT)
            }
            GlassSurface(Modifier.weight(1f), cornerRadius = Evo.glass.corner(28.dp), backdrop = background, minFill = BAR_FILL) {
                if (profileLocked) {
                    Box(
                        Modifier.height(BAR_HEIGHT - 8.dp).fillMaxWidth().padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (tabs.privateMode) "Private"
                            else if (vm.profilesSupported) settings.profiles.firstOrNull { it.id == tabs.activeProfileId }?.name ?: "Personal"
                            else if (tabs.normalTabs.size == 1) "1 tab" else "${tabs.normalTabs.size} tabs",
                            style = Evo.type.body,
                            color = if (tabs.privateMode) Evo.colors.privateAccent else Evo.colors.textMuted,
                            maxLines = 1,
                        )
                    }
                } else if (vm.profilesSupported) {
                    ProfileSelectorBar(
                        profiles = settings.profiles,
                        tabs = tabs,
                        onPrivate = { vm.setPrivateMode(true) },
                        onProfile = { vm.switchProfile(it) },
                        highlightedChip = dragHolder.hoveredChip,
                        onChipBounds = { key, bounds -> dragHolder.chipBounds[key] = bounds },
                    )
                } else {
                    val count = tabs.normalTabs.size
                    SegmentedControl(
                        listOf(true to "Private", false to if (count == 1) "1 tab" else "$count tabs"),
                        tabs.privateMode, vm::setPrivateMode, Modifier.padding(4.dp), height = BAR_HEIGHT - 8.dp,
                        // White on glass over white pages would not show which one is chosen.
                        track = Color.Transparent, pane = Evo.colors.fill,
                    )
                }
            }
            GlassSurface(cornerRadius = Evo.glass.corner(28.dp), backdrop = background, minFill = BAR_FILL) {
                Box(
                    Modifier.height(BAR_HEIGHT).clickable(role = Role.Button) { scope.nav.back() }.padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Done", style = Evo.type.headline, color = if (tabs.privateMode) Evo.colors.privateAccent else Evo.colors.accent)
                }
            }
        }
    }

    if (selecting) {
        val ids = selection.toList()
        val allPinned = ids.isNotEmpty() && ids.all { id -> tabs.tab(id)?.pinned == true }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier.padding(start = 12.dp, end = 12.dp, bottom = below + 52.dp)
                .clip(RoundedCornerShape(22.dp)).background(Evo.colors.surface)
                .border(1.dp, Evo.colors.separator, RoundedCornerShape(22.dp))
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Chip("Duplicate", false, { vm.duplicateTabs(ids); exitSelection() }, glyph = Glyphs.Copy)
                Chip("Close", false, {
                    ids.forEachIndexed { index, id -> vm.closeTab(id, announce = index == ids.lastIndex) }
                    exitSelection()
                }, glyph = Glyphs.Close)
                Chip(if (allPinned) "Unpin" else "Pin", false, { vm.setPinnedTabs(ids, !allPinned); exitSelection() }, glyph = Glyphs.Pin)
                Chip("Bookmark", false, { vm.bookmarkTabs(ids); exitSelection() }, glyph = Glyphs.Bookmark)
                Chip("Group", false, { selectSheet = "group" }, glyph = Glyphs.Grid)
                Chip("Profile", false, { selectSheet = "profile" }, glyph = Glyphs.Layers)
                Chip("Split view", false, {
                    val first = ids.firstOrNull()
                    val second = ids.getOrNull(1)
                    if (first != null) {
                        if (second != null) {
                            vm.select(first)
                            vm.enterSplit(second, vm.splitPrefersSideBySide())
                        } else {
                            vm.select(first)
                            tabs.tab(first)?.let { vm.openInSplit(it.url, vm.splitPrefersSideBySide()) }
                        }
                        exitSelection()
                        scope.nav.back()
                    }
                }, glyph = Glyphs.SplitSide)
            }
        }
        }
    }

    selectSheet?.let { kind ->
        val ids = selection.toList()
        when (kind) {
            "group" -> SelectionGroupSheet(tabs, ids, onDismiss = { selectSheet = null }) { exitSelection() }
            "profile" -> SelectionProfileSheet(tabs, ids, onDismiss = { selectSheet = null }) { exitSelection() }
        }
    }

    actionsFor?.let { id -> TabActions(tabs, id, onDismiss = { actionsFor = null }) }
    if (overflow) {
        OverflowSheet(tabs, onRecentlyClosed = { recentlyClosed = true }, onDismiss = { overflow = false }, onSelectTabs = { selecting = true })
    }
    if (recentlyClosed) RecentlyClosedSheet(tabs) { recentlyClosed = false }
    editingGroup?.let { group ->
        GroupDialog(
            group,
            memberCount = tabs.tabs.count { it.groupId == group.id },
            onMoveEarlier = { moveGroupBy(group.id, -1) },
            onMoveLater = { moveGroupBy(group.id, 1) },
        ) { editingGroup = null }
    }
}

/** The tab overview's profile selector: Private first, then every profile by
 * its real name with its live tab count, scrolling sideways when they overflow.
 * Counts come from the tab list itself, so renames/deletes in Profiles are
 * reflected immediately; tabs shown are always [TabsState.visibleTabs], which
 * is already filtered to the active profile — no other profile's page or
 * thumbnail can appear here. */
@Composable
private fun ProfileSelectorBar(
    profiles: List<ProfileInfo>,
    tabs: TabsState,
    onPrivate: () -> Unit,
    onProfile: (String) -> Unit,
    highlightedChip: String? = null,
    onChipBounds: (String, Rect) -> Unit = { _, _ -> },
) {
    Row(
        Modifier.height(BAR_HEIGHT).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ProfileSelectorChip(
            label = "Private",
            selected = tabs.privateMode,
            accentText = Evo.colors.privateAccent,
            onClick = onPrivate,
            highlighted = highlightedChip == PRIVATE_CHIP_KEY,
            chipKey = PRIVATE_CHIP_KEY,
            onChipBounds = onChipBounds,
        )
        profiles.forEach { profile ->
            val count = tabs.tabs.count { !it.isPrivate && it.profileId == profile.id }
            ProfileSelectorChip(
                label = "${profile.name} \u00B7 $count",
                selected = !tabs.privateMode && tabs.activeProfileId == profile.id,
                accentText = Evo.colors.text,
                onClick = { onProfile(profile.id) },
                highlighted = highlightedChip == profile.id,
                chipKey = profile.id,
                onChipBounds = onChipBounds,
            )
        }
    }
}

@Composable
private fun ProfileSelectorChip(
    label: String,
    selected: Boolean,
    accentText: Color,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    chipKey: String? = null,
    onChipBounds: (String, Rect) -> Unit = { _, _ -> },
) {
    Box(
        Modifier.height(BAR_HEIGHT - 8.dp).clip(CircleShape)
            .background(
                when {
                    highlighted -> Evo.colors.accent.copy(alpha = 0.3f)
                    selected -> Evo.colors.fill
                    else -> Color.Transparent
                },
            )
            .then(if (chipKey != null) Modifier.onGloballyPositioned { onChipBounds(chipKey, it.boundsInRoot()) } else Modifier)
            .graphicsLayer {
                val scale = if (highlighted) 1.08f else 1f
                scaleX = scale
                scaleY = scale
            }
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = Evo.type.label,
            color = if (selected) accentText else Evo.colors.textMuted,
            maxLines = 1,
        )
    }
}

private fun groupColor(state: TabsState, tab: Tab): Color? =
    state.groups.firstOrNull { it.id == tab.groupId }?.let { GroupColors[it.colorIndex.mod(GroupColors.size)] }

@Composable
private fun GroupHeader(
    entry: Entry.Header,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    onToggleCollapse: () -> Unit,
    onEdit: () -> Unit,
) {
    val group = entry.group
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (highlighted) Evo.colors.fill else Color.Transparent)
            .clickable(role = Role.Button) { onToggleCollapse() }
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(GroupColors[group.colorIndex.mod(GroupColors.size)]))
        Spacer(Modifier.width(8.dp))
        Text(
            "${group.name} · ${entry.count}", style = Evo.type.headline, color = Evo.colors.text,
            modifier = Modifier.weight(1f).semantics {
                heading()
                contentDescription = "${group.name}, ${entry.count} tabs, ${if (group.collapsed) "collapsed" else "expanded"}"
            },
        )
        EvoIconButton(
            if (group.collapsed) Glyphs.Forward else Glyphs.Down,
            if (group.collapsed) "Expand ${group.name}" else "Collapse ${group.name}",
            onToggleCollapse,
            iconSize = 16.dp,
        )
        EvoIconButton(Glyphs.Edit, "Edit group ${group.name}", onEdit, iconSize = 16.dp)
    }
}

/** Swipe a card sideways (or up, in the carousel) to close it. */
@Composable
private fun Swipeable(vertical: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) {
    var offset by remember { mutableFloatStateOf(0f) }
    var size by remember { mutableIntStateOf(1) }
    val motion = Evo.motion
    val haptics = LocalHapticFeedback.current
    val enabled = settingsState().haptics
    val density = LocalDensity.current
    val state = rememberDraggableState { delta ->
        offset = if (vertical) (offset + delta).coerceAtMost(0f) else offset + delta
    }
    Box(
        modifier
            .onSizeChanged { size = if (vertical) it.height else it.width }
            .draggable(
                state,
                if (vertical) Orientation.Vertical else Orientation.Horizontal,
                enabled = enabled,
                onDragStopped = { velocity ->
                    // Far enough, or flung the same way (not back towards the start).
                    val (far, fling) = with(density) {
                        min(size * 0.45f, 140.dp.toPx()) / motion.sensitivity to 800.dp.toPx() / motion.sensitivity
                    }
                    if (abs(offset) > far || abs(velocity) > fling && velocity * offset > 0) {
                        if (enabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        animate(offset, sign(offset) * size * 1.5f, velocity, motion.effects()) { value, _ -> offset = value }
                        onClose()
                    } else {
                        animate(offset, 0f, velocity, motion.spatial(0.5f)) { value, _ -> offset = value }
                    }
                },
            )
            .graphicsLayer {
                if (vertical) translationY = offset else translationX = offset
                alpha = 1f - (abs(offset) / size).coerceIn(0f, 0.7f)
            },
    ) {
        content()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabCard(
    tab: Tab,
    selected: Boolean,
    thumbnail: Bitmap?,
    groupColor: Color?,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onActions: () -> Unit,
    modifier: Modifier = Modifier,
    swipeVertically: Boolean = false,
    swipeEnabled: Boolean = true,
    actionsOnLongClick: Boolean = true,
    checked: Boolean = false,
) {
    val title = UrlDisplay.titleOr(tab.title, tab.url)
    val cardSettings = settingsState()
    val cardProfile = cardSettings.profiles.firstOrNull { it.id == tab.profileId }
    val showProfileBadge = !tab.isPrivate && cardProfile != null && tab.profileId != cardSettings.activeProfileId
    val newTab = UrlDisplay.isNewTab(tab.url)
    val shape = RoundedCornerShape(Evo.glass.corner(24.dp))
    val colors = Evo.colors
    val ring = if (selected) (if (tab.isPrivate) colors.privateAccent else colors.accent) else groupColor
    Swipeable(swipeVertically, onClose, modifier, enabled = swipeEnabled) {
        Column(
            Modifier
                .combinedClickable(
                    interactionSource = null, indication = null,
                    role = Role.Button, onClick = onOpen,
                    onLongClick = if (actionsOnLongClick) onActions else null,
                    onLongClickLabel = if (actionsOnLongClick) "Tab actions" else null,
                )
                .semantics {
                    this.selected = selected
                    contentDescription = title
                    customActions = listOf(CustomAccessibilityAction("Close tab") { onClose(); true })
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .then(if (ring != null) Modifier.border(2.5.dp, ring, RoundedCornerShape(Evo.glass.corner(28.dp))) else Modifier)
                    .padding(4.dp)
                    .shadow(if (colors.isDark) 0.dp else 6.dp, shape, ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f))
                    .clip(shape)
                    .background(colors.surface)
                    .fillMaxWidth()
                    .aspectRatio(0.76f),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbnail != null) {
                    Image(
                        thumbnail.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize(),
                    )
                } else if (newTab) {
                    val backdrop = if (tab.isPrivate) HomeBackdrop.PLAIN else settingsState().homeBackdrop
                    Box(Modifier.fillMaxSize().homeBackdrop(backdrop, colors), contentAlignment = Alignment.Center) { AppMark(52.dp) }
                } else {
                    SiteBadge(tab.url, title, size = 56.dp)
                }
                if (showProfileBadge && cardProfile != null) {
                    Box(
                        Modifier.align(Alignment.TopStart).padding(8.dp).size(22.dp)
                            .background(profileBadgeColor(cardProfile.id, cardProfile.name), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            cardProfile.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                            style = Evo.type.caption.copy(fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold),
                            color = Color.White,
                        )
                    }
                }
                if (checked) {
                    Box(
                        Modifier.align(Alignment.BottomEnd).padding(8.dp).size(24.dp)
                            .background(colors.accent, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        EvoIcon(Glyphs.Check, "Selected", tint = colors.onAccent, size = 14.dp)
                    }
                }
                Box(
                    Modifier.align(Alignment.TopEnd).size(44.dp).clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = "Close $title" },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(26.dp).background(Color.Black.copy(alpha = 0.42f), CircleShape), contentAlignment = Alignment.Center) {
                        EvoIcon(Glyphs.Close, null, tint = Color.White, size = 13.dp)
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
            Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (tab.pinned) EvoIcon(Glyphs.Pin, "Pinned", tint = colors.accent, size = 14.dp)
                else if (!newTab) SiteBadge(tab.url, title, size = 16.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    title, style = Evo.type.caption.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium),
                    color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
    }
}

@Composable
private fun TabRow(
    first: Boolean,
    last: Boolean,
    tab: Tab,
    selected: Boolean,
    groupColor: Color?,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onActions: () -> Unit,
    modifier: Modifier = Modifier,
    swipeEnabled: Boolean = true,
    actionsOnLongClick: Boolean = true,
    checked: Boolean = false,
) {
    val title = UrlDisplay.titleOr(tab.title, tab.url)
    val rowSettings = settingsState()
    val rowProfile = rowSettings.profiles.firstOrNull { it.id == tab.profileId }
    val showRowBadge = !tab.isPrivate && rowProfile != null && tab.profileId != rowSettings.activeProfileId
    Swipeable(false, onClose, modifier, enabled = swipeEnabled) {
        GroupedItem(if (first) 0 else 1, if (last) (if (first) 1 else 2) else 3, separatorInset = LEADING_INSET) {
            ListRow(
                title,
                Modifier.semantics { this.selected = selected },
                subtitle = UrlDisplay.hostLabel(tab.url),
                titleColor = if (selected) (if (tab.isPrivate) Evo.colors.privateAccent else Evo.colors.accent) else Evo.colors.text,
                leading = {
                    if (UrlDisplay.isNewTab(tab.url)) AppMark(LEADING_SIZE) else SiteBadge(tab.url, title, size = LEADING_SIZE)
                },
                onClick = onOpen,
                onLongClick = if (actionsOnLongClick) onActions else null,
                trailing = {
                    if (checked) {
                        Box(
                            Modifier.size(22.dp).background(Evo.colors.accent, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            EvoIcon(Glyphs.Check, "Selected", tint = Evo.colors.onAccent, size = 13.dp)
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    if (showRowBadge && rowProfile != null) {
                        Box(
                            Modifier.size(20.dp).background(profileBadgeColor(rowProfile.id, rowProfile.name), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                rowProfile.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                                style = Evo.type.caption.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold),
                                color = Color.White,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    if (tab.pinned) EvoIcon(Glyphs.Pin, "Pinned", tint = Evo.colors.accent, size = 14.dp)
                    if (groupColor != null) {
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.size(9.dp).clip(CircleShape).background(groupColor))
                    }
                    EvoIconButton(Glyphs.Close, "Close $title", onClose, iconSize = 15.dp, tint = Evo.colors.textMuted)
                },
            )
        }
    }
}

/** Stable tint for a tab's profile badge (EVO2-30). */
private val PROFILE_BADGE_COLORS = listOf(
    Color(0xFF7C6CF0), Color(0xFF30D158), Color(0xFFFF9F0A), Color(0xFF64D2FF),
    Color(0xFFFF375F), Color(0xFFBF5AF2), Color(0xFF40C8E0), Color(0xFFFFD60A),
)

private fun profileBadgeColor(profileId: String, name: String): Color {
    val seed = (profileId.ifEmpty { "personal" } + name).hashCode()
    return PROFILE_BADGE_COLORS[(seed and 0x7fffffff) % PROFILE_BADGE_COLORS.size]
}

/** EVO2-29: bulk group assignment for the current selection. */
@Composable
private fun SelectionGroupSheet(state: TabsState, ids: List<String>, onDismiss: () -> Unit, onDone: () -> Unit) {
    val scope = app
    val vm = scope.vm
    var naming by remember { mutableStateOf(false) }
    val first = ids.firstOrNull()?.let { state.tab(it) }
    val eligible = ids.filter { id -> state.tab(id)?.pinned != true }
    val skipped = ids.size - eligible.size
    fun finish(action: () -> Unit) {
        action()
        onDone()
        onDismiss()
    }
    if (naming) {
        NameDialog("New group", "", onDismiss = onDismiss) { name ->
            finish { vm.createGroupForTabs(name, eligible) }
        }
        return
    }
    EvoSheet("Move to group", onDismiss) { dismiss ->
        if (skipped > 0) {
            Text(
                "$skipped pinned tab${if (skipped == 1) "" else "s"} can't join a group.",
                style = Evo.type.caption, color = Evo.colors.textMuted,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }
        state.groups.filter { it.isPrivate == first?.isPrivate }.forEach { group ->
            ListRow("Add to ${group.name}", glyph = Glyphs.Grid, onClick = {
                finish { vm.setGroupTabs(eligible, group.id) }
            })
        }
        ListRow("New group", glyph = Glyphs.Plus, onClick = { naming = true })
        ListRow("Remove from group", glyph = Glyphs.Close, onClick = {
            finish { vm.setGroupTabs(eligible, null) }
        })
    }
}

/** EVO2-29/30: bulk duplicate-in / move-to profile for the current selection. */
@Composable
private fun SelectionProfileSheet(state: TabsState, ids: List<String>, onDismiss: () -> Unit, onDone: () -> Unit) {
    val scope = app
    val vm = scope.vm
    val profiles = settingsState().profiles
    val movable = ids.filter { id -> state.tab(id)?.isPrivate == false }
    val skippedPrivate = ids.size - movable.size
    EvoSheet("Profiles", onDismiss) { dismiss ->
        if (skippedPrivate > 0) {
            Text(
                "$skippedPrivate private tab${if (skippedPrivate == 1) "" else "s"} stay private and are skipped.",
                style = Evo.type.caption, color = Evo.colors.textMuted,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }
        profiles.forEach { profile ->
            val targets = movable.filter { id -> state.tab(id)?.profileId != profile.id }
            if (targets.isEmpty()) return@forEach
            ListRow("Duplicate ${targets.size} in ${profile.name}", glyph = Glyphs.Copy, onClick = {
                targets.forEach { id -> vm.duplicateInProfile(id, profile.id) }
                onDone(); dismiss()
            })
            ListRow("Move ${targets.size} to ${profile.name}", glyph = Glyphs.Layers, onClick = {
                targets.forEach { id -> vm.openInProfile(id, profile.id) }
                onDone(); dismiss()
                scope.nav.back()
            })
        }
    }
}

@Composable
private fun TabActions(state: TabsState, id: String, onDismiss: () -> Unit) {
    val scope = app
    val vm = scope.vm
    val tab = state.tab(id) ?: return
    val context = scope.activity
    var naming by remember { mutableStateOf(false) }
    val mode = state.tabsOf(tab.isPrivate)
    val profiles = settingsState().profiles
    val index = mode.indexOfFirst { it.id == id }
    val web = !UrlDisplay.isNewTab(tab.url)
    if (naming) {
        NameDialog("New group", "", onDismiss = onDismiss) { name ->
            vm.createGroup(name, id)
            onDismiss()
        }
        return
    }
    EvoSheet(UrlDisplay.titleOr(tab.title, tab.url), onDismiss) { dismiss ->
        fun run(action: () -> Unit) {
            action()
            dismiss()
        }
        TabPeek(tab, vm.thumbnails[id], suspended = vm.isSuspended(tab)) {
            run {
                vm.select(id)
                scope.nav.back()
            }
        }
        ListRow(if (tab.pinned) "Unpin tab" else "Pin tab", glyph = Glyphs.Pin, onClick = { run { vm.setPinned(id, !tab.pinned) } })
        ListRow("Duplicate", glyph = Glyphs.Copy, onClick = { run { vm.duplicate(id) } })
        if (index > 0) ListRow("Move earlier", glyph = Glyphs.Up, onClick = { run { vm.moveTab(id, index - 1) } })
        if (index < mode.lastIndex) ListRow("Move later", glyph = Glyphs.Down, onClick = { run { vm.moveTab(id, index + 1) } })
        GroupBreak(12.dp)
        if (!tab.pinned) {
            state.groups.filter { it.isPrivate == tab.isPrivate && it.id != tab.groupId }.forEach { group ->
                ListRow("Add to ${group.name}", glyph = Glyphs.Grid, onClick = { run { vm.setGroup(id, group.id) } })
            }
            ListRow("Add to new group", glyph = Glyphs.Grid, onClick = { naming = true })
            if (tab.groupId != null) ListRow("Remove from group", glyph = Glyphs.Close, onClick = { run { vm.setGroup(id, null) } })
        }
        // EVO4-14: split entries are not profile-gated (VM refuses only
        // private/named panes on WebViews without profile support).
        val split = vm.splitState
        val inPane = split?.paneOf(id)
        if (split == null && !tab.isPrivate) {
            ListRow("Open in split view", glyph = Glyphs.SplitSide, onClick = {
                run {
                    vm.enterSplit(id, vm.splitPrefersSideBySide())
                    scope.nav.back()
                }
            })
        }
        if (split != null && inPane != null) {
            ListRow("Send to other pane", glyph = Glyphs.SwapPanes, onClick = {
                run {
                    vm.swapPanes()
                    scope.nav.back()
                }
            })
        }
        if (!tab.isPrivate && vm.profilesSupported) {
            // EVO2-30: one row per other profile, both directions. Duplicate
            // keeps this tab and the global profile untouched; Move proves
            // the destination session before the original closes.
            profiles.filter { it.id != tab.profileId }.forEach { profile ->
                ListRow("Duplicate in ${profile.name}", glyph = Glyphs.Copy, onClick = {
                    run { vm.duplicateInProfile(id, profile.id) }
                })
                ListRow("Move to ${profile.name}", glyph = Glyphs.Layers, onClick = {
                    val moved = vm.openInProfile(id, profile.id)
                    dismiss()
                    if (moved) scope.nav.back()
                })
            }
        }
        if (web) {
            GroupBreak(12.dp)
            ListRow("Share", glyph = Glyphs.Share, onClick = { run { context.shareText(tab.url, tab.title) } })
            ListRow("Copy address", glyph = Glyphs.Copy, onClick = { run { context.copyText("Link", tab.url, sensitive = tab.isPrivate) } })
        }
        GroupBreak(12.dp)
        if (mode.size > 1) ListRow("Close other tabs", glyph = Glyphs.Trash, onClick = { run { vm.closeOthers(id) } })
        ListRow("Close tab", glyph = Glyphs.Close, glyphTint = Evo.colors.danger, titleColor = Evo.colors.danger, onClick = { run { vm.closeTab(id) } })
    }
}

/** A closer look at a tab without leaving the one that is open. */
@Composable
private fun TabPeek(tab: Tab, thumbnail: Bitmap?, suspended: Boolean, onOpen: () -> Unit) {
    val title = UrlDisplay.titleOr(tab.title, tab.url)
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 10.dp)) {
        Text(title, style = Evo.type.title, color = Evo.colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            UrlDisplay.hostLabel(tab.url).ifEmpty { "New tab" } + if (suspended) "  ·  asleep, loads when opened" else "",
            style = Evo.type.caption, color = Evo.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (thumbnail != null) {
            Spacer(Modifier.height(10.dp))
            Image(
                thumbnail.asImageBitmap(), contentDescription = "Preview of $title", contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(Evo.glass.corner(20.dp)))
                    .border(1.dp, Evo.colors.outline, RoundedCornerShape(Evo.glass.corner(20.dp)))
                    .clickable(role = Role.Button, onClickLabel = "Open tab", onClick = onOpen),
            )
        }
    }
}

@Composable
private fun OverflowSheet(state: TabsState, onRecentlyClosed: () -> Unit, onDismiss: () -> Unit, onSelectTabs: () -> Unit = {}) {
    val scope = app
    val vm = scope.vm
    val settings = settingsState()
    EvoSheet("Tabs", onDismiss) { dismiss ->
        SegmentedControl(
            TabOverviewStyle.entries.map { style -> style to style.name.lowercase().replaceFirstChar { it.uppercase() } },
            settings.tabOverviewStyle, { style -> scope.container.updateSettings { it.copy(tabOverviewStyle = style) } },
            Modifier.padding(horizontal = 16.dp),
        )
        GroupBreak(16.dp)
        ListRow("Select tabs", glyph = Glyphs.Check, onClick = {
            dismiss()
            onSelectTabs()
        })
        ListRow("Recently closed", glyph = Glyphs.History, enabled = state.recentlyClosed.isNotEmpty(), onClick = {
            dismiss()
            onRecentlyClosed()
        })
        ListRow(
            if (state.privateMode) "Close all private tabs" else "Close all tabs",
            subtitle = if (state.privateMode) null else "Pinned tabs stay open",
            glyph = Glyphs.Trash,
            glyphTint = Evo.colors.danger,
            titleColor = Evo.colors.danger,
            enabled = state.visibleTabs.isNotEmpty(),
            onClick = {
                vm.closeAll(state.privateMode)
                dismiss()
            },
        )
    }
}

@Composable
private fun RecentlyClosedSheet(state: TabsState, onDismiss: () -> Unit) {
    val scope = app
    val vm = scope.vm
    EvoSheet("Recently closed", onDismiss) { dismiss ->
        SectionHeader("Recently closed")
        val closed = state.recentlyClosed.filter { !it.tab.isPrivate }.take(30)
        if (closed.isEmpty()) {
            Text("Nothing here yet.", style = Evo.type.body, color = Evo.colors.textMuted, modifier = Modifier.padding(20.dp))
        }
        closed.forEach { item ->
            ListRow(
                UrlDisplay.titleOr(item.tab.title, item.tab.url),
                subtitle = formatRelative(item.closedAt) + "  ·  " + UrlDisplay.hostLabel(item.tab.url),
                onClick = {
                    vm.reopenClosed(item.tab.id)
                    dismiss()
                    scope.nav.back()
                },
                leading = { SiteBadge(item.tab.url, item.tab.title, size = LEADING_SIZE) },
            )
        }
        if (closed.isNotEmpty()) {
            GroupBreak(12.dp)
            ListRow("Clear list", titleColor = Evo.colors.danger, onClick = { vm.clearRecentlyClosed(); dismiss() })
        }
    }
}

@Composable
private fun GroupDialog(
    group: TabGroup,
    memberCount: Int = 0,
    onMoveEarlier: () -> Unit = {},
    onMoveLater: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val vm = app.vm
    var name by remember(group.id) { mutableStateOf(group.name) }
    var color by remember(group.id) { mutableIntStateOf(group.colorIndex.mod(GroupColors.size)) }
    var confirmClose by remember(group.id) { mutableStateOf(false) }
    EvoDialog(
        title = "Edit group",
        onDismiss = onDismiss,
        confirmText = "Save",
        onConfirm = {
            if (name.isNotBlank()) vm.renameGroup(group.id, name.trim())
            vm.recolorGroup(group.id, color)
            onDismiss()
        },
    ) {
        EvoTextField(name, { name = it }, "Group name")
        Spacer(Modifier.height(14.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GroupColors.forEachIndexed { index, shade ->
                Box(
                    Modifier.size(38.dp).clip(CircleShape)
                        .border(2.dp, if (index == color) Evo.colors.text else Color.Transparent, CircleShape)
                        .padding(5.dp).clip(CircleShape).background(shade)
                        .clickable(role = Role.RadioButton) { color = index }
                        .semantics {
                            contentDescription = "${GroupColorNames[index]} group"
                            this.selected = index == color
                        },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        EvoButton(if (group.collapsed) "Expand group" else "Collapse group", {
            vm.setGroupCollapsed(group.id, !group.collapsed)
            onDismiss()
        }, emphasis = ButtonEmphasis.PLAIN)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EvoButton("Move earlier", onMoveEarlier, Modifier.weight(1f), ButtonEmphasis.PLAIN)
            EvoButton("Move later", onMoveLater, Modifier.weight(1f), ButtonEmphasis.PLAIN)
        }
        if (confirmClose) {
            EvoButton("Close $memberCount tabs in this group?", {
                vm.closeGroup(group.id)
                onDismiss()
            }, emphasis = ButtonEmphasis.DANGER)
        } else {
            EvoButton("Close group", { confirmClose = true }, emphasis = ButtonEmphasis.PLAIN)
        }
        EvoButton("Ungroup tabs", {
            vm.ungroup(group.id)
            onDismiss()
        }, emphasis = ButtonEmphasis.PLAIN)
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    EvoDialog(
        title = title,
        onDismiss = onDismiss,
        confirmText = "Create",
        onConfirm = { if (name.isNotBlank()) onSave(name.trim()) },
    ) {
        EvoTextField(name, { name = it }, "Group name")
    }
}

private val MOVE_AVATAR_COLORS: List<Color> = listOf(
    Color(0xFF7C6CF0), Color(0xFF30D158), Color(0xFFFF9F0A), Color(0xFF64D2FF),
    Color(0xFFFF375F), Color(0xFFBF5AF2), Color(0xFF40C8E0), Color(0xFFFFD60A),
)

/** A profile's avatar tint, stable for its id+name (same recipe as the switchers). */
private fun moveProfileColor(profile: ProfileInfo): Color {
    val seed = (profile.id.ifEmpty { "personal" } + profile.name).hashCode()
    return MOVE_AVATAR_COLORS[(seed and 0x7fffffff) % MOVE_AVATAR_COLORS.size]
}
