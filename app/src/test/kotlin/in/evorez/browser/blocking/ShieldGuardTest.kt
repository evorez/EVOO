package `in`.evorez.browser.blocking

import org.junit.Assert.assertTrue
import org.junit.Test

class ShieldGuardTest {

    @Test
    fun guardCarriesBundledHostsPathsAndExemptions() {
        val script = ShieldGuard.build(setOf("example.com"))
        // Original EVO hardcoded host, folded into the VIA baseline.
        assertTrue(script.contains("doubleclick.net"))
        // VIA path marker.
        assertTrue(script.contains("/ads/"))
        // Built-in exempt host (SPA surfaces that break under fetch filtering).
        assertTrue(script.contains("github.com"))
        // Caller-disabled site embedded as exempt.
        assertTrue(script.contains("example.com"))
    }

    @Test
    fun guardWrapsEveryJsChannel() {
        val script = ShieldGuard.build(emptySet())
        assertTrue(script.contains("__evoShieldGuard"))
        assertTrue(script.contains("XMLHttpRequest"))
        assertTrue(script.contains("sendBeacon"))
        assertTrue(script.contains("WebSocket"))
        assertTrue(script.contains("Failed to fetch"))
    }

    @Test
    fun guardExcludesBenchmarkScopedRules() {
        val script = ShieldGuard.build(emptySet())
        assertTrue(!script.contains("turtlecute"))
        assertTrue(!script.contains("superadblocktest"))
    }
}
