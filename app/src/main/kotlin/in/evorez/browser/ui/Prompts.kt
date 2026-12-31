package `in`.evorez.browser.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.Prompt
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.engine.JsDialogType
import `in`.evorez.browser.engine.WebPermission
import `in`.evorez.browser.model.hostOf

/** Shows the oldest pending question from a page or the browser. */
@Composable
fun PromptHost() {
    val vm = app.vm
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    // A private page's question waits for its tabs: they have their own lock.
    val prompt = vm.prompts.firstOrNull { tabs.privateMode || !it.fromPrivateTab } ?: return
    when (prompt) {
        is Prompt.Js -> JsPrompt(prompt)
        is Prompt.Permission -> PermissionQuestion(prompt)
        is Prompt.Auth -> AuthPrompt(prompt)
        is Prompt.External -> EvoDialog(
            title = "Open in ${prompt.appName ?: "another app"}?",
            onDismiss = { vm.answerExternal(prompt, false) },
            confirmText = "Open",
            onConfirm = { vm.answerExternal(prompt, true) },
        ) {
            Text(prompt.url.take(200), style = Evo.type.caption, color = Evo.colors.textMuted, maxLines = 4)
        }
        is Prompt.Download -> DownloadQuestion(prompt)
        is Prompt.SavePassword -> SavePasswordQuestion(prompt)
    }
}

/**
 * EVO2-18: asks before keeping a submitted login. Saving unlocks the vault
 * behind the system prompt first; "Never for this site" is remembered
 * without unlocking (hostnames only). The password itself is never shown.
 */
@Composable
private fun SavePasswordQuestion(prompt: Prompt.SavePassword) {
    val vm = app.vm
    var showUnlock by remember { mutableStateOf(false) }
    // EVO4-18: saving goes through the shared unlock prompt (PIN or system
    // authentication) — the vault must be unlocked before anything is kept.
    if (showUnlock) {
        PasswordUnlockPrompt(
            title = "Unlock passwords",
            onDismiss = { showUnlock = false },
            onUnlocked = {
                showUnlock = false
                vm.answerSavePassword(prompt, save = true, neverForHost = false)
            },
        )
    }
    EvoDialog(
        title = "Save password?",
        onDismiss = { vm.answerSavePassword(prompt, save = false, neverForHost = false) },
        confirmText = "Save",
        onConfirm = { showUnlock = true },
        dismissText = "Not now",
    ) {
        Text(
            prompt.host,
            style = Evo.type.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
            color = Evo.colors.text,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            if (prompt.username.isEmpty()) "A password with no username" else prompt.username,
            style = Evo.type.body,
            color = Evo.colors.textMuted,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Stored only on this device, encrypted. EVO fills it only after you unlock.",
            style = Evo.type.caption,
            color = Evo.colors.textMuted,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Never ask for this site",
            style = Evo.type.label.copy(color = Evo.colors.accent),
            color = Evo.colors.accent,
            modifier = Modifier
                .padding(vertical = 6.dp)
                .clickable { vm.answerSavePassword(prompt, save = false, neverForHost = true) },
        )
    }
}

@Composable
private fun Check(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, null, colors = CheckboxDefaults.colors(checkedColor = Evo.colors.accent))
        Text(text, style = Evo.type.label, color = Evo.colors.text, modifier = Modifier.padding(8.dp))
    }
}

