package `in`.evorez.browser.dns

import android.annotation.SuppressLint
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.DnsProfile
import java.net.Authenticator
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.URL
import java.util.Base64
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

/**
 * EVO's own encrypted DNS. WebView has no resolver setting, so when a resolver is
 * chosen, pages go through [LocalProxy] on a loopback address, which looks names up
 * over DoH or DoT and tunnels the (still end-to-end encrypted) traffic. EVO's own
 * requests use it too. Other apps are unaffected.
 */
class EncryptedDns {
    sealed interface State {
        /** Android's resolver, including the system Private DNS setting. */
        data object System : State
        data class Active(val profile: DnsProfile) : State
        data class Failed(val reason: String) : State
    }

    /** Whether this WebView can send pages through EVO. */
    val supported: Boolean by lazy { WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE) }

    private val mutableState = MutableStateFlow<State>(State.System)
    val state: StateFlow<State> get() = mutableState

    /** The profile whose routing WebView has confirmed; null until the first change applies. */
    private val applied = MutableStateFlow<String?>(null)

    private val lookups = Executors.newCachedThreadPool()
    private val direct = java.util.concurrent.Executor { it.run() }

    @Volatile private var resolver: HostResolver = SystemResolver

    private val proxy by lazy { LocalProxy({ resolver }) }

    @Volatile private var active = false

    private var exchange: AutoCloseable? = null

    private var authenticatorInstalled = false

    /** Applies the choice in [settings]. Call on the main thread. */
    // Every ProxyController call is behind `supported`, which lint can't follow.
    @SuppressLint("RequiresFeature")
    fun apply(settings: BrowserSettings) {
        val profile = chosen(settings)
        val key = profile?.let(::keyOf) ?: SYSTEM_KEY
        if (key == appliedKey) return
        appliedKey = key
        exchange?.close()
        exchange = null
        if (profile == null || !supported) {
            stop(key, State.System)
            return
        }
        try {
            val dns = profile.dohUrl?.let { DohExchange(it) }
                ?: DotExchange(requireNotNull(profile.dotHost), profile.bootstrapIps).also { exchange = it }
            resolver = EncryptedResolver(dns, lookups)
            proxy.start()
            installAuthenticator()
            active = true
            mutableState.value = State.Active(profile)
            val config = ProxyConfig.Builder().addProxyRule(proxy.authority).build()
            ProxyController.getInstance().setProxyOverride(config, direct) { applied.value = key }
        } catch (e: Exception) {
            stop(key, State.Failed(e.message ?: "It could not be started"))
        }
    }

    private var appliedKey: String? = null

    @SuppressLint("RequiresFeature")
    private fun stop(key: String, state: State) {
        val wasActive = active
        active = false
        resolver = SystemResolver
        mutableState.value = state
        if (wasActive && supported) {
            ProxyController.getInstance().clearProxyOverride(direct) { applied.value = key }
            proxy.close()
        } else {
            applied.value = key
        }
    }

    /** Suspends until WebView routes pages the way [settings] ask. */
    suspend fun awaitApplied(settings: BrowserSettings) {
        val key = chosen(settings)?.let(::keyOf) ?: SYSTEM_KEY
        applied.first { it == key }
    }

    private fun chosen(settings: BrowserSettings): DnsProfile? =
        settings.encryptedDnsProfileId?.let { id -> DnsProfiles.all(settings.customDnsProfiles).firstOrNull { it.id == id } }

    private fun keyOf(profile: DnsProfile) = "${profile.id} ${profile.dohUrl} ${profile.dotHost}"

    /** Opens EVO's own requests through the same route as pages. */
    fun open(url: URL): HttpURLConnection {
        if (!active) return url.openConnection() as HttpURLConnection
        val connection = url.openConnection(Proxy(Proxy.Type.HTTP, InetSocketAddress(proxy.address, proxy.port))) as HttpURLConnection
        // For plain http the header goes with the request; tunnels ask the Authenticator.
        if (url.protocol.equals("http", ignoreCase = true)) {
            val token = Base64.getEncoder().encodeToString("${proxy.username}:${proxy.password}".toByteArray())
            connection.setRequestProperty("Proxy-Authorization", "Basic $token")
        }
        return connection
    }

    /** Answers WebView when the local proxy asks who is calling. */
    fun credentialsFor(host: String, realm: String): Pair<String, String>? =
        if (active && realm == LocalProxy.REALM && host == proxy.address.hostAddress) proxy.username to proxy.password else null

    /** Why [host] recently couldn't be reached through EVO's DNS, if it couldn't. */
    fun failureFor(host: String): String? = if (active) proxy.failureFor(host) else null

    private fun installAuthenticator() {
        if (authenticatorInstalled) return
        authenticatorInstalled = true
        Authenticator.setDefault(object : Authenticator() {
            override fun getPasswordAuthentication(): PasswordAuthentication? {
                val ours = requestorType == RequestorType.PROXY && active && requestingPort == proxy.port &&
                    (requestingSite == null || requestingSite == proxy.address)
                return if (ours) PasswordAuthentication(proxy.username, proxy.password.toCharArray()) else null
            }
        })
    }

    private companion object {
        const val SYSTEM_KEY = "system"
    }
}
