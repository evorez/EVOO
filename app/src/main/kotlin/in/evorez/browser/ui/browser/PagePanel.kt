package `in`.evorez.browser.ui.browser

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.design.Backdrop
import `in`.evorez.browser.design.ButtonEmphasis
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoButton
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoMotion
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.tabs.Tab
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.SiteBadge
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.shareText
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** How far the page panel is open; dragging the toolbar away from its edge moves it. */
@Stable
internal class PanelState(private val scope: CoroutineScope) : PanelDrag {
    var motion: EvoMotion? = null
    val progress = Animatable(0f)

    /** Where it is heading: open and interactive, or away. */
    var open by mutableStateOf(false)
        private set

    /** Composed while open or on its way in or out. */
    val visible by derivedStateOf { open || progress.value > 0f }

    /** Where the finger wants it; moves that arrive faster than frames are not lost. */
    private var wanted = 0f

    override fun drag(fraction: Float) {
        wanted = fraction.coerceIn(0f, 1f)
        scope.launch { progress.snapTo(wanted) }
    }

    /** Starts a drag on the panel itself from where it is now. */
    fun grab() {
        wanted = progress.value
    }

    fun dragBy(fraction: Float) = drag(wanted + fraction)

    override fun release(open: Boolean, velocity: Float) {
        this.open = open
        val spec: AnimationSpec<Float> = motion?.spatial(0.001f) ?: snap()
        scope.launch { progress.animateTo(if (open) 1f else 0f, spec, velocity) }
    }

    fun close() = release(false, 0f)
}

@Composable
internal fun rememberPanelState(): PanelState {
    val scope = rememberCoroutineScope()
    val panel = remember { PanelState(scope) }
    panel.motion = Evo.motion
    return panel
}

/**
 * The glass panel behind a drag on the toolbar: what this page can do, and the open
 * tabs one tap away. A tap outside, Back or a drag towards its edge puts it away.
 */
@Composable
internal fun PagePanel(
    state: PanelState,
    fromTop: Boolean,
    backdrop: Backdrop?,
    onFind: () -> Unit,
    onSite: () -> Unit,
    onTabs: () -> Unit,
    onNewTab: () -> Unit,
) {
    if (!state.visible) return
    BackHandler(state.open) { state.close() }
    var height by remember { mutableIntStateOf(0) }
    val drag = rememberDraggableState { delta ->
        if (height > 0) state.dragBy((if (fromTop) delta else -delta) / height)
    }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = state.progress.value.coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = 0.32f))
                .clickable(interactionSource = null, indication = null, onClickLabel = "Close panel") { state.close() },
        )
        GlassSurface(
            Modifier
                .align(if (fromTop) Alignment.TopCenter else Alignment.BottomCenter)
                .then(if (fromTop) Modifier.statusBarsPadding() else Modifier.navigationBarsPadding())
                .padding(8.dp)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .onSizeChanged { height = it.height }
                // An offset, not a layer, so the glass samples what is really behind it.
                .offset {
                    val hidden = (1f - state.progress.value).coerceAtLeast(0f)
                    val travel = if (height == 0) 10_000 else (hidden * height * 1.2f).roundToInt()
                    IntOffset(0, if (fromTop) -travel else travel)
                }
                .semantics { paneTitle = "Page panel" },
            cornerRadius = Evo.glass.corner(32.dp),
            backdrop = backdrop,
            minFill = if (backdrop != null) 0.55f else 0.92f,
        ) {
            Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                PanelContent(
                    state, drag, fromTop,
                    onFind = onFind, onSite = onSite, onTabs = onTabs, onNewTab = onNewTab,
                )
            }
        }
    }
}

