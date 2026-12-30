package `in`.evorez.browser.customtabs

import android.net.Uri
import android.os.Bundle
import androidx.browser.customtabs.CustomTabsService
import androidx.browser.customtabs.CustomTabsSessionToken
import `in`.evorez.browser.EvoApplication

/**
 * Lets other apps open pages in EVO through the Custom Tabs protocol, so EVO
 * can be chosen as the "in-app browser" those apps delegate to (EVO2-20).
 *
 * In the token-based androidx.browser API the service never sees the URL:
 * a client binds here, creates a session, then launches its own custom-tab
 * intent at EVO's activity, which our ordinary VIEW-intent path already
 * opens as a new tab. This service's whole job is therefore the gate: with
 * the Custom Tabs toggle on, sessions may be created (returning false from
 * [newSession] would make every client launch fail before it starts); with
 * it off, nothing is offered.
 *
 * Everything beyond session creation — pre-warming, likely-URL hints,
 * post-message channels, relationship validation, file receives — has no
 * honest backing in a full browser tab, so all of it is refused rather
 * than faked.
 */
class EvoCustomTabsService : CustomTabsService() {

    private fun customTabsAllowed(): Boolean = runCatching {
        (application as EvoApplication).container.settings.customTabsEnabled
    }.getOrDefault(false)

    override fun newSession(sessionToken: CustomTabsSessionToken): Boolean = customTabsAllowed()

    override fun warmup(flags: Long): Boolean = false

    override fun mayLaunchUrl(
        sessionToken: CustomTabsSessionToken,
        url: Uri?,
        extras: Bundle?,
        otherLikelyBundles: List<Bundle>?,
    ): Boolean = false

    /** RESULT_FAILURE_DISALLOWED: no channel was ever opened, so nothing can receive. */
    override fun postMessage(
        sessionToken: CustomTabsSessionToken,
        message: String,
        extras: Bundle?,
    ): Int = CustomTabsService.RESULT_FAILURE_DISALLOWED

    override fun requestPostMessageChannel(sessionToken: CustomTabsSessionToken, origin: Uri): Boolean = false

    override fun receiveFile(
        sessionToken: CustomTabsSessionToken,
        uri: Uri,
        purpose: Int,
        extras: Bundle?,
    ): Boolean = false

    override fun updateVisuals(sessionToken: CustomTabsSessionToken, bundle: Bundle?): Boolean = false

    override fun validateRelationship(
        sessionToken: CustomTabsSessionToken,
        relation: Int,
        origin: Uri,
        extras: Bundle?,
    ): Boolean = false

    override fun extraCommand(commandName: String, args: Bundle?): Bundle? = null
}
