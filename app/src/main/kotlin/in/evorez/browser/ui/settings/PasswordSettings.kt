package `in`.evorez.browser.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.EvoDialog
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
    // Import/export (EVO2-18): export writes the plain-text CSV only after a
    // fresh authentication and an explicit warning dialog; import reads a
    // Chrome/Firefox-shaped CSV back into the encrypted vault.
    val context = LocalContext.current
    var confirmExport by remember { mutableStateOf(false) }
    var pendingCsv by remember { mutableStateOf<String?>(null) }
    val createExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        val csv = pendingCsv
        pendingCsv = null
        if (uri != null && csv != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
            }.isSuccess
            vm.message = UiMessage(if (ok) "Passwords exported" else "Export failed")
        }
    }
    val openImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) }
            }.getOrNull()
            if (text == null) {
                vm.message = UiMessage("Couldn't read that file")
            } else {
                val count = vault.importCsv(text)
                tick++
                vm.message = UiMessage(if (count > 0) "Imported $count password(s)" else "No passwords found in that file")
            }
        }
    }
    if (confirmExport) {
        EvoDialog(
            "Export passwords?",
            onDismiss = { confirmExport = false },
            confirmText = "Export",
            onConfirm = {
                confirmExport = false
                authenticate(scope.activity, "Export passwords") {
                    pendingCsv = vault.exportCsv()
                    if (pendingCsv != null) createExport.launch("evo-passwords.csv")
                    else vm.message = UiMessage("Vault locked — export cancelled")
                }
            },
        ) {
            Text(
                "The file is plain text: anyone who opens it can read every password. Store it somewhere safe and delete it when you are done.",
                style = Evo.type.body, color = Evo.colors.textMuted,
            )
        }
    }
    ListRow(
        "Export passwords", glyph = Glyphs.Share, tile = Tiles.Blue, opensPage = false,
        subtitle = "Save a plain-text CSV backup (Chrome-shaped)",
        onClick = { confirmExport = true },
    )
    ListRow(
        "Import passwords", glyph = Glyphs.Download, tile = Tiles.Blue, opensPage = false,
        subtitle = "Add logins from a CSV file (Chrome or Firefox shape)",
        onClick = { openImport.launch(arrayOf("text/*", "text/csv")) },
    )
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
