package `in`.evorez.browser.blocking

import `in`.evorez.browser.blocker.BlockCategory
import `in`.evorez.browser.blocker.FilterEngine
import `in`.evorez.browser.blocker.FilterSource
import `in`.evorez.browser.engine.ResourceRequest
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.ProtectionLevel
import `in`.evorez.browser.privacy.ProtectionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RequestFilterTest {
    private val strict = ProtectionPolicy.resolve(
        BrowserSettings(protection = ProtectionLevel.STRICT),
        null,
        "example.com",
    )
    private val filter = RequestFilter(engine = { FilterEngine.empty() })

    private fun page() = PageContext(strict).apply { committed = "https://example.com/page" }

    private fun subresource(url: String) = ResourceRequest(
        url = url,
        method = "GET",
        isMainFrame = false,
        headers = mapOf("Referer" to "https://example.com/page"),
    )

    @Test
    fun strictModeNeverBlocksGoogleSignInEndpoints() {
        // The GSI client script and the sign-in button frame are third-party on every
        // site; strict mode's blunt toggles would kill the button without the exemption.
        assertNull(filter.decide(page(), subresource("https://accounts.google.com/gsi/client")))
        assertNull(filter.decide(page(), subresource("https://accounts.google.com/gsi/button")))
        assertNull(filter.decide(page(), subresource("https://accounts.google.co.uk/gsi/client")))
    }

    private val adsFilter = RequestFilter(engine = {
        FilterEngine.build(listOf(FilterSource("test", BlockCategory.ADS, listOf("||ads.example.com^").asSequence())))
    })

    @Test
    fun unknownPageContextStillConsultsEngine() {
        // Shield 2.0: no committed/pending page and no Referer must not
        // silently allow a matched host (the previous allow-by-default leak).
        val orphan = PageContext(strict)
        val request = ResourceRequest(
            url = "https://ads.example.com/banner.js",
            method = "GET",
            isMainFrame = false,
            headers = emptyMap(),
        )
        assertEquals(BlockCategory.ADS, adsFilter.decide(orphan, request))
    }

    @Test
    fun decisionsCarryReasons() {
        val blocked = adsFilter.decideDetailed(page(), subresource("https://ads.example.com/banner.js"))
        assertEquals(ShieldReason.BLOCKED_ADS, blocked.reason)
        assertEquals(BlockCategory.ADS, blocked.category)

        val disabledPolicy = ProtectionPolicy.resolve(
            BrowserSettings(shieldEnabled = false, protection = ProtectionLevel.STRICT),
            null,
            "example.com",
        )
        val disabled = adsFilter.decideDetailed(PageContext(disabledPolicy), subresource("https://ads.example.com/banner.js"))
        assertEquals(ShieldReason.USER_DISABLED, disabled.reason)
        assertNull(disabled.category)
    }

    @Test
    fun strictModeStillBlocksOtherThirdPartyScripts() {
        assertEquals(
            BlockCategory.ADS,
            filter.decide(page(), subresource("https://cdn.tracker-example.net/lib.js")),
        )
    }
}
