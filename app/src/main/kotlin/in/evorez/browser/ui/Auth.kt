package `in`.evorez.browser.ui

import android.os.Build
import androidx.biometric.BiometricManager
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

/** Whether this device has a screen lock or biometric that locks can rely on. */
fun canAuthenticate(activity: FragmentActivity): Boolean =
    BiometricManager.from(activity).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

fun authenticate(activity: FragmentActivity, title: String, onSuccess: () -> Unit) {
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
        },
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setAllowedAuthenticators(authenticators)
        .build()
    prompt.authenticate(info)
}
