package `in`.evorez.browser.customtabs

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.browser.customtabs.CustomTabsService
import androidx.browser.customtabs.CustomTabsSession
import androidx.browser.customtabs.CustomTabsSessionToken
import `in`.evorez.browser.EvoApplication

/**
 * Lets other apps open pages in EVO through the Custom Tabs protocol, so EVO
 * can be chosen as the "in-app browser" those apps delegate to (EVO2-20).
 *
 * This is a protocol bridge, not a second browser: [onLaunchUrl] routes the
 * URL into the ordinary browser (the existing VIEW-intent path, which opens
 * a new tab in the active profile) and honors the Custom Tabs toggle in
 * Settings. Sessions the protocol offers — navigation callbacks,
 * pre-warming, URL validation, post-message — have no honest backing in a
 * full browser tab, so they are refused rather than faked.
 *
 * Written against androidx.browser 1.8.0 (`CustomTabsService` session-based
 * abstracts). The token-based API that replaced them in later releases is
 * not used here.
 */
class EvoCustomTabsService : CustomTabsService() {

    private fun customTabsAllowed(): Boolean = runCatching {
        (application as EvoApplication).container.settings.customTabsEnabled
    }.getOrDefault(false)

    override fun newSession(sessionToken: CustomTabsSessionToken): CustomTabsSession? = null

    override fun onLaunchUrl(
        packageName: String,
        sessionToken: CustomTabsSessionToken?,
        url: Uri,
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

    @Deprecated("Deprecated in Java")
    override fun warmup(flags: Long): Boolean = false

    override fun onNavigationEvent(session: CustomTabsSession, navigationEvent: Int) = Unit

    override fun requestPostMessageOrigin(session: CustomTabsSession, origin: Uri): Boolean = false

    override fun postMessage(
        session: CustomTabsSession,
        message: String,
        extras: Bundle?,
    ): Boolean = false

    override fun updateVisuals(sessionToken: CustomTabsSessionToken, extras: Bundle?): Boolean = false

    override fun extraCommand(commandName: String, args: Bundle?): Bundle? = null
}
