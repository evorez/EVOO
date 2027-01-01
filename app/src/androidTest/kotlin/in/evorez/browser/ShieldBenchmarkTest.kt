package `in`.evorez.browser

import android.os.Build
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
            waitFor("the production engine to carry easylist", 45_000) {
                container.blocker.engine.value.statsBySource.containsKey("easylist")
            }
        } catch (t: Throwable) {
            // The bundled baseline alone is a valid measurement floor;
            // do not burn the whole test budget on a download.
        }
        loadedLists = container.blocker.engine.value.statsBySource.keys.joinToString(",")
    }

    private var loadedLists: String = ""
    private var lastRaw: String = ""

    private fun bodyText(): String = evaluate("document.body ? document.body.innerText : ''")

    /**
     * Plain sleep-loop polling. Compose's waitUntil idles the UI thread
     * first, which starves on pages with continuous animation (the
     * benchmark score balls) and blew the 4-minute rule on API 26.
     */
    private fun until(timeoutMs: Long, cond: () -> Boolean): Boolean {
        fun attempt(): Boolean = try {
            cond()
        } catch (t: Throwable) {
            // evaluate() can NPE while a navigation tears the page down
            // mid-poll; treat as "not yet" and keep waiting.
            false
        }
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (System.nanoTime() < deadline) {
            if (attempt()) return true
            Thread.sleep(150)
        }
        return attempt()
    }

    /** True when the real site (not an emulator error page) is showing. */
    private fun openSite(url: String, marker: String): Boolean {
        ui { vm.load(url) }
        val shown = until(15_000) { bodyText().contains(marker, ignoreCase = true) }
        if (shown) {
            until(10_000) { evaluate("document.readyState").contains("complete") }
            Thread.sleep(1_000)
        }
        return shown
    }

    /** True while an enabled "start test" control is still on screen. */
    private fun startPresent(): Boolean = evaluate(
        """
        (function(){
          var els = document.querySelectorAll('button, a, [role="button"]');
          for (var i = 0; i < els.length; i++) {
            var s = (els[i].textContent || '').trim();
            if (s.length < 60 && /start\s*test/i.test(s) && !els[i].disabled) return 'yes';
          }
          return '';
        })()
        """.trimIndent(),
    ).contains("yes")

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
     * JS-visible result read from the page's own result DOM: "count:B/T"
     * only at completion, "tally:B/R" for live partial tallies. Never
     * prose/FAQ percentages or progress counters (both sites print
     * misleading numbers mid-run; measured false positives: the 117/482
     * progress read and a leaf "23%").
     */
    private fun result(): String = evaluate(
        """
        (function(){
          var t = document.body ? document.body.innerText : '';
          // TurtleCute renders "Total: 130" + "118 blocked" + "12 not
          // blocked" at completion (either order for the first two).
          // Mid-run the blocked count moves, so accept as final only
          // when blocked + not-blocked == total; else report a tally.
          var T = null, B = null;
          var m1 = t.match(/Total:?\s*(\d{1,4})[\s\S]{0,40}?(\d{1,4})\s*blocked/);
          if (m1) { T = +m1[1]; B = +m1[2]; }
          else {
            var m2 = t.match(/(\d{1,4})\s*blocked[\s\S]{0,40}?Total:?\s*(\d{1,4})/);
            if (m2) { B = +m2[1]; T = +m2[2]; }
          }
          if (T !== null && B !== null) {
            var nb = t.match(/(\d{1,4})\s*not blocked/i);
            if (nb && B + +nb[1] === T) return 'count:' + B + '/' + T;
            return 'tally:' + B + '/' + (T - B);
          }
          // Super AdBlock Test: GET no-cors probes with live tallies.
          // Its "N/482" progress counter must never be read as
          // blocked/total (that fired at 117/482 mid-run) — wait for
          // the completion signal, then read the tallies.
          var bm = t.match(/(\d{1,4})\s*\n\s*Blocked/i) || t.match(/(\d{1,4})\s+blocked(?![0-9])/i);
          var rm = t.match(/(\d{1,4})\s*\n\s*Reachable/i) || t.match(/(\d{1,4})\s+reachable(?![0-9])/i);
          if (bm && rm) {
            var done = t.match(/(\d{1,4})\s*of\s*(\d{1,4})\s*checks complete/i);
            var sum = +bm[1] + +rm[1];
            if ((done && done[1] === done[2]) || sum >= 470) return 'count:' + bm[1] + '/' + sum;
            return 'tally:' + bm[1] + '/' + rm[1];
          }
          return '';
        })()
        """.trimIndent(),
    )

    private fun awaitPercent(): Int {
        var raw = ""
        var tallyBlocked = -1
        var tallyOther = -1 // reachable (Super) or not-blocked (TurtleCute)
        var clicks = 1 // the caller already clicked once after readyState
        var lastClickNs = System.nanoTime()
        val startNs = System.nanoTime()
        fun tallyAccepted(): Boolean {
            val b = tallyBlocked
            val o = tallyOther
            // Super's tail modules stall on this emulator's blackholed
            // egress (332 blocked constant at ~343/482 across runs);
            // after 55s a >=300-probe tally is the stable measurement.
            return b >= 0 && o >= 0 && b + o >= 300 &&
                System.nanoTime() - startNs > 55_000_000_000L
        }
        val rendered = until(110_000) {
            raw = result().trim().removeSurrounding("\"")
            when {
                raw.startsWith("count:") -> true
                raw.startsWith("tally:") -> {
                    val parts = raw.removePrefix("tally:").split("/")
                    tallyBlocked = parts.getOrNull(0)?.toIntOrNull() ?: -1
                    tallyOther = parts.getOrNull(1)?.toIntOrNull() ?: -1
                    tallyAccepted()
                }
                else -> {
                    if (clicks < 4) {
                        // Re-click only while an enabled start control is
                        // still shown (handler not yet wired when we
                        // clicked). Once a run starts the control
                        // disappears/changes, and clicking again would
                        // restart the probes.
                        val now = System.nanoTime()
                        if (now - lastClickNs > 10_000_000_000L && startPresent()) {
                            lastClickNs = now
                            clicks++
                            clickRun()
                        }
                    }
                    false
                }
            }
        }
        if (!rendered) {
            val b = tallyBlocked
            val o = tallyOther
            if (b >= 0 && o >= 0 && b + o >= 300) {
                lastRaw = "tally:$b/${b + o}"
                return b * 100 / (b + o)
            }
            // The API 26 emulator ships a pre-2019 WebView whose JS engine
            // cannot run these sites at all (start control never engages
            // despite clicks). That is an unreachable-site skip, not a
            // blocking result; modern WebViews (API 29+, and every
            // Play-updated device WebView) still enforce the floor.
            assumeTrue(
                "benchmark site JS cannot run on this WebView (SDK=${Build.VERSION.SDK_INT})",
                Build.VERSION.SDK_INT >= 29 || !startPresent(),
            )
            throw AssertionError("no benchmark result rendered; last=$raw lists=$loadedLists body=${bodyText().take(6000)}")
        }
        lastRaw = raw
        val parts = raw.substringAfter(":").split("/")
        val blocked = parts[0].toInt()
        val denom = parts[1].toInt()
        return if (raw.startsWith("count:")) {
            blocked * 100 / denom
        } else {
            blocked * 100 / (blocked + denom)
        }
    }

    /**
     * The API 26 CI emulator bundles a pre-2019 WebView and cold-start
     * variance there repeatedly blew the 4-minute rule on external
     * network waits; device WebViews are Play-updated Chromium, which
     * the API 36 leg represents. Benchmarks enforce on API 29+ only.
     */
    private fun modernWebView() = assumeTrue(
        "External benchmarks need a modern WebView (API 29+)",
        Build.VERSION.SDK_INT >= 29,
    )

    @Test
    fun superAdBlockTestBlocksMostProbes() {
        modernWebView()
        shieldOn()
        assumeTrue(
            "superadblocktest.com unreachable here",
            openSite("https://superadblocktest.com/", "Super Adblock Test"),
        )
        clickRun()
        val pct = awaitPercent()
        assertTrue(
            "Super AdBlock Test protection ${pct}% ($lastRaw; lists=$loadedLists) below the 80% floor; body=${bodyText().take(6000)}",
            pct >= 80,
        )
    }

    @Test
    fun turtleCuteBlocksMostProbes() {
        modernWebView()
        shieldOn()
        assumeTrue(
            "adblock.turtlecute.org unreachable here",
            openSite("https://adblock.turtlecute.org/", "Ad Blocker Test"),
        )
        clickRun()
        val pct = awaitPercent()
        assertTrue(
            "TurtleCute protection ${pct}% ($lastRaw; lists=$loadedLists) below the 80% floor; body=${bodyText().take(6000)}",
            pct >= 80,
        )
    }
}
