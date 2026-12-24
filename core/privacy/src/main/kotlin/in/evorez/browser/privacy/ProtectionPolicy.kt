package `in`.evorez.browser.privacy

import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.HttpsMode
import `in`.evorez.browser.model.PrivacyToggles
import `in`.evorez.browser.model.ProtectionLevel
import `in`.evorez.browser.model.SiteSettings
import `in`.evorez.browser.model.hostMatches

/** The settings that actually apply to one page after presets and per-site overrides. */
data class EffectivePolicy(
    val toggles: PrivacyToggles,
    val javaScript: Boolean,
    val desktopMode: Boolean,
    val zoomPercent: Int,
    /** False when the user allow-listed the site or disabled blocking for it. */
    val blockingEnabled: Boolean,
)

object ProtectionPolicy {
    fun toggles(level: ProtectionLevel, custom: PrivacyToggles): PrivacyToggles = when (level) {
        ProtectionLevel.STANDARD -> PrivacyToggles(blockThirdPartyCookies = false)
        ProtectionLevel.BALANCED -> PrivacyToggles()
        ProtectionLevel.STRICT -> PrivacyToggles(
            blockThirdPartyScripts = true,
            blockThirdPartyFrames = true,
            httpsMode = HttpsMode.HTTPS_ONLY,
        )
        ProtectionLevel.CUSTOM -> custom
    }

    fun isAllowlisted(host: String?, allowlist: Set<String>): Boolean =
        host != null && allowlist.any { hostMatches(host, it) }

    /** Whether third-party cookies should be accepted for [host] under [toggles]. */
    fun allowsThirdPartyCookies(host: String?, toggles: PrivacyToggles): Boolean =
        !toggles.blockThirdPartyCookies || (toggles.allowSignInCookies && SignIn.isProvider(host))

    /** Whether a pop-up to [host] should be allowed under [toggles]. */
    fun allowsPopup(host: String?, toggles: PrivacyToggles, videoPlaying: Boolean = false): Boolean =
        !toggles.blockPopups ||
            (toggles.allowSignInPopups && SignIn.isProvider(host)) ||
            (toggles.allowPopupsDuringVideo && videoPlaying)

    fun resolve(settings: BrowserSettings, site: SiteSettings?, host: String?): EffectivePolicy {
        val base = toggles(settings.protection, settings.customProtection)
        val blocking = site?.blockingEnabled ?: !isAllowlisted(host, settings.allowlist)
        var effective = base
        if (!blocking) {
            effective = effective.copy(
                blockAds = false,
                blockTrackers = false,
                cosmeticFiltering = false,
                blockThirdPartyScripts = false,
                blockThirdPartyFrames = false,
            )
        }
        site?.blockThirdPartyCookies?.let { effective = effective.copy(blockThirdPartyCookies = it) }
        site?.popups?.let { effective = effective.copy(blockPopups = !it) }
        return EffectivePolicy(
            toggles = effective,
            javaScript = site?.javaScript ?: settings.javaScriptEnabled,
            desktopMode = site?.desktopMode ?: false,
            zoomPercent = site?.zoomPercent ?: 100,
            blockingEnabled = blocking,
        )
    }
}
