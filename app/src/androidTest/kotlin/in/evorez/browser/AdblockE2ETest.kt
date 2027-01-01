package `in`.evorez.browser

import android.os.SystemClock
import `in`.evorez.browser.blocker.FilterEngine
import `in`.evorez.browser.blocker.FilterListCatalog
import `in`.evorez.browser.blocker.ResourceTypes
import `in`.evorez.browser.blocking.Cosmetics
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * EVO4-10: proof through the REAL production path — real WebView,
 * shouldInterceptRequest → VM intercept → RequestFilter → compiled engine
 * → blocked response — measured at the server: a blocked URL never reaches
 * the network. Fixture rules are genuine EasyList rules that match
 * localhost paths (`/ads/cbr.js$script`, `/ads/spacer.$image`,
 * `/ads/rectangle_$subdocument`); `/keep.js` is the control.
 *
 * Rule counts and engine matches are not asserted as proof; the server
 * request log is.
 */
class AdblockE2ETest : BrowserTest() {

    private fun poll(what: String, timeoutMs: Long = 30_000, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (!condition()) {
            check(SystemClock.uptimeMillis() < deadline) { "Timed out waiting for $what; requests=${server.requests}" }
            Thread.sleep(200)
        }
    }

    private fun fetched(pathPrefix: String) = server.requests.any { it.startsWith(pathPrefix) }

    @Test
    fun shieldBlocksRealSubresourcesFromReachingNetwork() {
        ui {
            container.updateSettings {
                it.copy(
                    shieldEnabled = true,
                    enabledFilterLists = setOf("evo-baseline", "easylist", "easyprivacy"),
                )
            }
        }
        poll("the production engine to carry easylist", 120_000) {
            container.blocker.engine.value.statsBySource.containsKey("easylist")
        }

        server.requests.clear()
        load("/adtest", "Ad test")
        poll("the control script to be fetched") { fetched("/keep.js") }
        Thread.sleep(1_500)
        assertTrue("ad script reached the network with shield ON: ${server.requests}", !fetched("/ads/cbr.js"))
        assertTrue("tracking image reached the network with shield ON: ${server.requests}", !fetched("/ads/spacer.gif"))
        assertTrue("ad iframe reached the network with shield ON: ${server.requests}", !fetched("/ads/rectangle_"))

        // Same page, shield OFF: every resource must reach the network —
        // proving the fixture itself is fetchable and the ON result above
        // is the shield's doing, not a broken fixture.
        ui { container.updateSettings { it.copy(shieldEnabled = false) } }
        server.requests.clear()
        load("/adtest", "Ad test")
        poll("the ad script to be fetched with shield OFF") { fetched("/ads/cbr.js") }
        poll("the tracking image to be fetched with shield OFF") { fetched("/ads/spacer.gif") }
        poll("the ad iframe to be fetched with shield OFF") { fetched("/ads/rectangle_") }
        ui { container.updateSettings { it.copy(shieldEnabled = true) } }
    }

    @Test
    fun compactBaselineKeepsVideoAndContentRequests() {
        val engine = FilterEngine.build(FilterListCatalog.bundledSources())
        val page = "https://m.youtube.com/watch?v=demo"
        for (host in listOf("m.youtube.com", "www.youtube.com")) {
            for (path in listOf("pagead/interaction", "api/stats/ads?x=1", "get_midroll_info?x=2", "youtubei/v1/player/ad_break")) {
                assertTrue("missed $host/$path", engine.match("https://$host/$path", page, ResourceTypes.XHR) != null)
            }
            for (path in listOf("youtubei/v1/player?key=x", "youtubei/v1/next", "api/timedtext", "api/stats/adsense")) {
                assertTrue("blocked $host/$path", engine.match("https://$host/$path", page, ResourceTypes.XHR) == null)
            }
        }
        assertTrue(engine.match("https://rr1.googlevideo.com/videoplayback", page, ResourceTypes.MEDIA) == null)
    }

    @Test
    fun videoFilterRespondsOnlyToAvailableSkipControl() {
        load("/home", "EVO test home")
        val engine = FilterEngine.build(FilterListCatalog.bundledSources())
        val url = "https://m.youtube.com/watch?v=demo"
        val cosmetics = Cosmetics()
        fun script(on: Boolean) = cosmetics.pageScript(engine, url, on, false, videoAds = on)
        evaluate("""
            document.body.innerHTML = '<ytm-ad-slot-renderer>Ad</ytm-ad-slot-renderer>' +
              '<div id="movie_player"><button class="ytp-skip-ad-button" disabled>Skip</button></div>';
            window.skipCount = 0;
            document.querySelector('button').onclick = function(){ window.skipCount++; };
        """.trimIndent())
        // Runtime host guard must refuse localhost even with a stale YouTube URL.
        evaluate(script(true))
        val hidden = "getComputedStyle(document.querySelector('ytm-ad-slot-renderer')).display === 'none'"
        assertTrue(evaluate(hidden) == "false")
        // Keep all network traffic local. Simulate the verified origin only in this fixture.
        fun local(on: Boolean) = script(on).replace("location.protocol", "'https:'")
            .replace("location.hostname", "'m.youtube.com'")
        evaluate(local(true))
        assertTrue(evaluate(hidden) == "true")
        evaluate("document.getElementById('movie_player').className = 'ad-showing'")
        evaluate("requestAnimationFrame(function(){requestAnimationFrame(function(){window.checked = true})})")
        poll("disabled button check") { evaluate("window.checked") == "true" }
        assertTrue(evaluate("window.skipCount") == "0")
        evaluate("document.querySelector('button').disabled = false")
        poll("one skip") { evaluate("window.skipCount") == "1" }
        evaluate(local(false))
        assertTrue(evaluate(hidden) == "false")
        assertTrue(evaluate("window.skipCount") == "1")
    }
}
