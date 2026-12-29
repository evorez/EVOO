package `in`.evorez.browser.browser

import `in`.evorez.browser.blocking.PageContext
import `in`.evorez.browser.engine.PageError
import `in`.evorez.browser.engine.PageErrorKind
import `in`.evorez.browser.engine.SessionConfig
import `in`.evorez.browser.model.HttpsMode
import `in`.evorez.browser.navigation.ExternalSchemes
import `in`.evorez.browser.navigation.SchemeAction
import `in`.evorez.browser.privacy.EffectivePolicy
import `in`.evorez.browser.privacy.HttpsPolicy
import `in`.evorez.browser.tabs.Tab

/**
 * Decides what happens when a page asks to navigate: which schemes load, which go
 * external, which are blocked, and when the HTTPS-only refusal stands. Extracted
 * from BrowserViewModel (a deep module: two behaviours behind a small interface)
 * so the decisions are unit-testable without a WebView. The view model owns the
 * state and supplies it through the constructor. [S] is the session type —
 * EngineSession in the app, a plain key in tests.
 */
class NavigationPolicy<S>(
    private val pages: MutableMap<S, PageContext>,
    private val ownErrors: MutableMap<String, PageError>,
    private val httpAllowedHosts: Set<String>,
    private val popupOpeners: MutableMap<S, String>,
    private val tabIds: MutableMap<S, String>,
    private val tabFor: (S) -> Tab?,
    private val prepare: (String) -> String,
    private val policyFor: (String) -> EffectivePolicy,
    private val configFor: (Tab, EffectivePolicy) -> SessionConfig,
    private val load: (String, String) -> Unit,
    private val stopSession: (S) -> Unit,
    private val configureSession: (S, SessionConfig) -> Unit,
    private val openExternal: (String, S) -> Unit,
    private val announce: (String) -> Unit,
    private val matchPopup: (String, String) -> Boolean,
    private val countAdBlocked: (PageContext?) -> Unit,
    private val closeTabLater: (String) -> Unit,
    /**
     * FIX-04: fired the moment a main-frame navigation is accepted (before
     * any network response), so the UI can reflect the destination at tap
     * time instead of at first-response time. Not fired for navigations
     * the policy rewrites into `load`, blocks, or sends external.
     */
    private val onNavigationAccepted: (session: S, tabId: String, url: String) -> Unit = { _, _, _ -> },
) {
    fun onNavigationRequest(session: S, url: String, isMainFrame: Boolean, isRedirect: Boolean, hasGesture: Boolean): Boolean {
        val tab = tabFor(session) ?: return false
        when (ExternalSchemes.classify(url, isMainFrame)) {
            SchemeAction.BLOCK -> {
                if (isMainFrame) announce("Blocked an unsafe link")
                return true
            }
            SchemeAction.EXTERNAL -> {
                if (hasGesture || (isRedirect && isMainFrame)) openExternal(url, session)
                return true
            }
            SchemeAction.LOAD -> Unit
        }
        if (!isMainFrame) return false
        val page = pages[session] ?: return false
        if (blockPopup(session, url)) return true
        val target = prepare(url)
        if (target != url) {
            load(target, tab.id)
            return true
        }
        val policy = policyFor(url)
        if (policy.toggles.httpsMode == HttpsMode.HTTPS_ONLY && HttpsPolicy.shouldUpgrade(url, HttpsMode.HTTPS_ONLY, httpAllowedHosts)) {
            // The secure server sent us back to HTTP: refuse instead of looping.
            ownErrors[tab.id] = PageError(PageErrorKind.HTTPS_ONLY, url)
            stopSession(session)
            return true
        }
        page.policy = policy
        page.pending = url
        configureSession(session, configFor(tab, policy))
        onNavigationAccepted(session, tab.id, url)
        return false
    }

    fun blockPopup(session: S, url: String): Boolean {
        val opener = popupOpeners[session] ?: return false
        if (url == "about:blank") return false
        popupOpeners.remove(session)
        val blocked = policyFor(opener).toggles.blockPopups && matchPopup(url, opener)
        if (blocked) {
            countAdBlocked(pages[session])
            val tabId = tabIds[session]
            if (tabId != null) closeTabLater(tabId) else announce("Popup blocked")
        }
        return blocked
    }
}
