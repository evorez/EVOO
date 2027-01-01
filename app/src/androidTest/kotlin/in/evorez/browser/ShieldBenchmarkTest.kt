package `in`.evorez.browser

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Shield 2.0 Phase 8: external benchmark sites driven through the real
 * EVO WebView in the CI emulator. These are reachability measurements,
 * not scores to game: no benchmark host is hardcoded anywhere in the
 * engine (the one benchmark-scoped rule in the VIA source file was
 * excluded at integration). If a site is unreachable from the emulator
 * the test skips instead of failing; if it loads and runs, at least
 * 80% of its probes must be blocked — the legacy.4 baseline was ~4-5%.
 *
 * Budgets stay inside BrowserTest's 4-minute rule: engine wait <=90s
 * (non-fatal), site load/marker <=30s, results <=100s.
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
        try {
            waitFor("the production engine to carry easylist", 90_000) {
                container.blocker.engine.value.statsBySource.containsKey("easylist")
            }
        } catch (t: Throwable) {
            // The bundled baseline alone is a valid measurement floor;
            // do not burn the whole test budget on a download.
        }
    }

    private fun bodyText(): String = evaluate("document.body ? document.body.innerText : ''")

    /** True when the real site (not an emulator error page) is showing. */
    private fun openSite(url: String, marker: String): Boolean {
        ui { vm.load(url) }
        return try {
            waitFor("site marker", 30_000) { bodyText().contains(marker, ignoreCase = true) }
            true
        } catch (t: Throwable) {
            false
        }
    }

    /** Both sites run their probes from a start button. Exact "start test" wins. */
    private fun clickRun() {
        evaluate(
            """
            (function(){
              function attempt(pred){
                var els = document.querySelectorAll('button, a, [role="button"]');
                for (var i = 0; i < els.length; i++) {
                  var s = (els[i].textContent || '').trim();
                  if (s.length < 60 && pred(s)) { els[i].click(); return s; }
                }
                return '';
              }
              return attempt(function(s){ return /start\s*test/i.test(s); })
                  || attempt(function(s){ return /test|check|run/i.test(s); });
            })()
            """.trimIndent(),
        )
    }

    /**
     * JS-visible result as "count:B/T" or "pct:P", read from the page's
     * own result DOM — a blocked/total count in the visible text, else a
     * leaf element whose whole text is a percentage (never prose/FAQ
     * percentages, which both sites print statically).
     */
    private fun result(): String = evaluate(
        """
        (function(){
          var t = document.body ? document.body.innerText : '';
          var m = t.match(/(\d{1,4})\s*\/\s*(\d{1,4})/);
          if (m && +m[2] >= 50 && +m[1] <= +m[2]) return 'count:' + m[1] + '/' + m[2];
          var els = document.querySelectorAll('*');
          for (var i = 0; i < els.length; i++) {
            var el = els[i];
            if (el.childNodes.length !== 1 || el.firstChild.nodeType !== 3) continue;
            var p = (el.textContent || '').trim().match(/^(\d{1,3})%$/);
            if (p) return 'pct:' + p[1];
          }
          return '';
        })()
        """.trimIndent(),
    )

    private fun awaitPercent(): Int {
        var raw = ""
        try {
            waitFor("benchmark results", 100_000) {
                raw = result().trim().removeSurrounding("\"")
                raw.isNotBlank()
            }
        } catch (t: Throwable) {
            throw AssertionError("no benchmark result rendered; last=$raw body=${bodyText().take(400)}", t)
        }
        return if (raw.startsWith("count:")) {
            val parts = raw.removePrefix("count:").split("/")
            parts[0].toInt() * 100 / parts[1].toInt()
        } else {
            raw.removePrefix("pct:").toInt()
        }
    }

    @Test
    fun superAdBlockTestBlocksMostProbes() {
        shieldOn()
        assumeTrue(
            "superadblocktest.com unreachable here",
            openSite("https://superadblocktest.com/", "Super Adblock Test"),
        )
        clickRun()
        val pct = awaitPercent()
        assertTrue("Super AdBlock Test protection ${pct}% below the 80% floor", pct >= 80)
    }

    @Test
    fun turtleCuteBlocksMostProbes() {
        shieldOn()
        assumeTrue(
            "adblock.turtlecute.org unreachable here",
            openSite("https://adblock.turtlecute.org/", "Ad Blocker Test"),
        )
        clickRun()
        val pct = awaitPercent()
        assertTrue("TurtleCute protection ${pct}% below the 80% floor", pct >= 80)
    }
}