@Composable
private fun JsPrompt(prompt: Prompt.Js) {
    val vm = app.vm
    val request = prompt.request
    var value by remember(prompt) { mutableStateOf(request.defaultValue.orEmpty()) }
    var suppress by remember(prompt) { mutableStateOf(false) }
    val leaving = request.type == JsDialogType.BEFORE_UNLOAD
    EvoDialog(
        title = if (leaving) "Leave this page?" else "${request.origin} says",
        onDismiss = { vm.answerJs(prompt, null, accepted = false, suppress = suppress) },
        confirmText = if (leaving) "Leave" else "OK",
        onConfirm = { vm.answerJs(prompt, value, accepted = true, suppress = suppress) },
        dismissText = if (request.type == JsDialogType.ALERT) null else if (leaving) "Stay" else "Cancel",
    ) {
        Text(
            if (leaving) "Changes you made may not be saved." else request.message,
            style = Evo.type.body,
            color = Evo.colors.text,
            maxLines = 12,
        )
        if (request.type == JsDialogType.PROMPT) {
            Spacer(Modifier.height(12.dp))
            EvoTextField(value, { value = it }, "Your answer")
        }
        if (prompt.offerSuppress) {
            Spacer(Modifier.height(8.dp))
            Check("Stop this page from showing more dialogs", suppress) { suppress = it }
        }
    }
}

private fun WebPermission.label() = when (this) {
    WebPermission.CAMERA -> "use your camera"
    WebPermission.MICROPHONE -> "use your microphone"
    WebPermission.LOCATION -> "know your location"
    WebPermission.PROTECTED_MEDIA -> "play protected media"
}

@Composable
private fun PermissionQuestion(prompt: Prompt.Permission) {
    val vm = app.vm
    var remember_ by remember(prompt) { mutableStateOf(false) }
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    EvoDialog(
        title = prompt.host,
        onDismiss = { vm.answerPermission(prompt, allow = false, remember = remember_) },
        confirmText = "Allow",
        onConfirm = { vm.answerPermission(prompt, allow = true, remember = remember_) },
        dismissText = "Block",
    ) {
        Text("This site wants to ${prompt.asking.joinToString(" and ") { it.label() }}.", style = Evo.type.body, color = Evo.colors.text)
        if (!tabs.privateMode) {
            Spacer(Modifier.height(8.dp))
            Check("Remember for this site", remember_) { remember_ = it }
        }
    }
}

@Composable
private fun AuthPrompt(prompt: Prompt.Auth) {
    val vm = app.vm
    var user by remember(prompt) { mutableStateOf("") }
    var password by remember(prompt) { mutableStateOf("") }
    EvoDialog(
        title = "Sign in",
        onDismiss = { vm.answerAuth(prompt, null, "") },
        confirmText = "Sign in",
        onConfirm = { vm.answerAuth(prompt, user, password) },
    ) {
        Text(
            "${prompt.request.host} requires a username and password." +
                if (prompt.request.secure) "" else " The connection is not encrypted.",
            style = Evo.type.caption,
            color = if (prompt.request.secure) Evo.colors.textMuted else Evo.colors.warning,
        )
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EvoTextField(user, { user = it }, "Username")
            EvoTextField(
                password, { password = it }, "Password",
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
        }
    }
}

@Composable
private fun DownloadQuestion(prompt: Prompt.Download) {
    val vm = app.vm
    var name by remember(prompt) { mutableStateOf(prompt.fileName) }
    val source = hostOf(prompt.request.url) ?: "this page"
    EvoDialog(
        title = if (prompt.dangerous) "Download this file?" else "Download",
        onDismiss = { vm.answerDownload(prompt, null) },
        confirmText = if (prompt.dangerous) "Download anyway" else "Download",
        onConfirm = { vm.answerDownload(prompt, name) },
        danger = prompt.dangerous,
    ) {
        EvoTextField(name, { name = it }, "File name")
        Spacer(Modifier.height(10.dp))
        val size = prompt.request.contentLength.takeIf { it > 0 }?.let(::formatBytes) ?: "Unknown size"
        Text("$size · from $source", style = Evo.type.caption, color = Evo.colors.textMuted)
        if (prompt.dangerous) {
            Spacer(Modifier.height(8.dp))
            Text(
                "This type of file can install software or run code on your device. Only open it if you trust the source.",
                style = Evo.type.caption,
                color = Evo.colors.warning,
            )
        }
        if (prompt.private) {
            Spacer(Modifier.height(8.dp))
            Text("The file stays on your device after private browsing ends.", style = Evo.type.caption, color = Evo.colors.textMuted)
        }
    }
}