@Composable
private fun PanelContent(
    state: PanelState,
    drag: androidx.compose.foundation.gestures.DraggableState,
    fromTop: Boolean,
    onFind: () -> Unit,
    onSite: () -> Unit,
    onTabs: () -> Unit,
    onNewTab: () -> Unit,
) {
    val scope = app
    val vm = scope.vm
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val page by vm.page.collectAsStateWithLifecycle()
    val bookmarks by scope.container.bookmarks.all.collectAsStateWithLifecycle(emptyList())
    val tab = tabs.selected
    val url = tab?.url.orEmpty()
    val onPage = !UrlDisplay.isNewTab(url) && url.startsWith("http")
    val bookmarked = onPage && bookmarks.any { it.url == url }

    fun close(action: () -> Unit) {
        state.close()
        action()
    }

    Column(
        Modifier.fillMaxWidth().draggable(
            drag,
            Orientation.Vertical,
            onDragStarted = { state.grab() },
            onDragStopped = { velocity ->
                val closing = if (fromTop) -velocity else velocity
                if (state.progress.value < 0.7f || closing > 1_000f) state.close() else state.release(true, 0f)
            },
        ),
    ) {
        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.width(38.dp).height(5.dp).clip(CircleShape).background(Evo.colors.text.copy(alpha = 0.2f)))
        }
        if (onPage) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                SiteBadge(url, page.title, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        UrlDisplay.titleOr(page.title, url), style = Evo.type.label, color = Evo.colors.text,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        UrlDisplay.hostLabel(url), style = Evo.type.caption, color = Evo.colors.textMuted,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                EvoIconButton(Glyphs.Shield, "Open site settings", { close(onSite) })
            }
        }
    }

    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val each = Modifier.weight(1f)
        if (onPage) {
            QuickAction(Glyphs.Reload, "Reload", each) { close(vm::reload) }
            QuickAction(Glyphs.Share, "Share", each) { close { scope.activity.shareText(url, page.title) } }
            QuickAction(
                if (bookmarked) Glyphs.BookmarkFilled else Glyphs.Bookmark,
                if (bookmarked) "Saved" else "Save",
                each,
                highlighted = bookmarked,
            ) { vm.toggleBookmark() }
            QuickAction(Glyphs.FindInPage, "Find", each) { close(onFind) }
            val readable = tab != null && vm.readerAvailable[tab.id] == true
            QuickAction(Glyphs.TextSize, "Reader", each, enabled = readable) { close { scope.nav.open(Screen.Reader()) } }
        } else {
            QuickAction(Glyphs.Private, "Private", each) { close { vm.newTab(private = true) } }
            QuickAction(Glyphs.Bookmark, "Bookmarks", each) { close { scope.nav.open(Screen.Bookmarks) } }
            QuickAction(Glyphs.History, "History", each) { close { scope.nav.open(Screen.History) } }
            QuickAction(Glyphs.Download, "Downloads", each) { close { scope.nav.open(Screen.Downloads) } }
            QuickAction(Glyphs.Settings, "Settings", each) { close { scope.nav.open(Screen.Settings()) } }
        }
    }

    Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        SectionHeader(if (tabs.privateMode) "Private tabs" else "Open tabs", Modifier.weight(1f))
        EvoButton("All tabs", { close(onTabs) }, emphasis = ButtonEmphasis.PLAIN)
    }
    val open = tabs.visibleTabs
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (open.indexOfFirst { it.id == tabs.selectedId } - 1).coerceAtLeast(0))
    LazyRow(
        state = list,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(open, key = { it.id }) { item ->
            PanelTab(item, item.id == tabs.selectedId, vm.thumbnails[item.id]) { close { vm.select(item.id) } }
        }
        item(key = "new-tab") { NewTabCard { close(onNewTab) } }
    }
}

@Composable
private fun QuickAction(
    glyph: Glyph,
    label: String,
    modifier: Modifier,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(Evo.glass.corner(18.dp)))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val tint = if (highlighted) Evo.colors.accent else Evo.colors.text
        Box(Modifier.size(48.dp).clip(CircleShape).background(Evo.colors.text.copy(alpha = 0.07f)), contentAlignment = Alignment.Center) {
            EvoIcon(glyph, null, tint = if (enabled) tint else tint.copy(alpha = 0.3f), size = 20.dp)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label, style = Evo.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (enabled) Evo.colors.text else Evo.colors.textMuted.copy(alpha = 0.5f),
        )
    }
}

@Composable
private fun PanelTab(tab: Tab, selected: Boolean, thumbnail: Bitmap?, onClick: () -> Unit) {
    val newTab = UrlDisplay.isNewTab(tab.url)
    val title = if (newTab) "New tab" else UrlDisplay.titleOr(tab.title, tab.url)
    val shape = RoundedCornerShape(Evo.glass.corner(16.dp))
    Column(
        Modifier
            .width(104.dp)
            .clip(shape)
            .background(Evo.colors.surfaceRaised.copy(alpha = 0.85f))
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) (if (tab.isPrivate) Evo.colors.privateAccent else Evo.colors.accent) else Evo.colors.outline,
                shape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = "Switch to $title"
                this.selected = selected
            },
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.8f).background(Evo.colors.background), contentAlignment = Alignment.Center) {
            if (thumbnail != null) {
                Image(
                    thumbnail.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize(),
                )
            } else {
                SiteBadge(tab.url, if (newTab) "E" else title, size = 40.dp)
            }
        }
        Text(
            title, style = Evo.type.caption, color = Evo.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun NewTabCard(onClick: () -> Unit) {
    val shape = RoundedCornerShape(Evo.glass.corner(16.dp))
    Column(
        Modifier
            .width(104.dp)
            .clip(shape)
            .border(1.dp, Evo.colors.outline, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Open a new tab" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.8f), contentAlignment = Alignment.Center) {
            EvoIcon(Glyphs.Plus, null, tint = Evo.colors.textMuted, size = 26.dp)
        }
        Text("New tab", style = Evo.type.caption, color = Evo.colors.textMuted, modifier = Modifier.padding(vertical = 6.dp))
    }
}
