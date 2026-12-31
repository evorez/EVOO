package `in`.evorez.browser.ui.settings

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import `in`.evorez.browser.design.rememberBackdrop
import `in`.evorez.browser.design.backdropSource
import `in`.evorez.browser.design.LocalCardColor
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.CompositionLocalProvider
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import `in`.evorez.browser.R
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.CheckRow
import `in`.evorez.browser.design.EmptyState
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoPalette.Tiles
import `in`.evorez.browser.design.EvoSlider
import `in`.evorez.browser.design.EvoSwitch
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.GroupedList
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.MenuRow
import `in`.evorez.browser.design.ScreenScaffold
import `in`.evorez.browser.design.settingsElasticScroll
import `in`.evorez.browser.design.SectionFooter
import `in`.evorez.browser.design.SegmentedControl
import `in`.evorez.browser.design.cell
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.settingsState

internal typealias Update = ((BrowserSettings) -> BrowserSettings) -> Unit

private class Page(
    val id: String,
    val title: String,
    val glyph: Glyph,
    val tile: Color,
    /** EVO2-19: show the official Evo mark instead of a generic glyph tile. */
    val logo: Boolean = false,
    /** Lays itself out instead of scrolling as one column, to keep something in view. */
    val pinned: Boolean = false,
    val content: @Composable (BrowserSettings, Update) -> Unit,
)

private val pages = listOf(
    Page("appearance", "Appearance", Glyphs.Palette, Tiles.Blue, pinned = true) { s, u -> AppearancePage(s, u) },
    Page("home", "Home page", Glyphs.Home, Tiles.Orange) { s, u -> HomeSettings(s, u) },
    Page("gestures", "Gestures and navigation", Glyphs.Swipe, Tiles.Indigo) { s, u -> GestureSettings(s, u) },
    Page("search", "Search", Glyphs.Search, Tiles.Grey) { s, u -> SearchSettings(s, u) },
    Page("toolbar", "Toolbar", Glyphs.Menu, Tiles.Indigo) { s, u -> ToolbarMenuSettings(s, u) },
    Page("downloads", "Downloads", Glyphs.Download, Tiles.Sky) { s, u -> DownloadSettings(s, u) },
    Page("media", "Media", Glyphs.Play, Tiles.Pink) { s, u -> MediaSettings(s, u) },
    Page("privacy", "Privacy and security", Glyphs.ShieldCheck, Tiles.Blue) { s, u -> PrivacySettings(s, u) },
    Page("profiles", "Profiles", Glyphs.Layers, Tiles.Indigo) { s, u -> ProfilesSettings(s, u) },
    Page("blocking", "Evo Shield", Glyphs.Filter, Tiles.Red) { s, u -> BlockingSettings(s, u) },
    Page("passwords", "Passwords", Glyphs.Key, Tiles.Blue) { s, u -> PasswordSettings(s, u) },
    Page("sites", "Site permissions", Glyphs.Lock, Tiles.Green) { s, u -> SitePermissionSettings(s, u) },
    Page("advanced", "Performance and advanced", Glyphs.Settings, Tiles.Grey) { s, u -> AdvancedSettings(s, u) },
    Page("backup", "Backup and restore", Glyphs.Upload, Tiles.Purple) { s, u -> BackupSettings(s, u) },
    Page("wallet", "Evo Wallet", Glyphs.Wallet, Tiles.Purple) { _, _ -> WalletSettings() },
    Page("about", "About EVO", Glyphs.Star, Tiles.Black, logo = true) { s, u -> AboutSettings(s, u) },
)

/** Where a new card starts in the list: looks, browsing, privacy, the rest. */
private val GROUP_STARTS = setOf(0, 3, 7, 11)

