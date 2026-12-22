package `in`.evorez.browser.ui.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.design.Chip
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoSlider
import `in`.evorez.browser.design.EvoSwitch
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.ScreenScaffold
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.settingsState

internal typealias Update = ((BrowserSettings) -> BrowserSettings) -> Unit

private class Page(
    val id: String,
    val title: String,
    val summary: String,
    val glyph: Glyph,
    /** Lays itself out instead of scrolling as one column, to keep something in view. */
    val pinned: Boolean = false,
    val content: @Composable ColumnScope.(BrowserSettings, Update) -> Unit,
)

private val pages = listOf(
    Page("appearance", "Appearance", "Themes, glass, toolbar, type and motion", Glyphs.Palette, pinned = true) { s, u -> AppearancePage(s, u) },
    Page("home", "Home page", "Greeting, wallpaper and sections", Glyphs.Home) { s, u -> HomeSettings(s, u) },
    Page("gestures", "Gestures and navigation", "Swipes, one-handed use and tabs", Glyphs.Forward) { s, u -> GestureSettings(s, u) },
    Page("search", "Search", "Search engine and suggestions", Glyphs.Search) { s, u -> SearchSettings(s, u) },
    Page("privacy", "Privacy and security", "Protection level, locks and clearing data", Glyphs.ShieldCheck) { s, u -> PrivacySettings(s, u) },
    Page("blocking", "Content blocking", "Filter lists, rules and allowed sites", Glyphs.Filter) { s, u -> BlockingSettings(s, u) },
    Page("sites", "Site permissions", "Camera, microphone, location and site data", Glyphs.Lock) { s, u -> SitePermissionSettings(s, u) },
    Page("dns", "Secure DNS", "Encrypted DNS for EVO, and Android's Private DNS", Glyphs.Server) { s, u -> DnsSettings(s, u) },
    Page("downloads", "Downloads", "Location and confirmation", Glyphs.Download) { s, u -> DownloadSettings(s, u) },
    Page("media", "Media", "Picture-in-picture and background play", Glyphs.Play) { s, u -> MediaSettings(s, u) },
    Page("advanced", "Performance and advanced", "Memory, JavaScript and user agent", Glyphs.Settings) { s, u -> AdvancedSettings(s, u) },
    Page("backup", "Backup and restore", "Export or import your data", Glyphs.Upload) { s, u -> BackupSettings(s, u) },
    Page("about", "About EVO", "Version, engine and licences", Glyphs.Info) { s, u -> AboutSettings(s, u) },
)

@Composable
fun SettingsScreen(page: String?) {
    val scope = app
    val settings = settingsState()
    val current = pages.firstOrNull { it.id == page }
    val update: Update = { transform -> scope.container.updateSettings(transform) }
    ScreenScaffold(current?.title ?: "Settings", onBack = { scope.nav.back() }) {
        if (current?.pinned == true) {
            current.content(this, settings, update)
            return@ScreenScaffold
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            if (current != null) {
                current.content(this, settings, update)
            } else {
                DefaultBrowserRow()
                pages.forEach { entry ->
                    ListRow(
                        entry.title, subtitle = entry.summary, glyph = entry.glyph, glyphTint = Evo.colors.accent,
                        onClick = { scope.nav.open(Screen.Settings(entry.id)) },
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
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

/** A title with a horizontally scrolling set of choices. */
@Composable
internal fun <T> ChoiceRow(title: String?, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        if (title != null) {
            Text(title, style = Evo.type.body, color = Evo.colors.text)
            Spacer(Modifier.height(6.dp))
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option -> Chip(label(option), option == selected, { onSelect(option) }) }
        }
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
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(title, style = Evo.type.body, color = Evo.colors.text, modifier = Modifier.weight(1f))
            Text(format(current), style = Evo.type.caption, color = Evo.colors.textMuted)
        }
        EvoSlider(current, { current = it }, range, title, onFinished = { onCommit(current) })
    }
}

@Composable
internal fun Note(text: String) {
    Text(text, style = Evo.type.caption, color = Evo.colors.textMuted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
}

internal fun Enum<*>.label(): String = name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
