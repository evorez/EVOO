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
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.model.hostOf
import `in`.evorez.browser.ui.PasswordUnlockPrompt
import `in`.evorez.browser.ui.PinChangeDialog
import `in`.evorez.browser.ui.PinSetupDialog
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.authenticate

/**
 * EVO2-18 / EVO4-18: the built-in password manager's settings page. Entries
 * are listed only while the vault is unlocked (system prompt or the optional
 * 4-digit PIN); revealing, copying, editing and deleting happen
 * unlocked-only, and the vault re-locks on backgrounding. Locking never
 * deletes or rewrites entries — the list simply stops being shown.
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
    // EVO4-18: PIN management sits above the locked branch so it stays
    // reachable while the vault is locked. Enrollment and removal need a
    // device-credential authentication; changing needs the current PIN.
    // None of this ever touches saved credentials.
    val gate = vm.passwordGate
    var showPinSetup by remember { mutableStateOf(false) }
    var showPinChange by remember { mutableStateOf(false) }
    if (!gate.enrolled) {
        ListRow(
            "Set a 4-digit PIN", glyph = Glyphs.Lock, tile = Tiles.Blue, opensPage = false,
            subtitle = "Also unlock passwords with a PIN",
            onClick = {
                authenticate(scope.activity, "Set a password PIN") { showPinSetup = true }
            },
        )
    } else {
        ListRow(
            "Change PIN", glyph = Glyphs.Lock, tile = Tiles.Blue, opensPage = false,
            onClick = { showPinChange = true },
        )
        ListRow(
            "Remove PIN", glyph = Glyphs.LockOpen, tile = Tiles.Blue, opensPage = false,
            subtitle = "Fingerprint or screen lock keeps working",
            onClick = {
                authenticate(scope.activity, "Remove password PIN") {
                    gate.remove()
                    tick++
                    vm.message = UiMessage("PIN removed")
                }
            },
        )
    }
    if (showPinSetup) {
        PinSetupDialog(
            onDismiss = { showPinSetup = false },
            onDone = {
                showPinSetup = false
                tick++
                vm.message = UiMessage("PIN set")
            },
        )
    }
    if (showPinChange) {
        PinChangeDialog(
            onDismiss = { showPinChange = false },
            onDone = {
                showPinChange = false
                tick++
                vm.message = UiMessage("PIN changed")
            },
        )
    }
    if (!vault.unlocked) {
        var showUnlock by remember { mutableStateOf(false) }
        if (showUnlock) {
            PasswordUnlockPrompt(
                onDismiss = { showUnlock = false },
                onUnlocked = {
                    showUnlock = false
                    tick++
                },
            )
        }
        ListRow(
            "Unlock passwords", glyph = Glyphs.Key, tile = Tiles.Blue, opensPage = false,
            subtitle = if (gate.enrolled) "Fingerprint, screen lock or PIN" else "Fingerprint or screen lock",
            onClick = { showUnlock = true },
        )
        Note("Saved passwords are encrypted on this device and never leave it.")
        return
    }
    val entries = remember(vault.unlocked, tickNow) {
        vault.entries().sortedWith(compareBy<PasswordEntry>({ it.host }, { it.username }))
    }
    var query by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<PasswordEntry?>(null) }
    var pendingDelete by remember { mutableStateOf<PasswordEntry?>(null) }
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
    ListRow(
        "Add password", glyph = Glyphs.Plus, tile = Tiles.Blue, opensPage = false,
        onClick = { showAdd = true },
    )
    if (entries.isEmpty()) {
        Note("No saved passwords yet. When you sign in somewhere new, EVO will ask whether to save it.")
        return
    }
    EvoTextField(query, { query = it }, "Search passwords", glyph = Glyphs.Search)
    val visible = entries.filter {
        query.isBlank() || it.host.contains(query, true) || it.username.contains(query, true)
    }
    if (visible.isEmpty()) {
        Note("No passwords match your search.")
        return
    }
    visible.forEach { entry ->
        val key = entry.host + "\u0000" + entry.username
        val shown = key in revealed
        ListRow(
            entry.host,
            subtitle = entry.username.ifEmpty { "(no username)" },
            value = if (shown) entry.password else "••••••••",
            onClick = { revealed = if (shown) revealed - key else revealed + key },
            trailing = {
                EvoIconButton(
                    Glyphs.Copy, "Copy password for ${entry.host}",
                    {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(ClipData.newPlainText(entry.host, entry.password))
                        // EVO4-18: a copied password doesn't live in the
                        // clipboard forever — clear it shortly after, but
                        // only if it's still the value we put there.
                        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                            runCatching {
                                if (clipboard?.primaryClip?.getItemAt(0)?.text?.toString() == entry.password) {
                                    clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
                                }
                            }
                        }, 45_000)
                        vm.message = UiMessage("Copied — the clipboard clears in 45 seconds")
                    },
                )
                EvoIconButton(Glyphs.Edit, "Edit password for ${entry.host}", { editing = entry })
                EvoIconButton(
                    Glyphs.Trash, "Delete password for ${entry.host}",
                    { pendingDelete = entry },
                    tint = Evo.colors.danger,
                )
            },
        )
    }
    if (showAdd) {
        PasswordEditDialog(
            title = "Add password", host = "", username = "", password = "",
            onDismiss = { showAdd = false },
            onSave = { h, u, p ->
                showAdd = false
                if (vault.add(h, u, p)) {
                    tick++
                    vm.message = UiMessage("Password saved for $h")
                } else {
                    vm.message = UiMessage("Couldn't save — passwords locked")
                }
            },
        )
    }
    editing?.let { entry ->
        PasswordEditDialog(
            title = "Edit password", host = entry.host, username = entry.username, password = entry.password,
            onDismiss = { editing = null },
            onSave = { h, u, p ->
                editing = null
                revealed = revealed - (entry.host + "\u0000" + entry.username)
                val renamed = h != entry.host || u != entry.username
                val saved = vault.add(h, u, p) && (!renamed || vault.delete(entry.host, entry.username))
                if (saved) {
                    tick++
                    vm.message = UiMessage("Password updated")
                } else {
                    vm.message = UiMessage("Couldn't save — passwords locked")
                }
            },
        )
    }
    pendingDelete?.let { entry ->
        EvoDialog(
            "Delete password?",
            onDismiss = { pendingDelete = null },
            confirmText = "Delete",
            danger = true,
            onConfirm = {
                pendingDelete = null
                vault.delete(entry.host, entry.username)
                revealed = revealed - (entry.host + "\u0000" + entry.username)
                tick++
                vm.message = UiMessage("Deleted password for ${entry.host}")
            },
        ) {
            Text(
                "Delete the saved password for ${entry.host}" +
                    if (entry.username.isNotEmpty()) " (${entry.username})" else "",
                style = Evo.type.body,
                color = Evo.colors.textMuted,
            )
        }
    }
}

/** "https://Example.com/login" -> "example.com"; "example.com" -> "example.com". */
private fun normalizeHost(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
    return hostOf(candidate) ?: trimmed.lowercase().substringBefore("/").takeIf { it.isNotEmpty() }
}