@Composable
fun SettingsScreen(page: String?) {
    val scope = app
    val settings = settingsState()
    val current = pages.firstOrNull { it.id == page }
    val update: Update = { transform -> scope.container.updateSettings(transform) }
    // Settings search (index only): the magnifier at the right of the header
    // opens it; typing filters every setting, and a result opens its page.
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    // EVO4-34: every destination (root list, each page, search results)
    // keeps its own scroll position across navigation — gesture Back and
    // toolbar Back alike — instead of every return landing at the top.
    val hostScrollKey = if (searching) "search" else page ?: "root"
    val hostScroll = rememberSaveable(hostScrollKey, saver = ScrollState.Saver) { ScrollState(0) }
    val focusRequester = remember { FocusRequester() }
    val context = LocalContext.current
    val rootView = LocalView.current
    fun closeSearch() {
        searching = false
        query = ""
    }
    BackHandler(enabled = searching) { closeSearch() }
    LaunchedEffect(searching) {
        if (searching) {
            focusRequester.requestFocus()
            val imm = context.getSystemService(InputMethodManager::class.java)
            imm?.showSoftInput(rootView.findFocus() ?: rootView, InputMethodManager.SHOW_IMPLICIT)
        }
    }
    ScreenScaffold(
        current?.title ?: "Settings",
        onBack = { if (searching) closeSearch() else scope.nav.back() },
        headerContent = if (searching && current == null) {
            {
                EvoTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search settings",
                    modifier = Modifier.padding(horizontal = 52.dp),
                    glyph = Glyphs.Search,
                    focusRequester = focusRequester,
                    trailing = if (query.isNotEmpty()) {
                        { EvoIconButton(Glyphs.Close, "Clear search", onClick = { query = "" }) }
                    } else null,
                )
            }
        } else null,
        actions = if (current == null) {
            {
                EvoIconButton(
                    if (searching) Glyphs.Close else Glyphs.Search,
                    if (searching) "Close search" else "Search settings",
                    onClick = { if (searching) closeSearch() else searching = true },
                )
            }
        } else null,
    ) {
        if (current?.pinned == true) {
            current.content(settings, update)
            return@ScreenScaffold
        }
        // EVO2-26: with Apply to Settings on (and no High Contrast/Lite), the
        // user's glass config tints these cards over one soft backdrop —
        // a single screen-level backdrop, never per-card live captures.
        val settingsGlass = settings.applyGlassToSettings && !settings.highContrast && !settings.liteMode
        val settingsCardColor = if (settingsGlass) {
            val tinted = androidx.compose.ui.graphics.lerp(
                Evo.colors.surface, Evo.glass.tint, Evo.glass.tintAlpha,
            )
            tinted.copy(alpha = (0.45f + Evo.glass.fill * 0.45f).coerceIn(0.45f, 0.95f))
        } else null
        Box(Modifier.weight(1f).settingsElasticScroll()) {
        if (settingsGlass) SettingsGlassBackdrop()
        CompositionLocalProvider(LocalCardColor provides settingsCardColor) {
        GroupedList(
            Modifier.fillMaxSize().verticalScroll(hostScroll).navigationBarsPadding().imePadding(),
        ) {
            when {
                searching && current == null -> SettingsSearchContent(
                    query = query,
                    onOpen = { entry ->
                        closeSearch()
                        scope.nav.open(Screen.Settings(entry.page))
                    },
                )
                current != null -> current.content(settings, update)
                else -> {
                    GroupBreak(8.dp)
                    DefaultBrowserRow()
                    pages.forEachIndexed { index, entry ->
                        if (index in GROUP_STARTS) GroupBreak()
                        ListRow(
                            entry.title, glyph = entry.glyph, tile = entry.tile, opensPage = true,
                            leading = if (entry.logo) {{
                                Image(
                                    painterResource(R.drawable.evo_logo),
                                    contentDescription = null,
                                    modifier = Modifier.size(30.dp),
                                    contentScale = ContentScale.Fit,
                                )
                            }} else null,
                            onClick = { scope.nav.open(Screen.Settings(entry.id)) },
                        )
                    }
                }
            }
            GroupBreak(32.dp)
        }
        }
        }
    }
}

