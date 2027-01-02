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

    /**
     * Shield 2.0 Phase 7 gate: every interception path (classic script,
     * fetch, XHR, sendBeacon, dynamically inserted script, img, iframe)
     * must fail JS-visibly AND never reach the destination server — the
     * exact property the old HTTP 200 empty responses violated (fetch
     * resolved, onload fired: benchmarks counted ads "reachable").
     * Shield OFF control proves the fixture itself is fetchable.
     */
    @Test
    fun shieldRejectsEveryPathWithoutReachingNetwork() {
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
        fun flag(name: String) = evaluate("window.__shield && window.__shield.$name")

        server.requests.clear()
        load("/shieldcheck", "Shield check")
        poll("script error event") { flag("scriptError").contains("true") }
        // Modern WebViews reject the guarded/errored fetch; older ones
        // resolve it with the 403 status. Either is a JS-visible failure —
        // the server-hit assertions below are the hard gate.
        poll("fetch rejected or error status") {
            val f = flag("fetch")
            f.contains("rejected") || f.contains("resolved:4") || f.contains("resolved:5")
        }
        poll("xhr error event or error status") {
            val x = flag("xhr")
            x.contains("error") || x.contains("load:4") || x.contains("load:5")
        }
        poll("img error event") { flag("imgError").contains("true") }
        poll("dynamic script error") { flag("dynError").contains("true") }
        poll("beacon attempted") { !flag("beacon").contains("null") && flag("beacon").isNotBlank() }
        poll("control script loaded") { flag("keepLoaded").contains("true") }
        poll("control fetch resolved") { flag("keepFetch").contains("resolved") }
        poll("control xhr loaded") { flag("keepXhr").contains("load") }
        poll("control img loaded") { flag("keepImg").contains("true") }
        Thread.sleep(1_500)
        assertTrue("ad script executed with shield ON", !evaluate("window.adScript").contains("true"))
        for (path in listOf("/ads/cbr.js", "/ads/spacer.gif", "/ads/rectangle_", "/ads/fetchprobe", "/ads/xhrprobe", "/ads/beaconprobe")) {
            assertTrue("$path reached the network with shield ON: ${server.requests}", !fetched(path))
        }
        assertTrue("control script not fetched: ${server.requests}", fetched("/keep.js"))
        assertTrue("control fetch not fetched: ${server.requests}", fetched("/keep-fetch"))

        // Shield OFF: the same probes must succeed end to end.
        ui { container.updateSettings { it.copy(shieldEnabled = false) } }
        server.requests.clear()
        load("/shieldcheck", "Shield check")
        poll("ad script executed with shield OFF") { evaluate("window.adScript").contains("true") }
        poll("ad fetch resolved with shield OFF") { flag("fetch").contains("resolved") }
        poll("ad xhr loaded with shield OFF") { flag("xhr").contains("load") }
        poll("beacon reached server with shield OFF") { fetched("/ads/beaconprobe") }
        ui { container.updateSettings { it.copy(shieldEnabled = true) } }
    }

    /**
     * Shield 2.0 network-layer semantics: a fetch to a host blocked only
     * by a DOWNLOADED list (adsrvr.org is in EasyList, in no bundled
     * asset, so the document-start JS guard cannot reject it) must fail
     * visibly at the network layer. If the 403 error-stream response
     * resolves fetch instead of rejecting it, reachability probes count
     * the ad as loaded (Super AdBlock Test measured 117/482 while
     * TurtleCute's img/script probes scored 90%+).
     */
    @Test
    fun fetchToDownloadedListHostFailsVisibly() {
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
        val engine = container.blocker.engine.value
        assertTrue(
            "adsrvr.org not blocked by compiled lists (EasyList dropped it?)",
            engine.match("https://adsrvr.org/evo-diag-probe", "http://127.0.0.1/", ResourceTypes.XHR) != null,
        )
        load("/fetchdiag", "Fetch diag")
        poll("fetch outcome recorded") { evaluate("window.__diag && window.__diag.fetch").isNotBlank() }
        val fetch = evaluate("window.__diag.fetch")
        val xhr = evaluate("window.__diag.xhr")
        assertTrue(
            "network-layer fetch must reject (fetch=$fetch xhr=$xhr)",
            fetch.contains("rejected"),
        )
        ui { container.updateSettings { it.copy(shieldEnabled = true) } }
    }

    /**
     * Worker channel: dedicated workers get no document-start script,
     * so the JS guard/bridge cannot reject their fetches (measured:
     * worker fetch resolves opaque — a WebViewClient platform limit,
     * shared by every WebView browser). The gated privacy property
     * still holds: the blocked worker probe never reaches the server,
     * while the control probe does.
     */
    @Test
    fun workerFetchBlockedAtNetworkLayer() {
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
        load("/workerdiag", "Worker diag")
        poll("worker outcome recorded", 30_000) { evaluate("window.__workerDiag").trim('"').isNotBlank() }
        val outcome = evaluate("window.__workerDiag")
        poll("control worker probe reached server", 15_000) { fetched("/keep-workerprobe") }
        Thread.sleep(1_000)
        assertTrue(
            "blocked worker probe reached the network (outcome=$outcome): ${server.requests}",
            !fetched("/ads/workerprobe"),
        )
    }

    /**
     * CSP: a strict Content-Security-Policy blocks the guard's
     * DOM-injected page-world copy (script-src), leaving page fetch
     * unwrapped; the network 403 then resolves fetch instead of
     * rejecting (device-measured with fetch-probe benchmarks, which
     * scored ~4% while img/script probes blocked). The onPageStarted
     * evaluateJavascript reinstall must restore JS-visible rejection
     * without the probe reaching the server.
     */
    @Test
    fun guardSurvivesContentSecurityPolicy() {
        ui { container.updateSettings { it.copy(shieldEnabled = true) } }
        server.requests.clear()
        load("/cspcheck", "CSP check")
        poll("fetch rejected under CSP") { evaluate("window.__csp && window.__csp.fetch").contains("rejected") }
        poll("xhr error under CSP") { evaluate("window.__csp && window.__csp.xhr").contains("error") }
        Thread.sleep(500)
        assertTrue("ad fetch reached server under CSP: ${server.requests}", !fetched("/ads/fetchprobe"))
        assertTrue("ad xhr reached server under CSP: ${server.requests}", !fetched("/ads/xhrprobe"))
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
