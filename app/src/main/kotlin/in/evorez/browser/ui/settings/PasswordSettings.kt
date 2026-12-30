package `in`.evorez.browser.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.design.EvoPalette.Tiles
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.passwords.PasswordEntry
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.authenticate

/**
 * EVO2-18: the built-in password manager's settings page. Entries are listed
 * only while the vault is unlocked behind the system prompt; deleting and
 * revealing happen unlocked-only, and the vault re-locks on backgrounding.
 */
@Composable
internal fun PasswordSettings(settings: BrowserSettings, update: Update) {
    val scope = app
    val vm = scope.vm
    val vault = vm.passwords
    var tick by remember { mutableIntStateOf(0) }
    var revealed by remember { mutableStateOf<Set<String>>(emptySet()) }
    // Reading tick subscribes this page to vault mutations made from here.
    val tickNow = tick

    SectionHeader("Passwords")
    SwitchRow(
        "Save and fill logins", settings.passwordManagerEnabled,
        { on -> update { it.copy(passwordManagerEnabled = on) } },
        subtitle = "EVO asks before saving a login, and fills it only after you unlock",
    )
    if (!settings.passwordManagerEnabled) {
        Note("Existing saved passwords stay encrypted on this device but are not offered until this is on again.")
        return
    }
    if (!vault.unlocked) {
        ListRow(
            "Unlock passwords", glyph = Glyphs.Key, tile = Tiles.Blue, opensPage = false,
            subtitle = "Confirm with your fingerprint, face or screen lock",
            onClick = {
                authenticate(scope.activity, "Unlock passwords") {
                    if (vault.unlock()) tick++
                }
            },
        )
        Note("Saved passwords are encrypted on this device and never leave it.")
        return
    }
    val entries = remember(vault.unlocked, tickNow) {
        vault.entries().sortedWith(compareBy<PasswordEntry>({ it.host }, { it.username }))
    }
    if (entries.isEmpty()) {
        Note("No saved passwords yet. When you sign in somewhere new, EVO will ask whether to save it.")
        return
    }
    entries.forEach { entry ->
        val key = entry.host + "\u0000" + entry.username
        val shown = key in revealed
        ListRow(
            entry.host,
            subtitle = entry.username.ifEmpty { "(no username)" },
            value = if (shown) entry.password else "••••••••",
            onClick = { revealed = if (shown) revealed - key else revealed + key },
            trailing = {
                EvoIconButton(
                    Glyphs.Trash, "Delete password for ${entry.host}",
                    {
                        vault.delete(entry.host, entry.username)
                        revealed = revealed - key
                        tick++
                    },
                    tint = Evo.colors.danger,
                )
            },
        )
    }
}