/** The soft colour field Settings glass cards float over (EVO2-26). */
@Composable
private fun SettingsGlassBackdrop() {
    val background = rememberBackdrop()
    Box(
        Modifier.fillMaxSize().backdropSource(background)
            .background(
                Brush.linearGradient(
                    listOf(
                        Evo.colors.surfaceRaised,
                        Evo.colors.background,
                        Evo.colors.accent.copy(alpha = 0.16f),
                    ),
                ),
            ),
    )
}

/** One searchable setting: its row label, the page it lives on, and extra words it answers to. */
private data class SettingsEntry(
    val label: String,
    val page: String,
    val keywords: String = "",
    val isPage: Boolean = false,
)

private val settingsIndex: List<SettingsEntry> = listOf(
    // Pages first: they are what an empty query offers.
    SettingsEntry("Appearance", "appearance", "theme dark light colour color glass blur motion address bar tab bar tabs style font size", isPage = true),
    SettingsEntry("Home page", "home", "new tab start page greeting background photo wallpaper clock", isPage = true),
    SettingsEntry("Gestures and navigation", "gestures", "swipe double tap pull refresh edge back forward hide address bar", isPage = true),
    SettingsEntry("Search", "search", "search engine google bing duckduckgo default suggestions", isPage = true),
    SettingsEntry("Toolbar", "toolbar", "toolbar buttons menu shortcuts customize items hidden", isPage = true),
    SettingsEntry("Downloads", "downloads", "download folder save location ask files downloading", isPage = true),
    SettingsEntry("Media", "media", "video background play picture in picture pip floating landscape", isPage = true),
    SettingsEntry("Privacy and security", "privacy", "private tabs incognito lock cookies tracking https clear data do not track screenshots clipboard protection dns", isPage = true),
    SettingsEntry("Profiles", "profiles", "switch profile accounts multi profile new profile", isPage = true),
    SettingsEntry("Evo Shield", "blocking", "trackers tracking filters update lists", isPage = true),
    SettingsEntry("Site permissions", "sites", "camera microphone location permissions site settings ask block allow", isPage = true),
    SettingsEntry("Performance and advanced", "advanced", "performance battery saver refresh rate reset settings speed memory javascript user agent", isPage = true),
    SettingsEntry("Backup and restore", "backup", "backup export import restore encrypted file save load", isPage = true),
    SettingsEntry("Evo Wallet", "wallet", "web3 ethereum crypto seed phrase dapp connect wallet evo", isPage = true),
    SettingsEntry("About EVO", "about", "version legal terms privacy policy copyright telegram website credits", isPage = true),
    // Individual settings, by their row labels.
    SettingsEntry("Darken light websites", "appearance", "dark mode invert light pages night"),
    SettingsEntry("High contrast", "appearance", "contrast accessibility"),
    SettingsEntry("Liquid glass", "appearance", "glass blur transparency frosted"),
    SettingsEntry("Interface size", "appearance", "ui scale density size display"),
    SettingsEntry("Text size", "appearance", "font size readability"),
    SettingsEntry("Address bar", "appearance", "address bar style floating alignment position top bottom"),
    SettingsEntry("Theme", "appearance", "light dark system mode slider obsidian"),
    SettingsEntry("Tab bar", "appearance", "tab bar pill strip position height tabs"),
    SettingsEntry("Tab overview", "appearance", "tab rail grid list overview style tabs"),
    SettingsEntry("Animation", "appearance", "motion animations transitions"),
    SettingsEntry("Haptic feedback", "appearance", "vibration haptics touch feedback"),
    SettingsEntry("Fullscreen mode", "media", "immersive fullscreen hide bars video"),
    SettingsEntry("Always allow zoom", "appearance", "pinch zoom page zoom"),
    SettingsEntry("Greeting", "home", "new tab greeting clock time of day"),
    SettingsEntry("Background", "home", "photo wallpaper image background"),
    SettingsEntry("Accent colour", "appearance", "accent color colour theme"),
    SettingsEntry("Restore tabs when EVO opens", "appearance", "startup restore session reopen tabs"),
    SettingsEntry("Tab limit", "appearance", "max tabs maximum tabs free up tabs"),
    SettingsEntry("Swipe sideways to switch tabs", "gestures", "switch tabs gesture"),
    SettingsEntry("Swipe down to hide the address bar", "gestures", "hide address bar collapse scrolling gesture"),
    SettingsEntry("Pull down to refresh", "gestures", "refresh reload gesture"),
    SettingsEntry("Swipe from the edge to go back or forward", "gestures", "edge swipe back forward history"),
    SettingsEntry("Double tap", "gestures", "double tap action zoom"),
    SettingsEntry("Add a search engine", "search", "custom search engine new google bing duckduckgo"),
    SettingsEntry("Ask before downloading", "downloads", "download prompt ask every time confirm"),
    SettingsEntry("Downloads folder", "downloads", "save folder location storage"),
    SettingsEntry("Picture-in-picture when leaving", "media", "pip floating video minimize home"),
    SettingsEntry("Play in the background", "media", "background audio music video keep playing"),
    SettingsEntry("Turn wide videos to landscape", "media", "landscape fullscreen video rotate wide"),
    SettingsEntry("Protection", "privacy", "standard balanced strict custom https level"),
    SettingsEntry("HTTPS", "privacy", "https upgrade secure only encrypted mode"),
    SettingsEntry("Privacy dashboard", "privacy", "dashboard report trackers blocked"),
    SettingsEntry("Ask sites not to track", "privacy", "do not track dnt global privacy control gpc signal"),
    SettingsEntry("Lock EVO", "privacy", "app lock fingerprint face screen lock unlock"),
    SettingsEntry("Lock private tabs", "privacy", "private tab lock ask to unlock returning pin biometric"),
    SettingsEntry("Block screenshots of private tabs", "privacy", "screenshots screen capture recent apps private"),
    SettingsEntry("Passwords", "passwords", "password passwords login sign in save fill vault credentials"),
    SettingsEntry("Hide private copies from clipboard previews", "privacy", "clipboard copy previews sensitive private"),
    SettingsEntry("Clear browsing data", "privacy", "delete history cookies cache data clear on exit forget"),
    SettingsEntry("DNS-over-HTTPS", "privacy", "doh dns encrypted resolver evo dns"),
    SettingsEntry("DNS-over-TLS", "privacy", "dot dns encrypted resolver evo dns"),
    SettingsEntry("Android Private DNS", "privacy", "private dns system dns hostname android"),
    SettingsEntry("Block trackers", "privacy", "trackers tracking block"),
    SettingsEntry("Block pop-ups", "blocking", "popups pop ups windows block"),
    SettingsEntry("Block third-party cookies", "blocking", "cookies third party cross site"),
    SettingsEntry("Block third-party scripts", "blocking", "scripts third party"),
    SettingsEntry("Block third-party frames", "blocking", "frames embeds iframes third party"),
    SettingsEntry("Cosmetic filtering", "blocking", "cosmetic hide elements sponsored"),
    SettingsEntry("Hide empty ad spaces", "blocking", "empty spaces placeholders gaps cosmetic"),
    SettingsEntry("Remove tracking parameters from links", "blocking", "strip tracking parameters utm links clean url"),
    SettingsEntry("Update automatically", "blocking", "auto update lists refresh automatic tracker"),
    SettingsEntry("Camera", "sites", "camera permission default ask block"),
    SettingsEntry("Microphone", "sites", "microphone mic permission default"),
    SettingsEntry("Location", "sites", "location gps permission default"),
    SettingsEntry("Performance", "advanced", "battery saver balanced highest speed preset memory tabs loaded"),
    SettingsEntry("Refresh rate", "advanced", "120hz smoothness display screen hertz"),
    SettingsEntry("JavaScript", "advanced", "js scripts enable disable websites pages"),
    SettingsEntry("User agent", "advanced", "desktop site user agent browser identity linux mac iphone"),
    SettingsEntry("Reset all settings", "advanced", "factory reset defaults erase settings"),
    SettingsEntry("Export backup", "backup", "save backup file encrypted include history tabs"),
    SettingsEntry("Import a backup", "backup", "restore backup replace settings load file"),
    SettingsEntry("New profile", "profiles", "create profile add profile another profile"),
    SettingsEntry("Switch profile", "profiles", "tap to switch change active profile"),
    SettingsEntry("Evo Wallet", "wallet", "create wallet seed recovery phrase import ethereum"),
    SettingsEntry("Connected sites", "wallet", "dapp connections approvals disconnect sites"),
    SettingsEntry("Lock wallet", "wallet", "lock vault sign out wallet"),
    SettingsEntry("Privacy policy", "about", "legal privacy policy document read"),
    SettingsEntry("Terms of use", "about", "legal terms conditions eula read"),
)

