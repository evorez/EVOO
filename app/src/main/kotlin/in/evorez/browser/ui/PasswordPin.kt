package `in`.evorez.browser.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.passwords.PasswordGate
import kotlinx.coroutines.delay

/**
 * EVO4-18: the one unlock prompt every password surface shares.
 *
 * With a PIN enrolled ([PasswordGate]) the user picks: the 4-digit PIN
 * (rate-limited, persisted backoff) or the system fingerprint / screen
 * lock. Without a PIN this is exactly the old behaviour — the system
 * prompt straight away, dismissing the caller when the user cancels.
 * Either way the vault opens only after a successful authentication;
 * [PasswordGate] never touches saved credentials.
 */
@Composable
fun PasswordUnlockPrompt(
    title: String = "Unlock passwords",
    onDismiss: () -> Unit,
    onUnlocked: () -> Unit,
) {
    val vm = app.vm
    val activity = app.activity
    if (!vm.passwordGate.enrolled) {
        LaunchedEffect(Unit) {
            authenticate(activity, title, onCancel = onDismiss) {
                vm.passwords.unlock()
                onUnlocked()
            }
        }
        return
    }
    PinUnlockDialog(title, onDismiss, onUnlocked)
}

@Composable
private fun PinUnlockDialog(title: String, onDismiss: () -> Unit, onUnlocked: () -> Unit) {
    val vm = app.vm
    val activity = app.activity
    val gate = vm.passwordGate
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            nowMs = System.currentTimeMillis()
        }
    }
    val remainingMs = gate.backoffRemainingMs(nowMs)
    val remainingSeconds = (remainingMs + 999) / 1000
    EvoDialog(
        title = title,
        onDismiss = onDismiss,
        confirmText = "Unlock",
        onConfirm = {
            when {
                remainingMs > 0 -> error = "Too many wrong PINs — try again in ${remainingSeconds}s"
                !PasswordGate.isValidPin(pin) -> error = "Enter exactly 4 digits"
                gate.verify(pin) -> {
                    vm.passwords.unlock()
                    onUnlocked()
                }
                else -> {
                    pin = ""
                    val left = gate.backoffRemainingMs()
                    error = if (left > 0) {
                        "Wrong PIN — try again in ${(left + 999) / 1000}s"
                    } else {
                        "Wrong PIN"
                    }
                }
            }
        },
        dismissText = "Cancel",
    ) {
        Column {
            Text(
                "Enter your 4-digit PIN.",
                style = Evo.type.body,
                color = Evo.colors.textMuted,
            )
            Spacer(Modifier.height(10.dp))
            PinField("4-digit PIN", pin) { pin = it; error = null }
            if (remainingMs > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "PIN locked for ${remainingSeconds}s. Your fingerprint or screen lock still works.",
                    style = Evo.type.caption,
                    color = Evo.colors.danger,
                )
            } else if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error!!, style = Evo.type.caption, color = Evo.colors.danger)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Use fingerprint or screen lock instead",
                style = Evo.type.label.copy(color = Evo.colors.accent),
                color = Evo.colors.accent,
                modifier = Modifier
                    .padding(vertical = 6.dp)
                    .clickable {
                        authenticate(activity, title) {
                            vm.passwords.unlock()
                            onUnlocked()
                        }
                    },
            )
        }
    }
}

/**
 * EVO4-18: set (or replace) the PIN after entering it twice. Callers gate
 * this behind a device-credential authentication; the PIN proof itself is
 * [PasswordGate.enroll].
 */
@Composable
fun PinSetupDialog(onDismiss: () -> Unit, onDone: () -> Unit) {
    val gate = app.vm.passwordGate
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    EvoDialog(
        title = "Set a 4-digit PIN",
        onDismiss = onDismiss,
        confirmText = "Set PIN",
        onConfirm = {
            error = when {
                !PasswordGate.isValidPin(pin) -> "PIN must be exactly 4 digits."
                pin != confirm -> "PINs don't match."
                else -> null
            }
            if (error == null) {
                gate.enroll(pin)
                onDone()
            }
        },
    ) {
        Column {
            Text(
                "Unlock passwords with this PIN as well as your fingerprint or screen lock. The PIN never leaves this device and never encrypts your passwords by itself.",
                style = Evo.type.body,
                color = Evo.colors.textMuted,
            )
            Spacer(Modifier.height(10.dp))
            PinField("New PIN", pin) { pin = it; error = null }
            Spacer(Modifier.height(8.dp))
            PinField("Confirm PIN", confirm) { confirm = it; error = null }
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error!!, style = Evo.type.caption, color = Evo.colors.danger)
            }
        }
    }
}

/**
 * EVO4-18: change the PIN. Knowing the current PIN is the proof — a wrong
 * guess costs a rate-limited attempt like any other verification.
 */
@Composable
fun PinChangeDialog(onDismiss: () -> Unit, onDone: () -> Unit) {
    val gate = app.vm.passwordGate
    var current by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    EvoDialog(
        title = "Change PIN",
        onDismiss = onDismiss,
        confirmText = "Change PIN",
        onConfirm = {
            error = when {
                gate.backoffRemainingMs() > 0 ->
                    "Too many wrong PINs — wait before trying again."
                !gate.verify(current) -> "Current PIN is wrong."
                !PasswordGate.isValidPin(pin) -> "New PIN must be exactly 4 digits."
                pin != confirm -> "PINs don't match."
                else -> null
            }
            if (error == null) {
                gate.enroll(pin)
                onDone()
            }
        },
    ) {
        Column {
            PinField("Current PIN", current) { current = it; error = null }
            Spacer(Modifier.height(8.dp))
            PinField("New PIN", pin) { pin = it; error = null }
            Spacer(Modifier.height(8.dp))
            PinField("Confirm PIN", confirm) { confirm = it; error = null }
            if (error != null) {
                Spacer(Modifier.height(8.dp))
                Text(error!!, style = Evo.type.caption, color = Evo.colors.danger)
            }
        }
    }
}

/** One masked, digits-only PIN entry field (max 4 characters enforced). */
@Composable
private fun PinField(placeholder: String, value: String, onValueChange: (String) -> Unit) {
    EvoTextField(
        value = value,
        onValueChange = { onValueChange(it.filter(Char::isDigit).take(4)) },
        placeholder = placeholder,
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        visualTransformation = PasswordVisualTransformation(),
    )
}
