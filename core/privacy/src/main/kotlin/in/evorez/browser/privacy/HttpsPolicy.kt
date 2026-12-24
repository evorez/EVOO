package `in`.evorez.browser.privacy

import `in`.evorez.browser.model.HttpsMode
import `in`.evorez.browser.model.ParsedUrl
import `in`.evorez.browser.model.isLocalHost

/** HTTPS-first / HTTPS-only decisions. Certificate errors are never bypassed. */
object HttpsPolicy {
    fun shouldUpgrade(url: String, mode: HttpsMode, httpAllowedHosts: Set<String>): Boolean {
        if (mode == HttpsMode.OFF) return false
        val parsed = ParsedUrl.parse(url) ?: return false
        if (parsed.scheme != "http") return false
        if (parsed.port != null && parsed.port != 80) return false
        if (parsed.host.isEmpty() || isLocalHost(parsed.host) || parsed.host.endsWith(".onion")) return false
        return parsed.host !in httpAllowedHosts
    }

    fun upgrade(url: String): String {
        if (!url.startsWith("http:", ignoreCase = true)) return url
        val secure = "https:" + url.substring(5)
        return secure.replaceFirst(Regex("^(https://[^/?#]*?):80(?=$|[/?#])"), "$1")
    }

    fun downgrade(url: String): String =
        if (url.startsWith("https:", ignoreCase = true)) "http:" + url.substring(6) else url
}

/**
 * Tracks recent upgrades so a server that redirects HTTPS back to HTTP does not
 * loop: a second request for the same upgraded URL within the window is allowed.
 */
class UpgradeTracker(private val windowMillis: Long = 8_000, private val clock: () -> Long = System::currentTimeMillis) {
    private val recent = LinkedHashMap<String, Long>()

    /** Records an upgrade of [httpUrl]; returns false when it was upgraded very recently. */
    @Synchronized
    fun recordUpgrade(httpUrl: String): Boolean {
        val now = clock()
        recent.entries.removeAll { now - it.value > windowMillis }
        val loop = httpUrl in recent
        recent[httpUrl] = now
        if (recent.size > 64) recent.remove(recent.keys.first())
        return !loop
    }
}
