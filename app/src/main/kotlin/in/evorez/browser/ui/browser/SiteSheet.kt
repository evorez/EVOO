package `in`.evorez.browser.ui.browser

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.EvoSlider
import `in`.evorez.browser.design.EvoSwitch
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.MenuRow
import `in`.evorez.browser.design.SectionFooter
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.design.cell
import `in`.evorez.browser.engine.SecurityLevel
import `in`.evorez.browser.model.PermissionDecision
import `in`.evorez.browser.model.SiteSettings
import `in`.evorez.browser.model.hostOf
import `in`.evorez.browser.privacy.ProtectionPolicy
import `in`.evorez.browser.ui.SiteBadge
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.formatDate
import `in`.evorez.browser.ui.settingsState
import kotlin.math.roundToInt

/** Connection security, what was blocked, and the per-site overrides. */
@Composable
fun SiteSheet(url: String, onDismiss: () -> Unit) {
    val scope = app
    val vm = scope.vm
    val host = hostOf(url) ?: return
    val settings = settingsState()
    val siteMap by scope.container.siteMap.collectAsStateWithLifecycle()
    val page by vm.page.collectAsStateWithLifecycle()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val blockedTick by vm.blockedTick.collectAsStateWithLifecycle()
    val site = siteMap[host] ?: SiteSettings(host)
    val policy = remember(url, settings, siteMap) { vm.policyFor(url) }
    val globalToggles = ProtectionPolicy.toggles(settings.protection, settings.customProtection)

    EvoSheet(host, onDismiss) { dismiss ->
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SiteBadge(url, page.title, size = 56.dp)
            Spacer(Modifier.height(10.dp))
            Text(host, style = Evo.type.title, color = Evo.colors.text, textAlign = TextAlign.Center)
            val (label, color) = when (page.security) {
                SecurityLevel.SECURE -> "Connection is secure (HTTPS)" to Evo.colors.textMuted
                SecurityLevel.INSECURE -> "Not secure: others on the network can read this page" to Evo.colors.warning
                SecurityLevel.DANGEROUS -> "Dangerous: this site failed security checks" to Evo.colors.danger
                SecurityLevel.NONE -> "Internal page" to Evo.colors.textMuted
            }
            Text(label, style = Evo.type.caption, color = color, textAlign = TextAlign.Center)
            page.certificate?.let { certificate ->
                Text(
                    "Certificate: ${certificate.issuedTo}, issued by ${certificate.issuedBy}, expires ${formatDate(certificate.validUntil)}",
                    style = Evo.type.caption, color = Evo.colors.textMuted, textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(14.dp))
        }
        val ads = remember(blockedTick) { vm.adsOnPage() }
        val trackers = remember(blockedTick) { vm.trackersOnPage() }
        Row(Modifier.cell().fillMaxWidth().padding(vertical = 12.dp)) {
            Counter(ads, "ads blocked", Modifier.weight(1f))
            Counter(trackers, "trackers blocked", Modifier.weight(1f))
        }

        if (tabs.privateMode) {
            SectionFooter("Site settings aren't saved from private tabs, so this site stays out of your settings.")
            return@EvoSheet
        }

        fun update(transform: (SiteSettings) -> SiteSettings) = vm.updateSite(host, transform)

        SectionHeader("Protection for this site")
        ListRow(
            "Ad and tracker blocking", glyph = Glyphs.Shield,
            subtitle = if (policy.blockingEnabled) "On" else "Off: this site is allowed to load everything",
            trailing = { EvoSwitch(policy.blockingEnabled, { vm.setSiteBlocking(host, it) }, label = "Blocking") },
        )
        ListRow(
            "JavaScript", glyph = Glyphs.Filter,
            trailing = {
                EvoSwitch(policy.javaScript, { on -> update { it.copy(javaScript = on.takeIf { v -> v != settings.javaScriptEnabled }) } }, label = "JavaScript")
            },
        )
        ListRow(
            "Block third-party cookies", glyph = Glyphs.Server,
            trailing = {
                EvoSwitch(policy.toggles.blockThirdPartyCookies, { on ->
                    update { it.copy(blockThirdPartyCookies = on.takeIf { v -> v != globalToggles.blockThirdPartyCookies }) }
                }, label = "Third-party cookies")
            },
        )
        ListRow(
            "Block pop-ups", glyph = Glyphs.External,
            trailing = {
                EvoSwitch(policy.toggles.blockPopups, { on ->
                    update { it.copy(popups = if (on == globalToggles.blockPopups) null else !on) }
                }, label = "Pop-ups")
            },
        )
        ListRow(
            "Always request desktop site", glyph = Glyphs.Desktop,
            trailing = { EvoSwitch(policy.desktopMode, { on -> update { it.copy(desktopMode = on.takeIf { v -> v }) } }, label = "Desktop site") },
        )

        var zoom by remember(host) { mutableFloatStateOf(policy.zoomPercent.toFloat()) }
        Column(Modifier.cell().fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
            Row {
                Text("Text size", style = Evo.type.body, color = Evo.colors.text, modifier = Modifier.weight(1f))
                Text("${zoom.roundToInt()}%", style = Evo.type.body, color = Evo.colors.textMuted)
            }
            EvoSlider(
                zoom, { zoom = (it / 10).roundToInt() * 10f }, 50f..200f, "Text size for this site",
                onFinished = { update { it.copy(zoomPercent = zoom.roundToInt().takeIf { v -> v != 100 }) } },
            )
        }

        SectionHeader("Permissions")
        PermissionChoice("Camera", site.camera, settings.cameraDefault) { value -> update { it.copy(camera = value) } }
        PermissionChoice("Microphone", site.microphone, settings.microphoneDefault) { value -> update { it.copy(microphone = value) } }
        PermissionChoice("Location", site.location, settings.locationDefault) { value -> update { it.copy(location = value) } }
        PermissionChoice("Protected media", site.protectedMedia, PermissionDecision.ASK) { value -> update { it.copy(protectedMedia = value) } }

        GroupBreak()
        if (!site.isDefault) {
            ListRow("Reset to your defaults", titleColor = Evo.colors.accent, onClick = { update { SiteSettings(host) } })
        }
        ListRow("Clear cookies and data", titleColor = Evo.colors.danger, onClick = {
            scope.container.engine.clearSiteData(url, vm.currentProfileKind())
            vm.reload()
            vm.message = UiMessage("Cleared data for $host")
            dismiss()
        })
    }
}

@Composable
private fun Counter(value: Int, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.toString(), style = Evo.type.display.copy(fontSize = 28.sp), color = Evo.colors.accent)
        Text(label, style = Evo.type.caption, color = Evo.colors.textMuted)
    }
}

@Composable
private fun PermissionChoice(name: String, value: PermissionDecision?, default: PermissionDecision, onChange: (PermissionDecision?) -> Unit) {
    MenuRow(
        name, PermissionDecision.entries, value ?: default, { it.name.lowercase().replaceFirstChar(Char::uppercase) },
        onSelect = { decision -> onChange(decision.takeIf { it != default }) },
    )
}
