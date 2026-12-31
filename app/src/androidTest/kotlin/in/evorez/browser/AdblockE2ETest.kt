package `in`.evorez.browser

import android.os.SystemClock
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
}
