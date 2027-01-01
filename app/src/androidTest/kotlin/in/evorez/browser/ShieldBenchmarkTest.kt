package `in`.evorez.browser

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Shield 2.0 Phase 8: external benchmark sites driven through the real
 * EVO WebView in the CI emulator. These are reachability measurements,
 * not scores to[\u200b] game: no benchmark host is hardcoded anywhere in the
 * engine (the one benchmark-scoped rule in the VIA source file was
 * excluded at integration). If a site is unreachable from the emulator
 * the test skips instead of failing; if it loads, at least 80% of its
 * probes must be blocked — the legacy.4 baseline was ~4-5%.
 */
class ShieldBenchmarkTest : BrowserTest() {

    private fun shieldOn() {
        ui {
            container.updateSettings {
                it.copy(
                    shieldEnabled = true,
                    enabledFilterLists = setOf("evo-baseline", "easylist", "easyprivacy"),
                )
            }
        }
        waitFor("the production engine to carry easylist", 120_000) {
            container.blocker.engine.value.statsBySource.containsKey("easylist")
        }
    }

    private fun openExternal(url: String): Boolean {
        ui { vm.load(url) }
        return try {
            waitFor("external page to load", 45_000) { pageTitle().isNotBlank() }
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun bodyText(): String = evaluate("document.body ? document.body.innerText : ''")

    @Test
    fun superAdBlockTestBlocksMostProbes() {
        shieldOn()
        assumeTrue("superadblocktest.com unreachable from this emulator", openExternal("https://superadblocktest.com/"))
        var percents: List<Int> = emptyList()
        try {
            waitFor("a protection percentage", 180_000) {
                percents = Regex("""(\d{1,3})\s*%""").findAll(bodyText()).map { it.groupValues[1].toInt() }.toList()
                percents.isNotEmpty()
            }
        } catch (e: Exception) {
            throw AssertionError("no percentage found on superadblocktest.com; body=${bodyText().take(400)}", e)
        }
        val score = percents.first()
        assertTrue(
            "Super AdBlock Test protection ${score}% (candidates=$percents) below the 80% floor",
            score >= 80,
        )
    }

    @Test
    fun turtleCuteBlocksMostProbes() {
        shieldOn()
        assumeTrue("adblock.turtlecute.org unreachable from this emulator", openExternal("https://adblock.turtlecute.org/"))
        var blocked = -1
        var total = -1
        try {
            waitFor("a blocked/total count", 180_000) {
                val match = Regex("""(\d{1,4})\s*/\s*(\d{1,4})""").find(bodyText())
                if (match != null) {
                    blocked = match.groupValues[1].toInt()
                    total = match.groupValues[2].toInt()
                }
                total >= 100
            }
        } catch (e: Exception) {
            throw AssertionError("no blocked/total count on turtlecute; body=${bodyText().take(400)}", e)
        }
        assertTrue(
            "TurtleCute blocked $blocked/$total below the 80% floor",
            blocked * 100 >= total * 80,
        )
    }
}
