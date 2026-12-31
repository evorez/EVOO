package `in`.evorez.browser.ui

import android.app.KeyguardManager
import android.os.Build
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

private val authenticators: Int
    // Strong biometrics combined with the device credential is unsupported on API 28 and 29.
    get() = if (Build.VERSION.SDK_INT == 28 || Build.VERSION.SDK_INT == 29) {
        Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL
    } else {
        Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL
    }

/**
 * Whether this device has a screen lock that EVO's locks can rely on. Asked of the
 * keyguard: whatever goes wrong with biometrics, a secured device must still ask.
 */
fun canAuthenticate(activity: FragmentActivity): Boolean =
    activity.getSystemService(KeyguardManager::class.java)?.isDeviceSecure != false

fun authenticate(
    activity: FragmentActivity,
    title: String,
    onCancel: () -> Unit = {},
    onSuccess: () -> Unit,
) {
    if (!canAuthenticate(activity)) {
        // Without any screen lock there is nothing to check against; don't lock the user out.
        onSuccess()
        return
    }
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()

            // Terminal states (user cancels, backs out, too many attempts):
            // the prompt goes away, so callers must not spin waiting.
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onCancel()
        },
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setAllowedAuthenticators(authenticators)
        .build()
    prompt.authenticate(info)
}
