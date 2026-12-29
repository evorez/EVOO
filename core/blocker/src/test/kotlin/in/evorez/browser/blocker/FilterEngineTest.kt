package `in`.evorez.browser.blocker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterEngineTest {
    private fun engine(vararg rules: String, category: BlockCategory = BlockCategory.ADS) =
        FilterEngine.build(listOf(FilterSource("test", category, rules.asSequence())))

    private val page = "https://news.example.com/story"

    private fun FilterEngine.blocks(url: String, types: Int = ResourceTypes.SCRIPT, pageUrl: String = page) =
        match(url, pageUrl, types) != null

    @Test fun hostRulesMatchSubdomainsOnly() {
        val e = engine("||doubleclick.net^")
        assertTrue(e.blocks("https://ad.doubleclick.net/x.js"))
        assertTrue(e.blocks("https://doubleclick.net/x.js"))
        assertFalse(e.blocks("https://notdoubleclick.net/x.js"))
        assertFalse(e.blocks("https://doubleclick.net.evil.com/x.js"))
    }

    @Test fun duplicateRulesAcrossListsAreEnforcedOnce() {
        // EVO-03: the same rule in EasyList and inside AdGuard Base must be
        // kept once — parsed stats still count what each list contained.
        val e = FilterEngine.build(
            listOf(
                FilterSource("a", BlockCategory.ADS, sequenceOf("||ads.example.net^", "/banner.js", "example.com##.ad")),
                FilterSource("b", BlockCategory.ADS, sequenceOf("||ads.example.net^", "/banner.js", "||other.example.net^")),
            ),
        )
        assertEquals(2, e.statsBySource.getValue("a").network) // 1 host + 1 pattern; cosmetic counted separately
        assertEquals(3, e.statsBySource.getValue("b").network)
        // 3 unique network rules (dup host + dup pattern kept once) + 1 cosmetic.
        assertEquals(4, e.activeRuleCount)
        assertTrue(e.blocks("https://cdn.ads.example.net/banner.js"))
        assertTrue(e.blocks("https://x.net/banner.js"))
    }

    @Test fun differentOptionsAreNotDuplicates() {
        val e = FilterEngine.build(
            listOf(
                FilterSource("a", BlockCategory.ADS, sequenceOf("||ads.example.net^", "||ads.example.net^\$script")),
            ),
        )
        assertEquals(2, e.activeRuleCount)
    }

    @Test fun navigationIsNotBlockedByPlainHostRules() {
        val e = engine("||ads.example.net^")
        assertFalse(e.blocks("https://ads.example.net/", ResourceTypes.DOCUMENT, "https://ads.example.net/"))
    }

    @Test fun partyAndTypeOptions() {
        val e = engine("||cdn.tracker.io^\$third-party,script", "||widgets.com^\$~third-party")
        assertTrue(e.blocks("https://cdn.tracker.io/a.js"))
        assertFalse(e.blocks("https://cdn.tracker.io/a.png", ResourceTypes.IMAGE))
        assertFalse(e.blocks("https://cdn.tracker.io/a.js", pageUrl = "https://www.tracker.io/"))
        assertTrue(e.blocks("https://widgets.com/w.js", pageUrl = "https://widgets.com/"))
        assertFalse(e.blocks("https://widgets.com/w.js"))
    }

    @Test fun domainOptionIncludesAndExcludes() {
        val e = engine("/banner-ad.\$domain=example.com|~blog.example.com")
        assertTrue(e.blocks("https://img.net/banner-ad.png", ResourceTypes.IMAGE))
        assertFalse(e.blocks("https://img.net/banner-ad.png", ResourceTypes.IMAGE, "https://blog.example.com/"))
        assertFalse(e.blocks("https://img.net/banner-ad.png", ResourceTypes.IMAGE, "https://other.org/"))
    }

    @Test fun wildcardsSeparatorsAndAnchors() {
        val e = engine("/ads/*/unit^", "|https://promo.", ".swf|", "||site.org/track?*id=")
        assertTrue(e.blocks("https://a.com/ads/v2/unit?x=1"))
        assertTrue(e.blocks("https://a.com/ads/v2/unit"))
        assertFalse(e.blocks("https://a.com/ads/v2/units"))
        assertTrue(e.blocks("https://promo.shop.com/x"))
        assertFalse(e.blocks("https://a.com/?u=https://promo.shop.com/x"))
        assertTrue(e.blocks("https://a.com/movie.swf"))
        assertFalse(e.blocks("https://a.com/movie.swf?x"))
        assertTrue(e.blocks("https://www.site.org/track?a=1&id=2"))
    }

    @Test fun exceptionsImportantAndBadfilter() {
        val e = engine("||metrics.com^", "@@||metrics.com/allowed/\$script", "||pixel.com^\$important", "@@||pixel.com^")
        assertTrue(e.blocks("https://metrics.com/collect.js"))
        assertFalse(e.blocks("https://metrics.com/allowed/lib.js"))
        assertTrue(e.blocks("https://pixel.com/p.js"))
        val bad = engine("||old.com^\$script", "||old.com^\$script,badfilter")
        assertFalse(bad.blocks("https://old.com/a.js"))
    }

    @Test fun documentExceptionDisablesBlockingForThePage() {
        val e = engine("||ads.com^", "@@||news.example.com^\$document")
        assertFalse(e.blocks("https://ads.com/a.js"))
        assertTrue(e.blocks("https://ads.com/a.js", pageUrl = "https://other.org/"))
        assertTrue(e.cosmeticsFor(page).disabled)
    }

    @Test fun regexRulesRequireADomainAndOthersAreUnsupported() {
        val e = engine("/ad[0-9]+\\.js/\$domain=example.com", "/tracker[0-9]/", "||x.com^\$redirect=noop.js", "||y.com^\$removeparam=id", "||z.com^\$csp=script-src")
        assertTrue(e.blocks("https://cdn.net/ad12.js"))
        assertEquals(4, e.statsBySource.getValue("test").unsupported)
        assertEquals(1, e.statsBySource.getValue("test").network)
    }

    @Test fun hostsFileSyntaxAndCategories() {
        val e = FilterEngine.build(
            listOf(
                FilterSource("hosts", BlockCategory.TRACKERS, sequenceOf("# comment", "0.0.0.0 telemetry.vendor.com", "127.0.0.1 localhost")),
                FilterSource("ads", BlockCategory.ADS, sequenceOf("! title", "[Adblock Plus 2.0]", "||banners.com^")),
            ),
        )
        assertEquals(BlockCategory.TRACKERS, e.match("https://telemetry.vendor.com/t", page, ResourceTypes.XHR)!!.category)
        assertEquals(BlockCategory.ADS, e.match("https://banners.com/b.gif", page, ResourceTypes.IMAGE)!!.category)
        assertNull(e.match("http://localhost/x", page, ResourceTypes.XHR))
    }

    @Test fun matchCaseAndPopupRules() {
        val e = engine("/AdBanner\$match-case", "||popunder.com^\$popup")
        assertTrue(e.blocks("https://a.com/AdBanner.gif", ResourceTypes.IMAGE))
        assertFalse(e.blocks("https://a.com/adbanner.gif", ResourceTypes.IMAGE))
        assertNotNull(e.matchPopup("https://popunder.com/landing", page))
        assertFalse(e.blocks("https://popunder.com/x.js"))
    }

    @Test fun cosmeticRules() {
        val e = engine(
            "##.ad-banner", "###sponsored", "news.example.com##.promo", "example.com#@#.ad-banner",
            "~example.org##.generic-unless-org", "google.*##.entity", "##.x{color:red}", "a.com#?#div:has-text(Ad)", "##+js(noop)",
        )
        val cosmetics = e.cosmeticsFor(page)
        assertTrue(cosmetics.selectors.contains(".promo"))
        assertTrue(cosmetics.selectors.contains(".generic-unless-org"))
        assertEquals(listOf(".ad-banner"), cosmetics.genericExceptions)
        assertFalse(e.cosmeticsFor("https://example.org/").selectors.contains(".generic-unless-org"))
        assertTrue(e.cosmeticsFor("https://www.google.co.in/").selectors.contains(".entity"))
        val sheet = e.cosmetics.genericStylesheet
        assertTrue(sheet.contains(".ad-banner{display:none!important}"))
        assertFalse(sheet.contains("color:red"))
        assertEquals(3, e.statsBySource.getValue("test").unsupported)
    }

    @Test fun elemhideAndGenerichideExceptions() {
        val e = engine("##.g", "a.com##.s", "@@||a.com^\$generichide", "@@||b.com^\$elemhide")
        val a = e.cosmeticsFor("https://a.com/")
        assertFalse(a.disabled)
        assertTrue(a.genericDisabled)
        assertEquals(listOf(".s"), a.selectors)
        assertTrue(e.cosmeticsFor("https://b.com/").disabled)
    }

    @Test fun requestTypeInference() {
        assertEquals(ResourceTypes.DOCUMENT, RequestTypes.infer("https://a.com/", emptyMap(), true))
        assertEquals(ResourceTypes.SCRIPT, RequestTypes.infer("https://a.com/x.js?v=1", emptyMap(), false))
        assertEquals(ResourceTypes.IMAGE, RequestTypes.infer("https://a.com/img", mapOf("accept" to "image/webp,*/*"), false))
        assertTrue(RequestTypes.infer("https://a.com/api", mapOf("Accept" to "*/*"), false) and ResourceTypes.XHR != 0)
    }

    /** EasyPrivacy's `*$ping,third-party` must only stop real pings. */
    @Test fun pingRulesDoNotCatchUntypedRequests() {
        val e = engine("*\$ping,third-party", "||sounds.com^\$ping")
        val untyped = mapOf("Accept" to "*/*")
        for (url in listOf("https://js.payments.com/v3/", "https://api.other.net/v1/items", "https://sounds.com/api/tracks")) {
            assertFalse(url, e.blocks(url, RequestTypes.infer(url, untyped, false), "https://sounds.com/"))
        }
        val ping = RequestTypes.infer("https://api.other.net/hit", mapOf("Ping-To" to "https://a.com/", "Content-Type" to "text/ping"), false)
        assertEquals(ResourceTypes.PING, ping)
        assertTrue(e.blocks("https://api.other.net/hit", ping, "https://sounds.com/"))
    }

    @Test fun matchingStaysFastWithLargeLists() {
        val rules = (0 until 30_000).asSequence().flatMap { sequenceOf("||ads$it.example-network.com^", "/promo-unit$it/*\$image") }
        val e = FilterEngine.build(listOf(FilterSource("big", BlockCategory.ADS, rules)))
        val start = System.nanoTime()
        var blocked = 0
        repeat(20_000) { i ->
            if (e.match("https://cdn.site.com/assets/$i/promo-unit${i % 60_000}/banner.png", page, ResourceTypes.IMAGE) != null) blocked++
        }
        val millis = (System.nanoTime() - start) / 1_000_000
        println("20k lookups against ${e.networkRuleCount} rules: $millis ms")
        assertEquals(20_000, blocked)
        assertTrue("lookups took $millis ms; matching is probably scanning every rule", millis < 15_000)
    }
}

class BaselineListTest {
    // FIX-08 removed ad blocking: the bundled baseline is tracker-only, so a
    // known ads URL must pass through while known trackers stay blocked.
    @Test fun baselineBlocksKnownTrackersAndLeavesAdsAlone() {
        val engine = FilterEngine.build(FilterListCatalog.bundledSources())
        assertEquals(0, engine.statsBySource.values.sumOf { it.unsupported })
        val page = "https://news.example.com/"
        assertNull(engine.match("https://securepubads.g.doubleclick.net/tag/js/gpt.js", page, ResourceTypes.SCRIPT))
        assertEquals(BlockCategory.TRACKERS, engine.match("https://www.google-analytics.com/g/collect?v=2", page, ResourceTypes.XHR)?.category)
        assertNull(engine.match("https://www.example.com/app.js", page, ResourceTypes.SCRIPT))
        assertNull(engine.match("https://en.wikipedia.org/wiki/Advertising", page, ResourceTypes.DOCUMENT))
    }
}
