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

    @Test fun navigationIsNotBlockedByPlainHostRules() {
        val e = engine("||ads.example.net^")
        assertFalse(e.blocks("https://ads.example.net/", ResourceTypes.DOCUMENT, "https://ads.example.net/"))
    }

    @Test fun hostRulesSpareTheSiteTheyNameWhenItIsOpened() {
        val e = engine("||tracker.example^", "||cdn.tracker.example/ad.js")
        assertTrue(e.blocks("https://api.tracker.example/app.js"))
        assertFalse(e.blocks("https://api.tracker.example/app.js", pageUrl = "https://www.tracker.example/"))
        assertTrue(e.blocks("https://cdn.tracker.example/ad.js", pageUrl = "https://www.tracker.example/"))
    }

    @Test fun theBroadestRuleNamesTheCategory() {
        val e = FilterEngine.build(
            listOf(
                FilterSource("hosts", BlockCategory.ADS, sequenceOf("0.0.0.0 www.metrics.example", "0.0.0.0 ads.example")),
                FilterSource("rules", BlockCategory.TRACKERS, sequenceOf("||metrics.example^\$third-party")),
            ),
        )
        fun category(url: String) = e.match(url, page, ResourceTypes.SCRIPT)?.category
        assertEquals(BlockCategory.TRACKERS, category("https://www.metrics.example/a.js"))
        assertEquals(BlockCategory.ADS, category("https://ads.example/a.js"))
        assertNull(category("https://example/a.js"))
    }

    @Test fun hostTablesHoldWhatWasPutInThem() {
        val table = HostTable()
        val hosts = (0 until 150_000).map { "host-$it.example${it % 97}.com" }
        hosts.forEachIndexed { i, host -> assertTrue(table.add(host, BlockCategory.entries[i % BlockCategory.entries.size])) }
        assertFalse(table.add(hosts[5], BlockCategory.CUSTOM))
        assertEquals(hosts.size, table.size)
        hosts.forEachIndexed { i, host -> assertEquals(BlockCategory.entries[i % BlockCategory.entries.size], table[host]) }
        assertNull(table["host-150000.example0.com"])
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
    @Test fun baselineBlocksKnownAdsAndTrackers() {
        val engine = FilterEngine.build(FilterListCatalog.bundledSources())
        assertEquals(0, engine.statsBySource.values.sumOf { it.unsupported })
        val page = "https://news.example.com/"
        assertEquals(BlockCategory.ADS, engine.match("https://securepubads.g.doubleclick.net/tag/js/gpt.js", page, ResourceTypes.SCRIPT)?.category)
        assertEquals(BlockCategory.TRACKERS, engine.match("https://www.google-analytics.com/g/collect?v=2", page, ResourceTypes.XHR)?.category)
        assertNull(engine.match("https://www.example.com/app.js", page, ResourceTypes.SCRIPT))
        assertNull(engine.match("https://en.wikipedia.org/wiki/Advertising", page, ResourceTypes.DOCUMENT))
    }

    /** The hosts, scripts and elements that ad-block checks look for, with nothing downloaded yet. */
    @Test fun baselineCoversWhatAdBlockTestsLookFor() {
        val e = FilterEngine.build(FilterListCatalog.bundledSources())
        val test = "https://adblock.example.org/"
        fun blocked(url: String) = e.match(url, test, RequestTypes.infer(url, mapOf("Accept" to "*/*", "Referer" to test), false)) != null
        assertEquals(emptyList<String>(), testHosts.filterNot { blocked("https://$it/fakepage.html") })
        assertTrue(blocked("${test}js/pagead.js"))
        assertTrue(blocked("${test}js/widget/ads.js?v=2"))
        assertFalse(blocked("${test}js/index.js"))
        for (selector in listOf(".textads", ".adsbox")) assertTrue(selector, selector in e.cosmetics.genericStylesheet)
    }

    /** The hosts added on 2026-12-24 at the owner's request. */
    @Test fun baselineCoversRequestedHosts() {
        val e = FilterEngine.build(FilterListCatalog.bundledSources())
        val test = "https://news.example.org/"
        fun blocked(url: String) = e.match(url, test, RequestTypes.infer(url, mapOf("Accept" to "*/*", "Referer" to test), false)) != null
        val requested = """
            udc.yahoo.com ironsource.mobi s.youtube.com redirector.googlevideo.com tagmanager.google.com
            quantcast.com eu.posthog.com us.i.posthog.com rudderstack.com bnc.lt connect.facebook.net
            graph.facebook.com graph.instagram.com i.instagram.com widgets.pinterest.com xp.apple.com
            ngfts.lge.com cdn.cookielaw.org privacyportal.onetrust.com consent.cookiebot.com
            consentcdn.cookiebot.com cookiebot.com consent.trustarc.com sdk.privacy-center.org
            cdn.privacy-mgmt.com app.usercentrics.eu cmp.osano.com fundingchoicesmessages.google.com
            redirector.skimresources.com redirect.viglink.com clientstream.launchdarkly.com
            click.mailchimp.com widget.intercom.io cdn.onesignal.com api.onesignal.com dai.google.com
            ssl.p.jwpcdn.com bea4.v.fwmrm.net 2975c.v.fwmrm.net
        """.trim().split(Regex("\\s+"))
        assertEquals(emptyList<String>(), requested.filterNot { blocked("https://$it/pixel.gif") })
    }

    private val testHosts = """
        adtago.s3.amazonaws.com analyticsengine.s3.amazonaws.com analytics.s3.amazonaws.com advice-ads.s3.amazonaws.com
        pagead2.googlesyndication.com adservice.google.com pagead2.googleadservices.com afs.googlesyndication.com
        stats.g.doubleclick.net ad.doubleclick.net static.doubleclick.net m.doubleclick.net mediavisor.doubleclick.net
        ads30.adcolony.com adc3-launch.adcolony.com events3alt.adcolony.com wd.adcolony.com static.media.net media.net
        analytics.google.com click.googleanalytics.com google-analytics.com ssl.google-analytics.com adm.hotjar.com
        identify.hotjar.com insights.hotjar.com script.hotjar.com surveys.hotjar.com careers.hotjar.com mouseflow.com
        cdn.mouseflow.com o2.mouseflow.com gtm.mouseflow.com api.mouseflow.com tools.mouseflow.com cdn-test.mouseflow.com
        freshmarketer.com claritybt.freshmarketer.com fwtracks.freshmarketer.com luckyorange.com api.luckyorange.com
        realtime.luckyorange.com cdn.luckyorange.com w1.luckyorange.com upload.luckyorange.net cs.luckyorange.net
        settings.luckyorange.net stats.wp.com notify.bugsnag.com sessions.bugsnag.com api.bugsnag.com app.bugsnag.com
        browser.sentry-cdn.com app.getsentry.com pixel.facebook.com an.facebook.com static.ads-twitter.com ads-api.twitter.com
        ads.linkedin.com analytics.pointdrive.linkedin.com ads.pinterest.com log.pinterest.com trk.pinterest.com
        events.reddit.com events.redditmedia.com ads.youtube.com ads-api.tiktok.com analytics.tiktok.com ads-sg.tiktok.com
        analytics-sg.tiktok.com business-api.tiktok.com ads.tiktok.com log.byteoversea.com ads.yahoo.com analytics.yahoo.com
        geo.yahoo.com udcm.yahoo.com analytics.query.yahoo.com partnerads.ysm.yahoo.com log.fc.yahoo.com gemini.yahoo.com
        adtech.yahooinc.com extmaps-api.yandex.net appmetrica.yandex.ru adfstat.yandex.ru metrika.yandex.ru
        offerwall.yandex.net adfox.yandex.ru auction.unityads.unity3d.com webview.unityads.unity3d.com
        config.unityads.unity3d.com adserver.unityads.unity3d.com iot-eu-logser.realme.com iot-logser.realme.com
        bdapi-ads.realmemobile.com bdapi-in-ads.realmemobile.com api.ad.xiaomi.com data.mistat.xiaomi.com
        data.mistat.india.xiaomi.com data.mistat.rus.xiaomi.com sdkconfig.ad.xiaomi.com sdkconfig.ad.intl.xiaomi.com
        tracking.rus.miui.com adsfs.oppomobile.com adx.ads.oppomobile.com ck.ads.oppomobile.com data.ads.oppomobile.com
        metrics.data.hicloud.com metrics2.data.hicloud.com grs.hicloud.com logservice.hicloud.com logservice1.hicloud.com
        logbak.hicloud.com click.oneplus.cn samsungads.com smetrics.samsung.com nmetrics.samsung.com samsung-com.112.2o7.net
        analytics-api.samsunghealthcn.com iadsdk.apple.com metrics.icloud.com metrics.mzstatic.com api-adservices.apple.com
        books-analytics-events.apple.com weather-analytics-events.apple.com notes-analytics-events.apple.com
    """.trim().split(Regex("\\s+"))
}
