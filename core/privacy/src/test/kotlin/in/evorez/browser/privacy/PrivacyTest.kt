package `in`.evorez.browser.privacy

import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.HttpsMode
import `in`.evorez.browser.model.PrivacyToggles
import `in`.evorez.browser.model.ProtectionLevel
import `in`.evorez.browser.model.SiteSettings
import `in`.evorez.browser.model.isLocalHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyTest {
    private val psl = PublicSuffixList.bundled

    @Test fun registrableDomains() {
        assertEquals("bbc.co.uk", psl.registrableDomain("news.bbc.co.uk"))
        assertEquals("example.com", psl.registrableDomain("a.b.example.com"))
        assertEquals("user.github.io", psl.registrableDomain("user.github.io"))
        assertEquals("example.co.in", psl.registrableDomain("foo.example.co.in"))
        assertEquals("192.168.1.1", psl.registrableDomain("192.168.1.1"))
        assertEquals("www.ck", psl.registrableDomain("www.ck"))
    }

    @Test fun uploadsNeverComeFromPrivateStorage() {
        val private = listOf("/data/data/in.evorez.browser")
        assertTrue(UploadPolicy.allows("content", "/document/42", private))
        assertTrue(UploadPolicy.allows("file", "/storage/emulated/0/Download/photo.jpg", private))
        assertTrue(UploadPolicy.allows("file", "/data/data/in.evorez.browserx/photo.jpg", private))
        assertFalse(UploadPolicy.allows("file", "/data/data/in.evorez.browser/databases/evo.db", private))
        assertFalse(UploadPolicy.allows("file", "/data/data/in.evorez.browser", private))
        assertFalse(UploadPolicy.allows("file", null, private))
        assertFalse(UploadPolicy.allows("android.resource", "/x", private))
    }

    @Test fun thirdPartyDetection() {
        assertFalse(psl.isThirdParty("cdn.example.com", "www.example.com"))
        assertTrue(psl.isThirdParty("tracker.net", "example.com"))
        assertTrue(psl.isThirdParty("alice.github.io", "bob.github.io"))
    }

    @Test fun knownSuffixes() {
        assertTrue(psl.hasKnownSuffix("example.org"))
        assertTrue(psl.hasKnownSuffix("srinagar.gov.in"))
        assertFalse(psl.hasKnownSuffix("node.js"))
        assertFalse(psl.hasKnownSuffix("3.14"))
    }

    @Test fun stripsTrackingParametersOnly() {
        assertEquals("https://a.com/p?id=7", TrackingParams.strip("https://a.com/p?utm_source=x&id=7&fbclid=abc"))
        assertEquals("https://a.com/p#top", TrackingParams.strip("https://a.com/p?gclid=1#top"))
        assertEquals("https://a.com/?q=a%26b", TrackingParams.strip("https://a.com/?q=a%26b"))
        assertEquals("intent://x?utm_source=1", TrackingParams.strip("intent://x?utm_source=1"))
    }

    @Test fun httpsUpgradeRules() {
        assertTrue(HttpsPolicy.shouldUpgrade("http://example.com/a", HttpsMode.HTTPS_FIRST, emptySet()))
        assertFalse(HttpsPolicy.shouldUpgrade("http://example.com/a", HttpsMode.OFF, emptySet()))
        assertFalse(HttpsPolicy.shouldUpgrade("http://192.168.0.1/", HttpsMode.HTTPS_ONLY, emptySet()))
        assertFalse(HttpsPolicy.shouldUpgrade("http://localhost:8080/", HttpsMode.HTTPS_FIRST, emptySet()))
        assertFalse(HttpsPolicy.shouldUpgrade("http://example.com:8000/", HttpsMode.HTTPS_FIRST, emptySet()))
        assertFalse(HttpsPolicy.shouldUpgrade("http://example.com/", HttpsMode.HTTPS_FIRST, setOf("example.com")))
        assertEquals("https://example.com/x", HttpsPolicy.upgrade("http://example.com:80/x"))
    }

    @Test fun upgradeLoopIsDetected() {
        var now = 0L
        val tracker = UpgradeTracker(1000) { now }
        assertTrue(tracker.recordUpgrade("http://a.com/"))
        assertFalse(tracker.recordUpgrade("http://a.com/"))
        now = 5000
        assertTrue(tracker.recordUpgrade("http://a.com/"))
    }

    @Test fun localHosts() {
        assertTrue(isLocalHost("10.0.0.5"))
        assertTrue(isLocalHost("printer.local"))
        assertTrue(isLocalHost("::1"))
        assertFalse(isLocalHost("172.32.0.1"))
        assertFalse(isLocalHost("fdsa.com"))
    }

    @Test fun presetsAndSiteOverrides() {
        val settings = BrowserSettings(protection = ProtectionLevel.STRICT, allowlist = setOf("example.com"))
        val strict = ProtectionPolicy.resolve(settings, null, "other.org")
        assertTrue(strict.toggles.blockThirdPartyScripts)
        assertEquals(HttpsMode.HTTPS_ONLY, strict.toggles.httpsMode)

        val allowed = ProtectionPolicy.resolve(settings, null, "www.example.com")
        assertFalse(allowed.blockingEnabled)
        assertFalse(allowed.toggles.blockAds)

        val override = ProtectionPolicy.resolve(settings, SiteSettings("x.org", javaScript = false, blockThirdPartyCookies = false), "x.org")
        assertFalse(override.javaScript)
        assertFalse(override.toggles.blockThirdPartyCookies)
    }

    @Test fun signInProvidersAreRecognised() {
        assertTrue(SignIn.isProvider("accounts.google.com"))
        assertTrue(SignIn.isProvider("accounts.google.co.in"))
        assertTrue(SignIn.isProvider("appleid.apple.com"))
        assertTrue(SignIn.isProvider("eu.auth0.com"))
        assertTrue(SignIn.isProviderUrl("https://accounts.google.com/o/oauth2/v2/auth?client_id=x"))
        assertFalse(SignIn.isProvider("github.com"))
        assertFalse(SignIn.isProvider("www.google.com"))
        assertFalse(SignIn.isProvider(null))
        // Look-alike hosts must not slip through.
        assertFalse(SignIn.isProvider("accounts.google.com.evil.example"))
        assertFalse(SignIn.isProvider("notaccounts.google.com"))
    }

    @Test fun signInCookiesAndPopupsSurviveBlocking() {
        val toggles = PrivacyToggles()
        assertTrue(toggles.blockThirdPartyCookies)
        assertTrue(ProtectionPolicy.allowsThirdPartyCookies("accounts.google.com", toggles))
        assertTrue(ProtectionPolicy.allowsThirdPartyCookies("appleid.apple.com", toggles))
        assertFalse(ProtectionPolicy.allowsThirdPartyCookies("github.com", toggles))
        assertTrue(ProtectionPolicy.allowsPopup("accounts.google.com", toggles))
        assertTrue(ProtectionPolicy.allowsPopup("appleid.apple.com", toggles))
        assertFalse(ProtectionPolicy.allowsPopup("ads.example.com", toggles))

        val noSignIn = toggles.copy(allowSignInCookies = false, allowSignInPopups = false)
        assertFalse(ProtectionPolicy.allowsThirdPartyCookies("accounts.google.com", noSignIn))
        assertFalse(ProtectionPolicy.allowsPopup("accounts.google.com", noSignIn))
    }

    @Test fun popupsAreAllowedWhileVideoPlays() {
        val toggles = PrivacyToggles()
        assertTrue(toggles.blockPopups)
        assertFalse(ProtectionPolicy.allowsPopup("ads.example.com", toggles, videoPlaying = false))
        assertTrue(ProtectionPolicy.allowsPopup("ads.example.com", toggles, videoPlaying = true))

        val noVideoPopups = toggles.copy(allowPopupsDuringVideo = false)
        assertFalse(ProtectionPolicy.allowsPopup("ads.example.com", noVideoPopups, videoPlaying = true))
        // With pop-up blocking off entirely, everything is allowed anyway.
        assertTrue(ProtectionPolicy.allowsPopup("ads.example.com", toggles.copy(blockPopups = false)))
    }
}
