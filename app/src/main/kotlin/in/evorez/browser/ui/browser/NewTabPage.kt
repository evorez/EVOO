package `in`.evorez.browser.ui.browser

import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.design.Backdrop
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.design.backdropSource
import `in`.evorez.browser.design.rememberBackdrop
import `in`.evorez.browser.model.HomeSection
import `in`.evorez.browser.model.QuickLink
import `in`.evorez.browser.navigation.Omnibox
import `in`.evorez.browser.navigation.OmniboxResult
import `in`.evorez.browser.navigation.SearchEngines
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.SiteBadge
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.settingsState
import java.io.File
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [topInset] and [bottomInset] are room for a toolbar floating over the page. */
@Composable
fun NewTabPage(onSearch: () -> Unit, topInset: Dp = 0.dp, bottomInset: Dp = 0.dp) {
    val scope = app
    val tabs by scope.vm.tabs.collectAsStateWithLifecycle()
    if (tabs.privateMode) {
        PrivateHome(onSearch, topInset, bottomInset)
        return
    }
    val settings = settingsState()
    val bookmarks by scope.container.bookmarks.all.collectAsStateWithLifecycle(emptyList())
    val frequent by remember { scope.container.history.frequent(8) }.collectAsStateWithLifecycle(emptyList())
    val stats by scope.container.stats.daily.collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf<QuickLink?>(null) }
    var adding by remember { mutableStateOf(false) }

    // The wallpaper is the only content behind this page's glass, so it is what gets blurred.
    val wallpaper = rememberBackdrop()
    val backdrop = wallpaper.takeIf { settings.wallpaperFile != null }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().backdropSource(wallpaper)) { Wallpaper(settings.wallpaperFile) }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(36.dp + topInset))
            val sections = (settings.homeSections + HomeSection.entries).distinct().filter { it !in settings.hiddenHomeSections }
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                for (section in sections) {
                    when (section) {
                        HomeSection.GREETING -> Greeting(settings.greeting)
                        HomeSection.SEARCH -> SearchPill(onSearch, backdrop)
                        HomeSection.SHORTCUTS -> {
                            SectionHeader("Shortcuts")
                            TileGrid(
                                settings.shortcuts.map { link ->
                                    Tile(link.title, link.url, onClick = { scope.vm.load(link.url) }, onLongClick = { editing = link })
                                } + Tile("Add", "", glyph = Glyphs.Plus, onClick = { adding = true }),
                            )
                        }
                        HomeSection.FAVORITES -> {
                            val favorites = bookmarks.filter { it.favorite && !it.isFolder && it.url != null }.take(8)
                            if (favorites.isNotEmpty()) {
                                SectionHeader("Favourites")
                                TileGrid(favorites.map { Tile(it.title, it.url.orEmpty(), onClick = { scope.vm.load(it.url.orEmpty()) }) })
                            }
                        }
                        HomeSection.FREQUENT -> if (frequent.isNotEmpty()) {
                            SectionHeader("Frequently visited")
                            TileGrid(
                                frequent.map { site ->
                                    Tile(UrlDisplay.titleOr(site.title, site.url), site.url, onClick = { scope.vm.load(site.url) })
                                },
                            )
                        }
                        HomeSection.RECENTLY_CLOSED -> {
                            val closed = tabs.recentlyClosed.filter { !it.tab.isPrivate && !UrlDisplay.isNewTab(it.tab.url) }.take(3)
                            if (closed.isNotEmpty()) {
                                SectionHeader("Recently closed")
                                closed.forEach { item ->
                                    Row(
                                        Modifier.fillMaxWidth().clip(RoundedCornerShape(Evo.glass.corner(18.dp)))
                                            .clickable(role = Role.Button) { scope.vm.reopenClosed(item.tab.id) }
                                            .padding(horizontal = 8.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        SiteBadge(item.tab.url, item.tab.title, size = 32.dp)
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            UrlDisplay.titleOr(item.tab.title, item.tab.url), style = Evo.type.label,
                                            color = Evo.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        HomeSection.PRIVACY_STATS -> PrivacySummary(
                            ads = stats.sumOf { it.adsBlocked },
                            trackers = stats.sumOf { it.trackersBlocked },
                            upgrades = stats.sumOf { it.httpsUpgrades },
                            onClick = { scope.nav.open(Screen.Privacy) },
                            backdrop = backdrop,
                        )
                    }
                }
                Spacer(Modifier.height(32.dp + bottomInset))
            }
        }
    }

    if (adding) {
        ShortcutDialog(null, onDismiss = { adding = false }) { link ->
            scope.container.updateSettings { it.copy(shortcuts = it.shortcuts + link) }
            adding = false
        }
    }
    editing?.let { current ->
        ShortcutDialog(
            current,
            onDismiss = { editing = null },
            onRemove = {
                scope.container.updateSettings { it.copy(shortcuts = it.shortcuts - current) }
                editing = null
            },
        ) { link ->
            scope.container.updateSettings { s -> s.copy(shortcuts = s.shortcuts.map { if (it == current) link else it }) }
            editing = null
        }
    }
}

@Composable
private fun Wallpaper(fileName: String?) {
    if (fileName == null) return
    val context = LocalContext.current
    val image by produceState<android.graphics.Bitmap?>(null, fileName) {
        value = withContext(Dispatchers.IO) {
            val file = File(context.filesDir, fileName)
            if (file.isFile) BitmapFactory.decodeFile(file.path) else null
        }
    }
    image?.let { bitmap ->
        Image(bitmap.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Evo.colors.background.copy(alpha = 0.55f)))
    }
}

