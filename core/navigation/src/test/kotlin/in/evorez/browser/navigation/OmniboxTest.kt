package `in`.evorez.browser.navigation

import `in`.evorez.browser.model.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OmniboxTest {
    private val omnibox = Omnibox()
    private val engines = SearchEngines.builtIn
    private val ddg = engines.first()

    private fun classify(input: String) = omnibox.classify(input, engines, ddg)

    private fun assertNavigates(input: String, url: String) {
        val result = classify(input)
        assertTrue("$input → $result", result is OmniboxResult.Navigate)
        assertEquals(url, result!!.url)
    }

    private fun assertSearches(input: String) {
        val result = classify(input)
        assertTrue("$input → $result", result is OmniboxResult.Search)
    }

    @Test fun recognisesAddresses() {
        assertNavigates("example.com", "https://example.com")
        assertNavigates("  Example.COM/Path?q=1 ", "https://Example.COM/Path?q=1")
        assertNavigates("srinagar.gov.in", "https://srinagar.gov.in")
        assertNavigates("localhost:8080", "http://localhost:8080")
        assertNavigates("192.168.1.1/admin", "http://192.168.1.1/admin")
        assertNavigates("[::1]:3000", "http://[::1]:3000")
        assertNavigates("8.8.8.8", "https://8.8.8.8")
        assertNavigates("http://neverssl.com", "http://neverssl.com")
        assertNavigates("example.com/a b", "https://example.com/a%20b")
        assertNavigates("müller.de", "https://müller.de")
        assertNavigates("about:blank", "about:blank")
    }

    @Test fun recognisesQueries() {
        listOf(
            "weather in srinagar", "3.14", "node.js", "hello.", ".com", "me@example.com",
            "example.com schedule", "C:\\Users", "what is https", "foo:bar", "a..b.com",
        ).forEach(::assertSearches)
    }

    @Test fun neverExecutesScriptOrLocalSchemes() {
        listOf("javascript:alert(1)", "data:text/html,hi", "file:///etc/hosts", "content://x").forEach(::assertSearches)
    }

    @Test fun keywordShortcutsAndForcedSearch() {
        val google = classify("!g liquid glass") as OmniboxResult.Search
        assertEquals("google", google.engine.id)
        assertEquals("liquid glass", google.query)
        assertEquals("https://www.google.com/search?q=liquid+glass", google.url)
        assertSearches("?example.com")
        val custom = SearchEngine("w", "Wiki", "https://en.wikipedia.org/w/index.php?search=%s", keyword = "w")
        val wiki = omnibox.classify("w Dal Lake", engines + custom, ddg) as OmniboxResult.Search
        assertEquals("https://en.wikipedia.org/w/index.php?search=Dal+Lake", wiki.url)
    }

    @Test fun externalSchemes() {
        assertTrue(classify("tel:+91194") is OmniboxResult.External)
        assertEquals(SchemeAction.BLOCK, ExternalSchemes.classify("data:text/html,x", isMainFrame = true))
        assertEquals(SchemeAction.LOAD, ExternalSchemes.classify("data:image/png;base64,x", isMainFrame = false))
        assertEquals(SchemeAction.BLOCK, ExternalSchemes.classify("file:///sdcard/a", isMainFrame = false))
        assertEquals(SchemeAction.EXTERNAL, ExternalSchemes.classify("intent://x#Intent;end", isMainFrame = true))
    }

    @Test fun suggestionsAndTemplates() {
        assertEquals(listOf("kashmir", "kashmir weather"), SearchEngines.parseSuggestions("""["kas",["kashmir","kashmir weather"]]"""))
        assertEquals(emptyList<String>(), SearchEngines.parseSuggestions("<html>"))
        assertTrue(SearchEngines.isValidTemplate("https://x.com/?q=%s"))
        assertTrue(!SearchEngines.isValidTemplate("javascript:%s"))
    }

    @Test fun displayLabels() {
        assertEquals("example.com", UrlDisplay.hostLabel("https://www.example.com/x"))
        assertEquals("", UrlDisplay.hostLabel(NEW_TAB_URL))
        // Cyrillic lookalike of "apple" stays punycode.
        assertEquals("xn--80ak6aa92e.com", UrlDisplay.safeUnicode("xn--80ak6aa92e.com"))
        assertEquals("müller.de", UrlDisplay.safeUnicode("xn--mller-kva.de"))
    }
}
