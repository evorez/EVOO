package `in`.evorez.browser.ui.tabs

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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.design.ButtonEmphasis
import `in`.evorez.browser.design.Chip
import `in`.evorez.browser.design.EmptyState
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoButton
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.model.TabOverviewStyle
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.tabs.Tab
import `in`.evorez.browser.tabs.TabGroup
import `in`.evorez.browser.tabs.TabsState
import `in`.evorez.browser.ui.SiteBadge
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.copyText
import `in`.evorez.browser.ui.formatRelative
import `in`.evorez.browser.ui.settingsState
import `in`.evorez.browser.ui.shareText
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

private val GroupColors = listOf(Color(0xFF4F7DF3), Color(0xFF9B6BE8), Color(0xFFE05C6E), Color(0xFF2FAE7A), Color(0xFFD59A2A), Color(0xFF2BA7B8), Color(0xFFE07A3F), Color(0xFF7C8494))

private val GroupColorNames = listOf("Blue", "Violet", "Red", "Green", "Amber", "Teal", "Orange", "Grey")

private sealed interface Entry {
    data class Header(val group: TabGroup, val count: Int) : Entry
    data class Item(val tab: Tab) : Entry
}

/** Groups are kept contiguous by the reducer, so a header goes before each group's first tab. */
private fun entries(tabs: List<Tab>, state: TabsState): List<Entry> = buildList {
    var lastGroup: String? = null
    for (tab in tabs) {
        val group = state.groups.firstOrNull { it.id == tab.groupId }
        if (group != null && group.id != lastGroup) add(Entry.Header(group, tabs.count { it.groupId == group.id }))
        lastGroup = group?.id
        add(Entry.Item(tab))
    }
}

