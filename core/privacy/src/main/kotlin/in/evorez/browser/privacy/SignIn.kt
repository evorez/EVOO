package `in`.evorez.browser.privacy

import `in`.evorez.browser.model.hostOf

/**
 * Sign-in providers whose pages, scripts and pop-ups must keep working.
 *
 * Google and Apple sign-in run in a WebView popup or iframe and rely on
 * cross-site cookies. Blocking third-party cookies, pop-ups or filter-list
 * requests for these hosts breaks "Continue with Google" (for example on
 * GitHub) and "Sign in with Apple" (for example on GoDaddy), so EVO exempts
 * them when the sign-in toggles are on.
 */
object SignIn {
    /** Exact hosts, plus any subdomain of a suffix entry. */
    private val HOSTS = setOf(
        "accounts.google.com",
        "appleid.apple.com",
        "login.microsoftonline.com",
        "login.live.com",
        "login.yahoo.com",
        "auth0.com",
        "okta.com",
        "onelogin.com",
        "duosecurity.com",
        "accounts.google.co.uk",
        "accounts.google.ca",
        "accounts.google.com.au",
        "accounts.google.de",
        "accounts.google.fr",
        "accounts.google.co.in",
        "accounts.google.com.br",
        "accounts.google.co.jp",
        "accounts.google.it",
        "accounts.google.es",
        "accounts.google.nl",
        "accounts.google.se",
        "accounts.google.no",
        "accounts.google.dk",
        "accounts.google.fi",
        "accounts.google.be",
        "accounts.google.ch",
        "accounts.google.at",
        "accounts.google.ie",
        "accounts.google.pt",
        "accounts.google.pl",
        "accounts.google.cz",
        "accounts.google.hu",
        "accounts.google.gr",
        "accounts.google.ro",
        "accounts.google.bg",
        "accounts.google.hr",
        "accounts.google.sk",
        "accounts.google.si",
        "accounts.google.ee",
        "accounts.google.lv",
        "accounts.google.lt",
        "accounts.google.is",
        "accounts.google.co.nz",
        "accounts.google.co.za",
        "accounts.google.com.mx",
        "accounts.google.com.ar",
        "accounts.google.com.tr",
        "accounts.google.com.sa",
        "accounts.google.com.ae",
        "accounts.google.com.eg",
        "accounts.google.com.pk",
        "accounts.google.com.bd",
        "accounts.google.com.ng",
        "accounts.google.com.ke",
        "accounts.google.com.gh",
    )

    /** True when [host] is a sign-in provider (or a subdomain of one). */
    fun isProvider(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val h = host.lowercase().trimEnd('.')
        if (h in HOSTS) return true
        // Subdomains such as eu.auth0.com or mycompany.okta.com.
        return HOSTS.any { suffix -> h.endsWith(".$suffix") }
    }

    /** True when [url] points at a sign-in provider. */
    fun isProviderUrl(url: String?): Boolean = isProvider(hostOf(url.orEmpty()))

    /** True when [url] is a sign-in provider page, including its login paths. */
    fun isSignInUrl(url: String?): Boolean = isProviderUrl(url)
}
