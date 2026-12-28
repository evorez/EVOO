package `in`.evorez.browser.browser

import `in`.evorez.browser.privacy.EffectivePolicy

/**
 * Whether cosmetic filtering applies to [url] under [policy]: `null` leaves the page
 * alone (scripts off, or not an http page); otherwise the enabled flag the cosmetics
 * script is generated with, so turning blocking off also removes injected styles.
 */
internal fun cosmeticEnabled(policy: EffectivePolicy, url: String): Boolean? =
    if (!policy.javaScript || !url.startsWith("http")) null
    else policy.blockingEnabled && policy.toggles.cosmeticFiltering
