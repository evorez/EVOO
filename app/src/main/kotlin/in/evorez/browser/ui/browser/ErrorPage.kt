package `in`.evorez.browser.ui.browser

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.design.ButtonEmphasis
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoButton
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.engine.PageError
import `in`.evorez.browser.engine.PageErrorKind
import `in`.evorez.browser.model.hostOf
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.formatDate

private data class Explanation(val glyph: Glyph, val title: String, val message: String, val dangerous: Boolean = false)

private val NAME_FAILURES = setOf(PageErrorKind.DNS, PageErrorKind.CONNECTION, PageErrorKind.TIMEOUT, PageErrorKind.GENERIC)

private fun explain(kind: PageErrorKind): Explanation = when (kind) {
    PageErrorKind.OFFLINE -> Explanation(Glyphs.Globe, "You're offline", "Check your connection, then try again.")
    PageErrorKind.DNS -> Explanation(
        Glyphs.Search, "Can't find this site",
        "The address could not be resolved. Check the spelling, or your Private DNS setting.",
    )
    PageErrorKind.CONNECTION -> Explanation(Glyphs.Warning, "Can't connect", "The site may be down, or your network is blocking it.")
    PageErrorKind.TIMEOUT -> Explanation(Glyphs.History, "This is taking too long", "The site didn't respond in time.")
    PageErrorKind.SSL -> Explanation(
        Glyphs.Lock, "Your connection isn't private",
        "EVO blocked this page because its security certificate isn't valid. Someone could be trying to read what you send.",
        dangerous = true,
    )
    PageErrorKind.SAFE_BROWSING -> Explanation(
        Glyphs.ShieldOff, "Dangerous site blocked",
        "Google Safe Browsing reports this site may try to steal information or install harmful software.",
        dangerous = true,
    )
    PageErrorKind.BLOCKED -> Explanation(Glyphs.Shield, "Page blocked", "EVO's content blocker stopped this page.")
    PageErrorKind.HTTPS_ONLY -> Explanation(
        Glyphs.Lock, "No secure version",
        "HTTPS-only mode is on and this site doesn't offer an encrypted connection. Others on the network could read or change what you see.",
        dangerous = true,
    )
    PageErrorKind.CRASHED -> Explanation(Glyphs.Reload, "This page stopped working", "Reload to try again. Other tabs aren't affected.")
    PageErrorKind.UNSUPPORTED -> Explanation(Glyphs.External, "Unsupported link", "EVO can't open this kind of address.")
    PageErrorKind.GENERIC -> Explanation(Glyphs.Warning, "Something went wrong", "The page couldn't be loaded.")
}

/** EVO's own error screen, shown instead of the engine's. */
@Composable
fun ErrorPage(error: PageError) {
    val scope = app
    val vm = scope.vm
    val dnsFailure = hostOf(error.url)?.let(scope.container.dns::failureFor)
    val info = if (dnsFailure != null && error.kind in NAME_FAILURES) {
        Explanation(Glyphs.Server, "EVO's DNS couldn't find this site", "$dnsFailure. Check the address, or change the resolver under Settings, Secure DNS.")
    } else {
        explain(error.kind)
    }
    Column(
        Modifier.fillMaxSize().background(Evo.colors.background).verticalScroll(rememberScrollState()).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Column(
            Modifier.widthIn(max = 520.dp).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EvoIcon(info.glyph, null, tint = if (info.dangerous) Evo.colors.danger else Evo.colors.accent, size = 44.dp)
            Spacer(Modifier.height(18.dp))
            Text(info.title, style = Evo.type.display, color = Evo.colors.text, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(10.dp))
            Text(info.message, style = Evo.type.body, color = Evo.colors.textMuted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(hostOf(error.url) ?: error.url.take(100), style = Evo.type.label, color = Evo.colors.text, textAlign = TextAlign.Center)
            if (error.description.isNotBlank()) {
                Text(error.description, style = Evo.type.caption, color = Evo.colors.textMuted, textAlign = TextAlign.Center)
            }
            error.certificate?.let { certificate ->
                Spacer(Modifier.height(8.dp))
                Text(
                    "Issued to ${certificate.issuedTo} by ${certificate.issuedBy}, valid ${formatDate(certificate.validFrom)} to ${formatDate(certificate.validUntil)}",
                    style = Evo.type.caption, color = Evo.colors.textMuted, textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(26.dp))
            when (error.kind) {
                PageErrorKind.HTTPS_ONLY -> {
                    EvoButton("Go back", vm::leaveErrorPage, emphasis = ButtonEmphasis.PRIMARY)
                    Spacer(Modifier.height(8.dp))
                    EvoButton("Continue over HTTP", { vm.allowHttp(error.url) }, emphasis = ButtonEmphasis.PLAIN)
                }
                PageErrorKind.SSL, PageErrorKind.SAFE_BROWSING, PageErrorKind.BLOCKED, PageErrorKind.UNSUPPORTED ->
                    EvoButton("Go back", vm::leaveErrorPage, emphasis = ButtonEmphasis.PRIMARY, glyph = Glyphs.Back)
                else -> {
                    EvoButton("Try again", vm::reload, emphasis = ButtonEmphasis.PRIMARY, glyph = Glyphs.Reload)
                    Spacer(Modifier.height(8.dp))
                    if (error.kind == PageErrorKind.OFFLINE) {
                        EvoButton("Network settings", { scope.activity.launch(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }, emphasis = ButtonEmphasis.PLAIN)
                    } else {
                        EvoButton("Go back", vm::leaveErrorPage, emphasis = ButtonEmphasis.PLAIN)
                    }
                }
            }
        }
    }
}
