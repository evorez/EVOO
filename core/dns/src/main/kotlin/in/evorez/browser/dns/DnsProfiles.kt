package `in`.evorez.browser.dns

import `in`.evorez.browser.model.DnsProfile
import `in`.evorez.browser.model.asciiHost
import `in`.evorez.browser.model.isIpAddress

/** Public resolvers with their published DoH and DoT endpoints. */
object DnsProfiles {
    val builtIn = listOf(
        DnsProfile("cloudflare", "Cloudflare", "https://cloudflare-dns.com/dns-query", "one.one.one.one", listOf("1.1.1.1", "1.0.0.1"), builtIn = true),
        DnsProfile("google", "Google", "https://dns.google/dns-query", "dns.google", listOf("8.8.8.8", "8.8.4.4"), builtIn = true),
        DnsProfile("quad9", "Quad9", "https://dns.quad9.net/dns-query", "dns.quad9.net", listOf("9.9.9.9", "149.112.112.112"), builtIn = true),
        DnsProfile("adguard", "AdGuard", "https://dns.adguard-dns.com/dns-query", "dns.adguard-dns.com", listOf("94.140.14.14", "94.140.15.15"), builtIn = true),
        DnsProfile("nextdns", "NextDNS", "https://dns.nextdns.io", "dns.nextdns.io", listOf("45.90.28.0", "45.90.30.0"), builtIn = true),
    )

    fun all(custom: List<DnsProfile>): List<DnsProfile> = builtIn + custom

    /** The profile whose DoT host the system is using, if any. */
    fun forDotHost(host: String?, custom: List<DnsProfile>): DnsProfile? {
        val wanted = host?.lowercase()?.trimEnd('.') ?: return null
        return all(custom).firstOrNull { it.dotHost?.lowercase() == wanted }
            // NextDNS configuration IDs are subdomains of dns.nextdns.io.
            ?: builtIn.firstOrNull { it.id == "nextdns" && wanted.endsWith(".dns.nextdns.io") }
    }

    /** Returns an error message, or null when [url] is a usable DoH endpoint. */
    fun validateDohUrl(url: String): String? {
        val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return "Enter a valid URL"
        return when {
            uri.scheme?.lowercase() != "https" -> "DoH endpoints must use https://"
            uri.host.isNullOrBlank() -> "The URL needs a host name"
            uri.userInfo != null -> "Credentials in the URL are not supported"
            url.contains("{") -> "Enter the endpoint without the {?dns} template suffix"
            else -> null
        }
    }

    /** Android's Private DNS requires a host name, not an IP address. */
    fun validateDotHost(host: String): String? {
        val value = host.trim().trimEnd('.')
        if (value.isEmpty()) return "Enter a host name"
        if (isIpAddress(value)) return "Private DNS needs a host name, not an IP address"
        val ascii = asciiHost(value)
        val labels = ascii.split('.')
        val valid = ascii.length <= 253 && labels.size >= 2 &&
            labels.all { label -> label.length in 1..63 && label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' } && !label.startsWith('-') && !label.endsWith('-') }
        return if (valid) null else "Enter a valid host name"
    }
}