@Composable
fun TabOverview() {
    val scope = app
    val vm = scope.vm
    val settings = settingsState()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<String?>(null) }
    var overflow by remember { mutableStateOf(false) }
    var recentlyClosed by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<TabGroup?>(null) }

    val visible = tabs.visibleTabs.filter {
        query.isBlank() || it.title.contains(query.trim(), true) || it.url.contains(query.trim(), true)
    }

    fun open(tab: Tab) {
        vm.select(tab.id)
        scope.nav.back()
    }

    fun close(tab: Tab) = vm.closeTab(tab.id)

    fun newTab() {
        vm.newTab(private = tabs.privateMode)
        scope.nav.back()
    }

    Column(Modifier.fillMaxSize().background(Evo.colors.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            EvoIconButton(Glyphs.Back, "Back to page", { scope.nav.back() })
            Spacer(Modifier.width(4.dp))
            Chip("Tabs ${tabs.normalTabs.size}", !tabs.privateMode, { vm.setPrivateMode(false) })
            Spacer(Modifier.width(8.dp))
            Chip("Private ${tabs.privateTabs.size}", tabs.privateMode, { vm.setPrivateMode(true) }, glyph = Glyphs.Private)
            Spacer(Modifier.weight(1f))
            EvoIconButton(Glyphs.Search, "Search tabs", {
                searching = !searching
                if (!searching) query = ""
            })
            EvoIconButton(Glyphs.More, "Tab options", { overflow = true })
        }
        if (searching) {
            EvoTextField(query, { query = it }, "Search open tabs", Modifier.padding(horizontal = 16.dp), glyph = Glyphs.Search)
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (visible.isEmpty()) {
                EmptyState(
                    if (tabs.privateMode) Glyphs.Private else Glyphs.TabSquare,
                    if (query.isNotBlank()) "No matching tabs" else if (tabs.privateMode) "No private tabs" else "No tabs",
                    if (query.isNotBlank()) "Try another search." else "Open one with the button below.",
                    Modifier.align(Alignment.Center),
                )
            } else {
                val list = entries(visible, tabs)
                when (settings.tabOverviewStyle) {
                    TabOverviewStyle.GRID -> {
                        val selectedIndex = list.indexOfFirst { it is Entry.Item && it.tab.id == tabs.selectedId }
                        val grid = rememberLazyGridState(initialFirstVisibleItemIndex = (selectedIndex - 2).coerceAtLeast(0))
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(160.dp),
                            state = grid,
                            contentPadding = PaddingValues(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(
                                list.size,
                                key = { i -> list[i].let { if (it is Entry.Header) "g" + it.group.id else (it as Entry.Item).tab.id } },
                                span = { i -> if (list[i] is Entry.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                            ) { i ->
                                when (val entry = list[i]) {
                                    is Entry.Header -> GroupHeader(entry) { editingGroup = entry.group }
                                    is Entry.Item -> TabCard(
                                        entry.tab, entry.tab.id == tabs.selectedId, vm.thumbnails[entry.tab.id],
                                        groupColor(tabs, entry.tab),
                                        onOpen = { open(entry.tab) }, onClose = { close(entry.tab) },
                                        onActions = { actionsFor = entry.tab.id },
                                        modifier = Modifier.animateItem(),
                                    )
                                }
                            }
                        }
                    }
                    TabOverviewStyle.LIST -> {
                        val state = rememberLazyListState()
                        LazyColumn(state = state, contentPadding = PaddingValues(vertical = 8.dp)) {
                            items(list, key = { if (it is Entry.Header) "g" + it.group.id else (it as Entry.Item).tab.id }) { entry ->
                                when (entry) {
                                    is Entry.Header -> GroupHeader(entry) { editingGroup = entry.group }
                                    is Entry.Item -> TabRow(
                                        entry.tab, entry.tab.id == tabs.selectedId, groupColor(tabs, entry.tab),
                                        onOpen = { open(entry.tab) }, onClose = { close(entry.tab) },
                                        onActions = { actionsFor = entry.tab.id },
                                        modifier = Modifier.animateItem(),
                                    )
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
                            pageSpacing = 14.dp,
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            val tab = visible.getOrNull(page) ?: return@HorizontalPager
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                TabCard(
                                    tab, tab.id == tabs.selectedId, vm.thumbnails[tab.id], groupColor(tabs, tab),
                                    onOpen = { open(tab) }, onClose = { close(tab) }, onActions = { actionsFor = tab.id },
                                    swipeVertically = true,
                                )
                            }
                        }
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            EvoButton("Done", { scope.nav.back() }, emphasis = ButtonEmphasis.PLAIN)
            EvoButton(
                if (tabs.privateMode) "New private tab" else "New tab",
                ::newTab,
                emphasis = ButtonEmphasis.PRIMARY,
                glyph = Glyphs.Plus,
            )
        }
    }

    actionsFor?.let { id -> TabActions(tabs, id, onDismiss = { actionsFor = null }) }
    if (overflow) {
        OverflowSheet(tabs, onRecentlyClosed = { recentlyClosed = true }, onDismiss = { overflow = false })
    }
    if (recentlyClosed) RecentlyClosedSheet(tabs) { recentlyClosed = false }
    editingGroup?.let { group -> GroupDialog(group) { editingGroup = null } }
}

private fun groupColor(state: TabsState, tab: Tab): Color? =
    state.groups.firstOrNull { it.id == tab.groupId }?.let { GroupColors[it.colorIndex.mod(GroupColors.size)] }

@Composable
private fun GroupHeader(entry: Entry.Header, onEdit: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(GroupColors[entry.group.colorIndex.mod(GroupColors.size)]))
        Spacer(Modifier.width(8.dp))
        Text(
            "${entry.group.name} · ${entry.count}", style = Evo.type.label, color = Evo.colors.text,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        EvoIconButton(Glyphs.Edit, "Edit group ${entry.group.name}", onEdit, iconSize = 16.dp)
    }
}

/** Swipe a card sideways (or up, in the carousel) to close it. */
@Composable
private fun Swipeable(vertical: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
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
) {
    val title = UrlDisplay.titleOr(tab.title, tab.url)
    val shape = RoundedCornerShape(Evo.glass.corner(22.dp))
    Swipeable(swipeVertically, onClose, modifier) {
        Column(
            Modifier
                .clip(shape)
                .background(Evo.colors.surfaceRaised)
                .border(
                    if (selected) 2.dp else 1.dp,
                    if (selected) (if (tab.isPrivate) Evo.colors.privateAccent else Evo.colors.accent) else groupColor ?: Evo.colors.outline,
                    shape,
                )
                .combinedClickable(role = Role.Button, onClick = onOpen, onLongClick = onActions, onLongClickLabel = "Tab actions")
                .semantics {
                    this.selected = selected
                    contentDescription = title
                    customActions = listOf(CustomAccessibilityAction("Close tab") { onClose(); true })
                },
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (tab.pinned) EvoIcon(Glyphs.Pin, "Pinned", tint = Evo.colors.accent, size = 14.dp)
                else SiteBadge(tab.url, title, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(title, style = Evo.type.caption, color = Evo.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                EvoIconButton(Glyphs.Close, "Close $title", onClose, size = 40.dp, iconSize = 14.dp)
            }
            Box(Modifier.fillMaxWidth().aspectRatio(0.8f).background(Evo.colors.background), contentAlignment = Alignment.Center) {
                if (thumbnail != null) {
                    Image(
                        thumbnail.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    SiteBadge(tab.url, if (UrlDisplay.isNewTab(tab.url)) "E" else title, size = 56.dp)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabRow(
    tab: Tab,
    selected: Boolean,
    groupColor: Color?,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onActions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = UrlDisplay.titleOr(tab.title, tab.url)
    Swipeable(false, onClose, modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 3.dp)
                .clip(RoundedCornerShape(Evo.glass.corner(18.dp)))
                .background(if (selected) Evo.colors.accent.copy(alpha = 0.12f) else Color.Transparent)
                .combinedClickable(role = Role.Button, onClick = onOpen, onLongClick = onActions, onLongClickLabel = "Tab actions")
                .semantics { this.selected = selected }
                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(3.dp).height(30.dp).clip(CircleShape).background(groupColor ?: Color.Transparent))
            Spacer(Modifier.width(8.dp))
            SiteBadge(tab.url, title, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = Evo.type.label, color = Evo.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    UrlDisplay.hostLabel(tab.url), style = Evo.type.caption, color = Evo.colors.textMuted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (tab.pinned) EvoIcon(Glyphs.Pin, "Pinned", tint = Evo.colors.accent, size = 14.dp)
            EvoIconButton(Glyphs.Close, "Close $title", onClose, iconSize = 16.dp)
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
        if (!tab.pinned) {
            state.groups.filter { it.isPrivate == tab.isPrivate && it.id != tab.groupId }.forEach { group ->
                ListRow("Add to ${group.name}", glyph = Glyphs.Grid, onClick = { run { vm.setGroup(id, group.id) } })
            }
            ListRow("Add to new group", glyph = Glyphs.Grid, onClick = { naming = true })
            if (tab.groupId != null) ListRow("Remove from group", glyph = Glyphs.Close, onClick = { run { vm.setGroup(id, null) } })
        }
        if (web) {
            ListRow("Share", glyph = Glyphs.Share, onClick = { run { context.shareText(tab.url, tab.title) } })
            ListRow("Copy address", glyph = Glyphs.Copy, onClick = { run { context.copyText("Link", tab.url, sensitive = tab.isPrivate) } })
        }
        if (mode.size > 1) ListRow("Close other tabs", glyph = Glyphs.Trash, onClick = { run { vm.closeOthers(id) } })
        ListRow("Close tab", glyph = Glyphs.Close, titleColor = Evo.colors.danger, onClick = { run { vm.closeTab(id) } })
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
private fun OverflowSheet(state: TabsState, onRecentlyClosed: () -> Unit, onDismiss: () -> Unit) {
    val scope = app
    val vm = scope.vm
    val settings = settingsState()
    EvoSheet("Tabs", onDismiss) { dismiss ->
        SectionHeader("View")
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TabOverviewStyle.entries.forEach { style ->
                Chip(
                    style.name.lowercase().replaceFirstChar { it.uppercase() },
                    settings.tabOverviewStyle == style,
                    { scope.container.updateSettings { it.copy(tabOverviewStyle = style) } },
                )
            }
        }
        SectionHeader("Tabs")
        ListRow("Recently closed", glyph = Glyphs.History, enabled = state.recentlyClosed.isNotEmpty(), onClick = {
            dismiss()
            onRecentlyClosed()
        })
        ListRow(
            if (state.privateMode) "Close all private tabs" else "Close all tabs",
            subtitle = if (state.privateMode) null else "Pinned tabs stay open",
            glyph = Glyphs.Trash,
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
                trailing = { SiteBadge(item.tab.url, item.tab.title, size = 28.dp) },
            )
        }
        if (closed.isNotEmpty()) {
            EvoButton("Clear list", { vm.clearRecentlyClosed(); dismiss() }, Modifier.padding(20.dp), emphasis = ButtonEmphasis.PLAIN)
        }
    }
}

@Composable
private fun GroupDialog(group: TabGroup, onDismiss: () -> Unit) {
    val vm = app.vm
    var name by remember(group.id) { mutableStateOf(group.name) }
    var color by remember(group.id) { mutableIntStateOf(group.colorIndex.mod(GroupColors.size)) }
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