/** Entries matching [query] by label, keywords or page title; an empty query offers the pages. */
private fun searchSettingsIndex(query: String): List<SettingsEntry> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return settingsIndex.filter { it.isPage }
    fun pageTitle(pageId: String) = pages.firstOrNull { it.id == pageId }?.title.orEmpty().lowercase()
    return settingsIndex.filter { entry ->
        entry.label.lowercase().contains(q) || entry.keywords.contains(q) || pageTitle(entry.page).contains(q)
    }
}

/**
 * Live results under the in-header search field. The field itself lives in
 * the scaffold header (see SettingsScreen) so opening search never swaps
 * the screen body; this is only the results list.
 */
@Composable
private fun SettingsSearchContent(
    query: String,
    onOpen: (SettingsEntry) -> Unit,
) {
    GroupBreak(8.dp)
    val results = remember(query) { searchSettingsIndex(query) }
    if (results.isEmpty()) {
        EmptyState(Glyphs.Search, "No results", "Nothing matches \u201C$query\u201D. Try another word.")
    } else {
        results.forEach { entry ->
            val entryPage = pages.first { it.id == entry.page }
            ListRow(
                entry.label,
                subtitle = if (entry.isPage) null else entryPage.title,
                glyph = entryPage.glyph,
                tile = entryPage.tile,
                opensPage = true,
                onClick = { onOpen(entry) },
            )
        }
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    subtitle: String? = null,
    value: String? = null,
    enabled: Boolean = true,
) {
    ListRow(
        title, subtitle = subtitle, value = value, enabled = enabled, onClick = { onChange(!checked) },
        trailing = { EvoSwitch(checked, null, enabled = enabled, label = title) },
    )
}

/**
 * Pick one of [options]: segments when they fit on a line, a menu when they don't, and a list with
 * a tick when there is no title to hang the menu on.
 */
@Composable
internal fun <T> ChoiceRow(title: String?, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    val names = options.map(label)
    when {
        title == null -> options.forEachIndexed { index, option -> CheckRow(names[index], option == selected, { onSelect(option) }) }
        options.size in 2..4 && names.all { it.length * options.size <= 36 } ->
            Column(Modifier.cell().fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(title, style = Evo.type.body, color = Evo.colors.text)
                Spacer(Modifier.height(10.dp))
                SegmentedControl(options.zip(names), selected, onSelect)
            }
        else -> MenuRow(title, options, selected, label, onSelect)
    }
}

/** Commits when the drag ends, so settings aren't written on every frame. */
@Composable
internal fun SliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: (Float) -> String,
    onCommit: (Float) -> Unit,
) {
    var current by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.cell().fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 11.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(title, style = Evo.type.body, color = Evo.colors.text, modifier = Modifier.weight(1f))
            Text(format(current), style = Evo.type.body, color = Evo.colors.textMuted)
        }
        EvoSlider(current, { current = it }, range, title, onFinished = { onCommit(current) })
    }
}

@Composable
internal fun Note(text: String) {
    SectionFooter(text)
}

internal fun Enum<*>.label(): String = name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