/** EVO4-18: one add/edit form for a saved login. Host is normalized to the */
/** same key the capture path stores, so fills keep matching. */
@Composable
private fun PasswordEditDialog(
    title: String,
    host: String,
    username: String,
    password: String,
    onDismiss: () -> Unit,
    onSave: (host: String, username: String, password: String) -> Unit,
) {
    var h by remember { mutableStateOf(host) }
    var u by remember { mutableStateOf(username) }
    var p by remember { mutableStateOf(password) }
    var error by remember { mutableStateOf<String?>(null) }
    EvoDialog(
        title = title,
        onDismiss = onDismiss,
        confirmText = "Save",
        onConfirm = {
            val normalized = normalizeHost(h)
            error = when {
                normalized == null -> "Enter a site (for example example.com)."
                p.isEmpty() -> "Enter the password."
                else -> null
            }
            if (error == null) onSave(normalized!!, u.trim(), p)
        },
    ) {
        Column {
            EvoTextField(
                h, { h = it; error = null }, "Site",
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            Spacer(Modifier.height(8.dp))
            EvoTextField(
                u, { u = it; error = null }, "Username",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            EvoTextField(
                p, { p = it; error = null }, "Password",
                modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
            )
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error!!, style = Evo.type.caption, color = Evo.colors.danger)
            }
        }
    }
}
