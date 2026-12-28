package `in`.evorez.browser.ui.privacy

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.ui.settings.SwitchRow
import `in`.evorez.browser.model.ProtectionLevel
import `in`.evorez.browser.design.EvoPalette
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.GroupedList
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.ScreenScaffold
import `in`.evorez.browser.design.SectionFooter
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.design.cell
import `in`.evorez.browser.model.DailyStats
import `in`.evorez.browser.model.HttpsMode
import `in`.evorez.browser.privacy.ProtectionPolicy
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.settingsState
import java.time.LocalDate
import java.time.format.TextStyle
import kotlinx.coroutines.launch

@Composable
fun PrivacyScreen() {
    val scope = app
    val settings = settingsState()
    val stats by scope.container.stats.daily.collectAsStateWithLifecycle(emptyList())
    val status by scope.container.blocker.status.collectAsStateWithLifecycle()
    val capabilities = scope.container.engine.capabilities
    val toggles = ProtectionPolicy.toggles(settings.protection, settings.customProtection)
    val today = remember { LocalDate.now().toEpochDay() }
    val week = (today - 6..today).map { day -> stats.firstOrNull { it.day == day } ?: DailyStats(day, 0, 0, 0) }

    ScreenScaffold("Privacy", onBack = { scope.nav.back() }) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            GroupedList {
                SwitchRow(
                    "Block ads", toggles.blockAds,
                    { on ->
                        val next = toggles.copy(blockAds = on)
                        scope.container.updateSettings { it.copy(protection = ProtectionLevel.CUSTOM, customProtection = next) }
                    },
                    subtitle = if (toggles.blockAds) "Ads and sponsored content are hidden" else "Ads may appear on pages",
                )
                Row(Modifier.cell().fillMaxWidth().padding(horizontal = 8.dp, vertical = 16.dp)) {
                    val each = Modifier.weight(1f)
                    Total(stats.sumOf { it.adsBlocked }, "ads blocked", EvoPalette.Tiles.Red, each)
                    Total(stats.sumOf { it.trackersBlocked }, "trackers blocked", EvoPalette.Tiles.Blue, each)
                    Total(stats.sumOf { it.httpsUpgrades }, "HTTPS upgrades", EvoPalette.Tiles.Green, each)
                }
                SectionFooter("Counted on this device since statistics were last cleared.")

                SectionHeader("Last 7 days")
                WeekChart(week)

                SectionHeader("Protection: ${settings.protection.name.lowercase().replaceFirstChar { it.uppercase() }}")
                Status("Ad blocking", toggles.blockAds)
                Status("Tracker blocking", toggles.blockTrackers)
                Status("Third-party cookie blocking", toggles.blockThirdPartyCookies)
                Status("Tracking parameter removal", toggles.stripTrackingParams)
                Status(
                    when (toggles.httpsMode) {
                        HttpsMode.HTTPS_ONLY -> "HTTPS only"
                        HttpsMode.HTTPS_FIRST -> "HTTPS first"
                        HttpsMode.OFF -> "HTTPS upgrading"
                    },
                    toggles.httpsMode != HttpsMode.OFF,
                )
                Status("Pop-up blocking", toggles.blockPopups)
                ListRow("Change protection", titleColor = Evo.colors.accent, onClick = { scope.nav.open(Screen.Settings("privacy")) })

                SectionHeader("This device")
                Capability(
                    "Isolated private tabs", capabilities.privateProfiles,
                    "Private tabs use a separate cookie jar, cache and storage",
                    "Update Android System WebView to use private tabs",
                )
                Capability(
                    "Safe Browsing", capabilities.safeBrowsing && toggles.safeBrowsing,
                    "Known dangerous sites are blocked with a warning",
                    if (capabilities.safeBrowsing) "Turned off in your protection settings" else "Not available in this WebView",
                )
                Capability(
                    "Filter lists", status.values.any { it.ruleCount > 0 },
                    "${"%,d".format(status.values.sumOf { it.ruleCount })} rules from downloaded lists, plus EVO's built-in rules",
                    "Using EVO's built-in rules until lists are downloaded",
                )

                SectionFooter(
                    "EVO can't make you anonymous: sites and your network still see your IP address. " +
                        "Blocking reduces tracking but can't stop every technique, such as fingerprinting. " +
                        "Private tabs keep nothing on this device after you close them, apart from files you download.",
                )
                GroupBreak()
                ListRow(
                    "Clear statistics", titleColor = Evo.colors.danger, enabled = stats.isNotEmpty(),
                    onClick = { scope.container.scope.launch { scope.container.stats.clear() } },
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Total(value: Long, label: String, color: Color, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(compact(value), style = Evo.type.display.copy(fontSize = 28.sp), color = color, maxLines = 1)
        Text(label, style = Evo.type.caption, color = Evo.colors.textMuted, textAlign = TextAlign.Center)
    }
}

private fun compact(value: Long): String = when {
    value < 10_000 -> "%,d".format(value)
    value < 1_000_000 -> "%.1fk".format(value / 1000.0)
    else -> "%.1fM".format(value / 1_000_000.0)
}

@Composable
private fun WeekChart(week: List<DailyStats>) {
    val locale = LocalLocale.current.platformLocale
    val peak = week.maxOf { it.adsBlocked + it.trackersBlocked }.coerceAtLeast(1)
    val summary = week.joinToString {
        "${LocalDate.ofEpochDay(it.day).dayOfWeek.getDisplayName(TextStyle.FULL, locale)} ${it.adsBlocked + it.trackersBlocked}"
    }
    Row(
        Modifier.cell().fillMaxWidth().height(150.dp).padding(16.dp)
            .clearAndSetSemantics { contentDescription = "Items blocked per day: $summary" },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        week.forEach { day ->
            val total = day.adsBlocked + day.trackersBlocked
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier.fillMaxWidth().fillMaxHeight((total.toFloat() / peak).coerceIn(0.03f, 1f))
                            .clip(RoundedCornerShape(6.dp))
                            .background(Evo.colors.accent.copy(alpha = if (total == 0L) 0.2f else 0.8f)),
                    )
                }
                Text(
                    LocalDate.ofEpochDay(day.day).dayOfWeek.getDisplayName(TextStyle.NARROW, locale),
                    style = Evo.type.caption, color = Evo.colors.textMuted,
                )
            }
        }
    }
}

@Composable
private fun Status(title: String, on: Boolean) {
    ListRow(
        title,
        glyph = if (on) Glyphs.ShieldCheck else Glyphs.ShieldOff,
        tile = if (on) EvoPalette.Tiles.Green else EvoPalette.Tiles.Grey,
        value = if (on) "On" else "Off",
    )
}

@Composable
private fun Capability(title: String, available: Boolean, yes: String, no: String) {
    ListRow(
        title,
        subtitle = if (available) yes else no,
        glyph = if (available) Glyphs.Check else Glyphs.Warning,
        tile = if (available) EvoPalette.Tiles.Green else EvoPalette.Tiles.Orange,
    )
}
