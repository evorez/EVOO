package `in`.evorez.browser.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.design.CheckRow
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoPalette.Tiles
import `in`.evorez.browser.design.EvoSlider
import `in`.evorez.browser.design.EvoSwitch
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.GroupedList
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.MenuRow
import `in`.evorez.browser.design.ScreenScaffold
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
    Page("blocking", "EVO Ad Blocker", Glyphs.Filter, Tiles.Red) { s, u -> BlockingSettings(s, u) },
    Page("sites", "Site permissions", Glyphs.Lock, Tiles.Green) { s, u -> SitePermissionSettings(s, u) },
    Page("advanced", "Performance and advanced", Glyphs.Settings, Tiles.Grey) { s, u -> AdvancedSettings(s, u) },
    Page("backup", "Backup and restore", Glyphs.Upload, Tiles.Purple) { s, u -> BackupSettings(s, u) },
    Page("wallet", "Wallet", Glyphs.Wallet, Tiles.Purple) { _, _ -> WalletSettings() },
    Page("about", "About EVO", Glyphs.Info, Tiles.Black) { s, u -> AboutSettings(s, u) },
)

/** Where a new card starts in the list: looks, browsing, privacy, the rest. */
private val GROUP_STARTS = setOf(0, 3, 7, 11)

@Composable
fun SettingsScreen(page: String?) {
    val scope = app
    val settings = settingsState()
    val current = pages.firstOrNull { it.id == page }
    val update: Update = { transform -> scope.container.updateSettings(transform) }
    ScreenScaffold(current?.title ?: "Settings", onBack = { scope.nav.back() }) {
        if (current?.pinned == true) {
            current.content(settings, update)
            return@ScreenScaffold
        }
        GroupedList(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            if (current != null) {
                current.content(settings, update)
            } else {
                GroupBreak(8.dp)
                DefaultBrowserRow()
                pages.forEachIndexed { index, entry ->
                    if (index in GROUP_STARTS) GroupBreak()
                    ListRow(
                        entry.title, glyph = entry.glyph, tile = entry.tile, opensPage = true,
                        onClick = { scope.nav.open(Screen.Settings(entry.id)) },
                    )
                }
            }
            GroupBreak(32.dp)
        }
    }
}

@Composable
internal fun SwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    ListRow(
        title, subtitle = subtitle, enabled = enabled, onClick = { onChange(!checked) },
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
