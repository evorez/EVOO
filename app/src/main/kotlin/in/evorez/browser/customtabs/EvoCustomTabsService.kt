package `in`.evorez.browser.customtabs

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.browser.customtabs.CustomTabsService
import androidx.browser.customtabs.CustomTabsSessionToken
import `in`.evorez.browser.EvoApplication

/**
 * Lets other apps open pages in EVO through the Custom Tabs protocol, so EVO
 * can be chosen as the "in-app browser" those apps delegate to (EVO2-20).
 *
 * This is a protocol bridge, not a second browser: [onLaunchUrl] routes the
 * URL into the ordinary browser (the existing VIEW-intent path, which opens
 * a new tab in the active profile) and honors the Custom Tabs toggle in
 * Settings. What the protocol offers beyond launching — pre-warming,
 * likely-URL hints, post-message channels, relationship validation — has
 * no honest backing in a full browser tab, so all of it is refused rather
 * than faked: sessions are never created, so there is nothing to warm,
 * hint, message or validate against.
 *
 * Written against the token-based androidx.browser 1.8.0 API
 * (`newSession(...): Boolean`, four-arg `onLaunchUrl`).
 */
class EvoCustomTabsService : CustomTabsService() {

    private fun customTabsAllowed(): Boolean = runCatching {
        (application as EvoApplication).container.settings.customTabsEnabled
    }.getOrDefault(false)

    override fun newSession(sessionToken: CustomTabsSessionToken): Boolean = false

    override fun onLaunchUrl(
        packageName: String,
        sessionToken: CustomTabsSessionToken,
        url: Uri,
        extras: Bundle?,
    ): Boolean {
        if (!customTabsAllowed()) return false
        val target = url.toString()
        if (!target.startsWith("http://") && !target.startsWith("https://")) return false
        // Reuse the browser the user is looking at: bring the task forward and
        // open the page as a new tab there, exactly like a VIEW intent.
        val launch = Intent(this, `in`.evorez.browser.MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = url
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(launch)
        return true
    }

    override fun warmup(flags: Long): Boolean = false

    override fun mayLaunchUrl(
        sessionToken: CustomTabsSessionToken,
        url: Uri?,
        extras: Bundle?,
        otherLikelyBundles: List<Bundle>?,
    ): Boolean = false

    /** RESULT_FAILURE_DISALLOWED: no session was ever created, so nothing can receive. */
    override fun postMessage(
        sessionToken: CustomTabsSessionToken,
        message: String,
        extras: Bundle?,
    ): Int = -1

    override fun requestPostMessageChannel(sessionToken: CustomTabsSessionToken, origin: Uri): Boolean = false

    override fun updateVisuals(sessionToken: CustomTabsSessionToken, bundle: Bundle?): Boolean = false

    override fun validateRelationship(
        sessionToken: CustomTabsSessionToken,
        relation: Int,
        origin: Uri,
        extras: Bundle?,
    ): Boolean = false

    override fun extraCommand(commandName: String, args: Bundle?): Bundle? = null
}
