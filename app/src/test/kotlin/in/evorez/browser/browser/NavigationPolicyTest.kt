package `in`.evorez.browser.browser

import `in`.evorez.browser.blocking.PageContext
import `in`.evorez.browser.engine.PageError
import `in`.evorez.browser.engine.PageErrorKind
import `in`.evorez.browser.engine.SessionConfig
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.ProtectionLevel
import `in`.evorez.browser.privacy.ProtectionPolicy
import `in`.evorez.browser.tabs.Tab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationPolicyTest {
    private class Harness(
        httpsOnly: Boolean = false,
        blockPopups: Boolean = false,
        popupMatches: Boolean = true,
    ) {
        val pages = mutableMapOf<String, PageContext>()
        val errors = mutableMapOf<String, PageError>()
        val popups = mutableMapOf<String, String>()
        val tabIds = mutableMapOf<String, String>()
        val allowed = mutableSetOf<String>()
        val tab = Tab(id = "tab-1", url = "https://example.com/")
        val announced = mutableListOf<String>()
        val external = mutableListOf<String>()
        val loaded = mutableListOf<Pair<String, String>>()
        val stopped = mutableListOf<String>()
        val configured = mutableListOf<Pair<String, SessionConfig>>()
        val closed = mutableListOf<String>()
        var adBlocks = 0
        var prepared: (String) -> String = { it }
        val accepted = mutableListOf<Pair<String, String>>()

        val base = ProtectionPolicy.resolve(
            BrowserSettings(protection = if (httpsOnly) ProtectionLevel.STRICT else ProtectionLevel.BALANCED),
            null,
            "example.com",
        )
        val policy = base.copy(toggles = base.toggles.copy(blockPopups = blockPopups))

        val navigation = NavigationPolicy<String>(
            pages = pages,
            ownErrors = errors,
            httpAllowedHosts = allowed,
            popupOpeners = popups,
            tabIds = tabIds,
            tabFor = { tab },
            prepare = { prepared(it) },
            policyFor = { policy },
            configFor = { _, _ -> SessionConfig() },
            load = { url, id -> loaded += url to id },
            stopSession = { stopped += it },
            configureSession = { session, config -> configured += session to config },
            openExternal = { url, _ -> external += url },
            announce = { announced += it },
            matchPopup = { _, _ -> popupMatches },
            countAdBlocked = { adBlocks++ },
            closeTabLater = { closed += it },
            onNavigationAccepted = { _, tabId, url -> accepted += tabId to url },
        )

        init {
            tabIds["s1"] = tab.id
        }
    }

    @Test
    fun googleSignInLoadsInsideTheBrowser() {
        val h = Harness()
        val page = PageContext(h.policy)
        h.pages["s1"] = page
        val url = "https://accounts.google.com/signin/oauth"
        // EVO is a browser, not an embedded webview: sign-in runs in-page (popups keep
        // their opener through the window transport), never diverted to a Custom Tab
        // whose cookies and postMessage could never carry the result back.
        assertTrue(!h.navigation.onNavigationRequest("s1", url, isMainFrame = true, isRedirect = false, hasGesture = false))
        assertEquals(url, page.pending)
        assertEquals(listOf("s1"), h.configured.map { it.first })
    }

    @Test
    fun unsafeSchemesAreBlockedWithAnnouncement() {
        val h = Harness()
        assertTrue(h.navigation.onNavigationRequest("s1", "javascript:alert(1)", isMainFrame = true, isRedirect = false, hasGesture = true))
        assertEquals(listOf("Blocked an unsafe link"), h.announced)

        val sub = Harness()
        assertTrue(sub.navigation.onNavigationRequest("s1", "file:///sdcard/x", isMainFrame = false, isRedirect = false, hasGesture = false))
        assertEquals(emptyList<String>(), sub.announced)
    }

    @Test
    fun externalSchemesNeedAGestureOrAMainFrameRedirect() {
        val quiet = Harness()
        assertTrue(quiet.navigation.onNavigationRequest("s1", "tel:+91194", isMainFrame = true, isRedirect = false, hasGesture = false))
        assertEquals(emptyList<String>(), quiet.external)

        val tapped = Harness()
        assertTrue(tapped.navigation.onNavigationRequest("s1", "tel:+91194", isMainFrame = true, isRedirect = false, hasGesture = true))
        assertEquals(listOf("tel:+91194"), tapped.external)

        val redirected = Harness()
        assertTrue(redirected.navigation.onNavigationRequest("s1", "tel:+91194", isMainFrame = true, isRedirect = true, hasGesture = false))
        assertEquals(listOf("tel:+91194"), redirected.external)
    }

    @Test
    fun httpsOnlyRefusesTheDowngradeInsteadOfLooping() {
        val h = Harness(httpsOnly = true)
        h.pages["s1"] = PageContext(h.policy)
        assertTrue(h.navigation.onNavigationRequest("s1", "http://example.com/next", isMainFrame = true, isRedirect = false, hasGesture = false))
        assertEquals(PageErrorKind.HTTPS_ONLY, h.errors[h.tab.id]?.kind)
        assertEquals(listOf("s1"), h.stopped)
        assertEquals(emptyList<Pair<String, SessionConfig>>(), h.configured)
    }

    @Test
    fun preparedRewritesGoThroughLoad() {
        val h = Harness()
        h.pages["s1"] = PageContext(h.policy)
        h.prepared = { "https://rewritten.example/" }
        assertTrue(h.navigation.onNavigationRequest("s1", "https://example.com/x", isMainFrame = true, isRedirect = false, hasGesture = false))
        assertEquals(listOf("https://rewritten.example/" to h.tab.id), h.loaded)
    }

    @Test
    fun happyPathAppliesPolicyAndConfiguresTheSession() {
        val h = Harness()
        val page = PageContext(h.policy)
        h.pages["s1"] = page
        val url = "https://example.com/x"
        assertTrue(!h.navigation.onNavigationRequest("s1", url, isMainFrame = true, isRedirect = false, hasGesture = false))
        assertSame(h.policy, page.policy)
        assertEquals(url, page.pending)
        assertEquals(listOf("s1"), h.configured.map { it.first })
    }

    @Test
    fun subresourceLoadsPassThroughUntouched() {
        val h = Harness()
        assertTrue(!h.navigation.onNavigationRequest("s1", "https://example.com/pic.png", isMainFrame = false, isRedirect = false, hasGesture = false))
        assertEquals(emptyList<Pair<String, SessionConfig>>(), h.configured)
    }

    @Test
    fun blockedPopupClosesTheNewTabAndCountsTheAd() {
        val h = Harness(blockPopups = true, popupMatches = true)
        h.pages["s1"] = PageContext(h.policy)
        h.popups["s1"] = "https://opener.example/"
        assertTrue(h.navigation.blockPopup("s1", "https://ads.example/pop"))
        assertEquals(listOf(h.tab.id), h.closed)
        assertEquals(1, h.adBlocks)
        assertTrue(!h.popups.containsKey("s1"))
    }

    @Test
    fun allowedPopupStaysOpen() {
        val h = Harness(blockPopups = true, popupMatches = false)
        h.pages["s1"] = PageContext(h.policy)
        h.popups["s1"] = "https://opener.example/"
        assertTrue(!h.navigation.blockPopup("s1", "https://example.com/real"))
        assertEquals(emptyList<String>(), h.closed)
        assertEquals(0, h.adBlocks)
    }
    // FIX-04: an accepted main-frame navigation is reflected at tap time.
    @Test
    fun acceptedMainFrameNavigationFiresAcceptanceOnce() {
        val h = Harness()
        h.pages["s1"] = PageContext(h.policy)
        val url = "https://example.com/next"
        assertTrue(!h.navigation.onNavigationRequest("s1", url, isMainFrame = true, isRedirect = false, hasGesture = true))
        assertEquals(listOf(h.tab.id to url), h.accepted)
    }

    @Test
    fun blockedExternalAndSubframeNavigationsDoNotFireAcceptance() {
        val blocked = Harness()
        blocked.pages["s1"] = PageContext(blocked.policy)
        assertTrue(blocked.navigation.onNavigationRequest("s1", "javascript:alert(1)", isMainFrame = true, isRedirect = false, hasGesture = true))
        assertTrue(blocked.accepted.isEmpty())

        val external = Harness()
        external.pages["s1"] = PageContext(external.policy)
        assertTrue(external.navigation.onNavigationRequest("s1", "tel:+91194", isMainFrame = true, isRedirect = false, hasGesture = true))
        assertTrue(external.accepted.isEmpty())

        val subframe = Harness()
        subframe.pages["s1"] = PageContext(subframe.policy)
        assertTrue(!subframe.navigation.onNavigationRequest("s1", "https://example.com/frame", isMainFrame = false, isRedirect = false, hasGesture = false))
        assertTrue(subframe.accepted.isEmpty())
    }

    @Test
    fun rewrittenNavigationsGoThroughLoadWithoutAcceptance() {
        val h = Harness()
        h.pages["s1"] = PageContext(h.policy)
        // A LOAD-classified URL that prepare() rewrites (e.g. an HTTPS upgrade):
        // the policy loads the target itself and must not also fire acceptance.
        h.prepared = { "https://example.com/secure" }
        assertTrue(h.navigation.onNavigationRequest("s1", "http://example.com/", isMainFrame = true, isRedirect = false, hasGesture = true))
        assertEquals(listOf("https://example.com/secure" to h.tab.id), h.loaded)
        assertTrue(h.accepted.isEmpty())
    }

}
