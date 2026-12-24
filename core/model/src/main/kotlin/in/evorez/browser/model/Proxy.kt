package `in`.evorez.browser.model

/**
 * Marks the DNS proxy's own "can't reach this site" reply to a plain HTTP page, so the
 * browser can show its error page instead. The proxy strips it from sites' responses.
 */
const val PROXY_UNREACHABLE_HEADER = "X-Evo-Proxy-Unreachable"
