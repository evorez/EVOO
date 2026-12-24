package `in`.evorez.browser.engine.webview

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewDatabase
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import `in`.evorez.browser.engine.BrowserEngine
import `in`.evorez.browser.engine.DocumentView
import `in`.evorez.browser.engine.EngineCapabilities
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.engine.InterceptDecision
import `in`.evorez.browser.engine.ProfileKind
import `in`.evorez.browser.engine.ResourceRequest
import `in`.evorez.browser.engine.SessionConfig
import `in`.evorez.browser.engine.SessionDelegate
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

/**
 * Android System WebView implementation. Private tabs use a separate androidx.webkit
 * Profile (isolated cookies, storage and cache) that is wiped when the private session
 * ends and deleted on the next process start.
 */
class WebViewEngine(context: Context) : BrowserEngine {
    private val app = context.applicationContext

    /** Credentials for the app's own proxy, so WebView never asks the user for them. */
    var proxyCredentials: ((host: String, realm: String) -> Pair<String, String>?)? = null

    /** Requests made by service workers have no owning tab. Called off the main thread. */
    @Volatile
    var serviceWorkerInterceptor: ((ResourceRequest) -> InterceptDecision)? = null

    override val capabilities: EngineCapabilities by lazy {
        val info = WebViewCompat.getCurrentWebViewPackage(app)
        EngineCapabilities(
            privateProfiles = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE),
            documentStartScripts = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT),
            mediaBridge = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER),
            algorithmicDarkening = WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING),
            safeBrowsing = WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE),
            enginePackage = info?.packageName ?: "unknown",
            engineVersion = info?.versionName ?: "unknown",
        )
    }

    internal val baseUserAgent: String by lazy { WebSettings.getDefaultUserAgent(app) }

    /** The persistent Stealth profile; Personal stays on WebView's default profile. */
    private val stealthProfileName = STEALTH_PROFILE_NAME
    private var stealthProfileUsed = false

    init {
        deleteStalePrivateProfiles()
        attachServiceWorkerClient(ServiceWorkerController.getInstance())
    }

    override fun defaultUserAgent(context: Context): String = UserAgents.mobile(baseUserAgent)

    override fun createSession(context: Context, profile: ProfileKind, config: SessionConfig, delegate: SessionDelegate): EngineSession {
        require(profile == ProfileKind.NORMAL || capabilities.privateProfiles) { "Private profiles are not supported" }
        return WebViewSession(this, context, profile, config, delegate)
    }

    // Every profile call below is reached only when MULTI_PROFILE is supported
    // (see `capabilities.privateProfiles`), which lint can't follow.
    @SuppressLint("RequiresFeature")
    internal fun bindPrivateProfile(webView: WebView) {
        WebViewCompat.setProfile(webView, stealthProfileName)
        if (!stealthProfileUsed) {
            stealthProfileUsed = true
            val profile = ProfileStore.getInstance().getOrCreateProfile(stealthProfileName)
            attachServiceWorkerClient(profile.serviceWorkerController)
        }
    }

    @SuppressLint("RequiresFeature")
    internal fun cookieManager(profile: ProfileKind): CookieManager = when (profile) {
        ProfileKind.NORMAL -> CookieManager.getInstance()
        ProfileKind.PRIVATE -> ProfileStore.getInstance().getOrCreateProfile(stealthProfileName).cookieManager
    }

    override fun endPrivateSession() {
        // The stealth profile is persistent: ending its tabs never wipes its
        // cookies, storage or cache. Those are cleared only when the user asks
        // (Settings › clear browsing data also clears the stealth profile).
    }

    @SuppressLint("RequiresFeature")
    private fun deleteStalePrivateProfiles() {
        if (!capabilities.privateProfiles) return
        val store = ProfileStore.getInstance()
        // Only the ephemeral profiles of older versions are stale; the named
        // stealth profile beside them is the user's and stays.
        store.allProfileNames.filter { it.startsWith(PRIVATE_PREFIX) }.forEach { name ->
            runCatching { store.deleteProfile(name) }
        }
    }

    private fun attachServiceWorkerClient(controller: ServiceWorkerController) {
        controller.setServiceWorkerClient(object : ServiceWorkerClient() {
            override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
                val interceptor = serviceWorkerInterceptor ?: return null
                val info = ResourceRequest(request.url.toString(), request.method ?: "GET", false, request.requestHeaders ?: emptyMap())
                return if (interceptor(info) == InterceptDecision.Block) blockedResponse(info.headers) else null
            }
        })
        controller.serviceWorkerWebSettings.apply {
            allowFileAccess = false
            allowContentAccess = false
        }
    }

    @SuppressLint("RequiresFeature")
    override fun clearBrowsingData(cookies: Boolean, cache: Boolean, storage: Boolean, context: Context) {
        if (cookies) {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
        // The stealth profile's jar and storage are its own; clearing data clears both.
        if (capabilities.privateProfiles) {
            val stealth = ProfileStore.getInstance().getOrCreateProfile(stealthProfileName)
            if (cookies) stealth.cookieManager.removeAllCookies(null)
            if (storage) {
                stealth.webStorage.deleteAllData()
                stealth.geolocationPermissions.clearAll()
            }
        }
        if (storage) {
            WebStorage.getInstance().deleteAllData()
            GeolocationPermissions.getInstance().clearAll()
            WebViewDatabase.getInstance(app).clearHttpAuthUsernamePassword()
        }
        if (cache) {
            WebView(context).apply {
                clearCache(true)
                clearFormData()
                destroy()
            }
        }
    }

    override fun createDocumentView(
        context: Context,
        profile: ProfileKind,
        intercept: (ResourceRequest) -> InterceptDecision,
        onLink: (String) -> Unit,
    ): DocumentView {
        require(profile == ProfileKind.NORMAL || capabilities.privateProfiles) { "Private profiles are not supported" }
        val webView = WebView(context)
        if (profile == ProfileKind.PRIVATE) bindPrivateProfile(webView)
        return WebViewDocument(webView, intercept, onLink) { host, realm -> proxyCredentials?.invoke(host, realm) }
    }

    override fun cookieSource(profile: ProfileKind): (String) -> String? {
        if (profile == ProfileKind.PRIVATE && !capabilities.privateProfiles) return { null }
        val manager = cookieManager(profile)
        return { url -> manager.getCookie(url) }
    }

    override fun clearSiteData(url: String) {
        val uri = android.net.Uri.parse(url)
        val host = uri.host ?: return
        val manager = CookieManager.getInstance()
        val names = manager.getCookie(url)?.split(';')?.map { it.substringBefore('=').trim() }?.filter { it.isNotEmpty() }.orEmpty()
        // The jar does not reveal each cookie's domain and path, so expire every candidate scope.
        val labels = host.split('.')
        val domains = listOf<String?>(null) + (0 until (labels.size - 1).coerceAtLeast(1)).map { labels.drop(it).joinToString(".") }
        for (name in names) for (domain in domains) {
            val scope = if (domain == null) "" else "; Domain=$domain"
            manager.setCookie(url, "$name=; Max-Age=0; Path=/$scope")
        }
        manager.flush()
        WebStorage.getInstance().deleteOrigin("${uri.scheme}://${uri.encodedAuthority}")
    }

    override fun flush() = CookieManager.getInstance().flush()

    internal fun isOnline(): Boolean {
        val manager = app.getSystemService(ConnectivityManager::class.java) ?: return true
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork ?: return false) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    internal companion object {
        /** Ephemeral stealth profiles of older versions, deleted on startup. */
        const val PRIVATE_PREFIX = "evo-private-"

        /** The one persistent stealth profile, next to WebView's default profile. */
        const val STEALTH_PROFILE_NAME = "evo-stealth"

        /**
         * Stands in for a blocked request. A frame gets an empty page, where an error would show
         * WebView's own error page. Anything else fails as if it never reached a server, so pages
         * run the fallbacks they have for that. An empty success would tell them their ad script
         * loaded, and a stream WebView can't open is served as a 404, which fetch() accepts too.
         */
        fun blockedResponse(headers: Map<String, String>): WebResourceResponse {
            val frame = headers.any { (name, value) -> name.equals("Accept", true) && value.startsWith("text/html", true) }
            return if (frame) WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(ByteArray(0)))
            else WebResourceResponse("text/plain", "utf-8", Refused)
        }

        /** WebView asks how much there is before it answers the page; failing then fails the request. */
        private object Refused : InputStream() {
            override fun available(): Int = throw IOException("Blocked by EVO")
            override fun read(): Int = throw IOException("Blocked by EVO")
        }
    }
}
