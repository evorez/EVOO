package `in`.evorez.browser.model

import java.net.IDN

/**
 * A lenient URL decomposition. Unlike [java.net.URI] it accepts the characters real
 * web URLs contain (`|`, `{`, spaces in queries), and it never performs I/O.
 */
data class ParsedUrl(
    val scheme: String,
    val userInfo: String?,
    /** Lower-cased host without brackets for IPv6; empty for opaque URLs. */
    val host: String,
    val port: Int?,
    /** Path, query and fragment, exactly as written. */
    val rest: String,
) {
    val isWeb: Boolean get() = scheme == "http" || scheme == "https"

    companion object {
        private val SCHEME = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):")

        fun parse(url: String): ParsedUrl? {
            val match = SCHEME.find(url) ?: return null
            val scheme = match.groupValues[1].lowercase()
            var remainder = url.substring(match.value.length)
            if (!remainder.startsWith("//")) {
                return ParsedUrl(scheme, null, "", null, remainder)
            }
            remainder = remainder.substring(2)
            val end = remainder.indexOfFirst { it == '/' || it == '?' || it == '#' || it == '\\' }
            var authority = if (end >= 0) remainder.substring(0, end) else remainder
            val rest = if (end >= 0) remainder.substring(end) else ""
            var userInfo: String? = null
            val at = authority.lastIndexOf('@')
            if (at >= 0) {
                userInfo = authority.substring(0, at)
                authority = authority.substring(at + 1)
            }
            var port: Int? = null
            val host: String
            if (authority.startsWith("[")) {
                val close = authority.indexOf(']')
                if (close < 0) return null
                host = authority.substring(1, close)
                val after = authority.substring(close + 1)
                if (after.startsWith(":")) port = after.substring(1).toIntOrNull()
            } else {
                val colon = authority.lastIndexOf(':')
                if (colon >= 0) {
                    port = authority.substring(colon + 1).toIntOrNull()
                    host = authority.substring(0, colon)
                } else {
                    host = authority
                }
            }
            return ParsedUrl(scheme, userInfo, host.lowercase().trimEnd('.'), port, rest)
        }
    }
}

/** Host of a web URL, or null for non-web and unparsable URLs. */
fun hostOf(url: String?): String? {
    if (url == null) return null
    val parsed = ParsedUrl.parse(url) ?: return null
    return parsed.host.takeIf { it.isNotEmpty() && parsed.isWeb }
}

/** ASCII (punycode) form of a host, or the input when it cannot be converted. */
fun asciiHost(host: String): String =
    runCatching { IDN.toASCII(host, IDN.ALLOW_UNASSIGNED).lowercase() }.getOrDefault(host.lowercase())

private val IPV4 = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

fun isIpv4(host: String): Boolean {
    val m = IPV4.matchEntire(host) ?: return false
    return m.groupValues.drop(1).all { it.toInt() in 0..255 }
}

fun isIpAddress(host: String): Boolean = isIpv4(host) || (host.contains(':') && host.all { it.isLetterOrDigit() || it == ':' || it == '.' || it == '%' })

/** Loopback, link-local, private-range and mDNS hosts, which are never upgraded to HTTPS. */
fun isLocalHost(host: String): Boolean {
    val h = host.lowercase().removePrefix("[").removeSuffix("]")
    if (h == "localhost" || h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".internal")) return true
    if (h.endsWith(".lan") || h.endsWith(".home.arpa")) return true
    if (isIpv4(h)) {
        val p = h.split('.').map { it.toInt() }
        return p[0] == 10 || p[0] == 127 || p[0] == 0 ||
            (p[0] == 172 && p[1] in 16..31) ||
            (p[0] == 192 && p[1] == 168) ||
            (p[0] == 169 && p[1] == 254)
    }
    return h == "::1" || h.startsWith("fe80:") || h.startsWith("fd") && h.contains(':') || h.startsWith("fc") && h.contains(':')
}

/** True when `host` equals `domain` or is a subdomain of it. */
fun hostMatches(host: String, domain: String): Boolean =
    host == domain || (host.length > domain.length && host.endsWith(domain) && host[host.length - domain.length - 1] == '.')