@Composable
private fun Greeting(custom: String) {
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greeting = custom.ifBlank {
        when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Good night"
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("EVO", style = Evo.type.wordmark, color = Evo.colors.text, modifier = Modifier.semantics { heading() })
        Text(greeting, style = Evo.type.title, color = Evo.colors.textMuted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun SearchPill(onSearch: () -> Unit, backdrop: Backdrop?) {
    val settings = settingsState()
    GlassSurface(Modifier.fillMaxWidth().padding(vertical = 14.dp), backdrop = backdrop) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Search", onClick = onSearch)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EvoIcon(Glyphs.Search, null, tint = Evo.colors.textMuted, size = 20.dp)
            Spacer(Modifier.width(12.dp))
            Text(
                "Search with ${SearchEngines.selected(settings).name} or enter address",
                style = Evo.type.body, color = Evo.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private class Tile(
    val title: String,
    val url: String,
    val glyph: Glyph? = null,
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)? = null,
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun TileGrid(tiles: List<Tile>) {
    FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = 4, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        tiles.forEach { tile ->
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(Evo.glass.corner(20.dp)))
                    .combinedClickable(role = Role.Button, onClick = tile.onClick, onLongClick = tile.onLongClick)
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (tile.glyph != null) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(Evo.colors.text.copy(alpha = 0.06f)), Alignment.Center) {
                        EvoIcon(tile.glyph, null, tint = Evo.colors.textMuted)
                    }
                } else {
                    SiteBadge(tile.url, tile.title, size = 48.dp)
                }
                Spacer(Modifier.height(6.dp))
                Text(tile.title, style = Evo.type.caption, color = Evo.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        repeat((4 - tiles.size % 4) % 4) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun PrivacySummary(ads: Long, trackers: Long, upgrades: Long, onClick: () -> Unit, backdrop: Backdrop?) {
    SectionHeader("Protection")
    GlassSurface(Modifier.fillMaxWidth(), cornerRadius = Evo.glass.corner(24.dp), shadow = 0.4f, backdrop = backdrop) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open privacy dashboard", onClick = onClick)
                .padding(vertical = 16.dp),
        ) {
            listOf("Ads blocked" to ads, "Trackers blocked" to trackers, "HTTPS upgrades" to upgrades).forEach { (label, value) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("%,d".format(value), style = Evo.type.display, color = Evo.colors.text)
                    Text(label, style = Evo.type.caption, color = Evo.colors.textMuted)
                }
            }
        }
    }
}

@Composable
private fun ShortcutDialog(current: QuickLink?, onDismiss: () -> Unit, onRemove: (() -> Unit)? = null, onSave: (QuickLink) -> Unit) {
    var title by remember { mutableStateOf(current?.title.orEmpty()) }
    var url by remember { mutableStateOf(current?.url.orEmpty()) }
    val settings = settingsState()
    val parsed = remember(url) {
        Omnibox().classify(url, SearchEngines.all(settings), SearchEngines.selected(settings)) as? OmniboxResult.Navigate
    }
    EvoDialog(
        title = if (current == null) "New shortcut" else "Edit shortcut",
        onDismiss = onDismiss,
        confirmText = "Save",
        onConfirm = {
            if (parsed != null) onSave(QuickLink(title.ifBlank { UrlDisplay.hostLabel(parsed.url) }, parsed.url))
        },
    ) {
        EvoTextField(title, { title = it }, "Name")
        Spacer(Modifier.height(8.dp))
        EvoTextField(url, { url = it }, "Web address", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        if (url.isNotBlank() && parsed == null) {
            Text("Enter a web address, like example.com", style = Evo.type.caption, color = Evo.colors.warning)
        }
        if (onRemove != null) {
            Text(
                "Remove shortcut",
                style = Evo.type.label,
                color = Evo.colors.danger,
                modifier = Modifier.clickable(role = Role.Button, onClick = onRemove).padding(vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun PrivateHome(onSearch: () -> Unit, topInset: Dp, bottomInset: Dp) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(56.dp + topInset))
        EvoIcon(Glyphs.Private, null, tint = Evo.colors.privateAccent, size = 44.dp)
        Spacer(Modifier.height(14.dp))
        Text("Private browsing", style = Evo.type.display, color = Evo.colors.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Column(Modifier.widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                "EVO keeps no history, search suggestions or saved session for private tabs.",
                "Private tabs use a separate WebView profile. Its cookies and site data are deleted when the last private tab closes.",
                "Downloads and bookmarks you save stay on your device.",
                "This doesn't make you anonymous: websites, your network and your internet provider can still see your activity.",
            ).forEach { Text(it, style = Evo.type.body, color = Evo.colors.textMuted) }
        }
        SearchPill(onSearch, backdrop = null)
        Spacer(Modifier.height(bottomInset))
    }
}
