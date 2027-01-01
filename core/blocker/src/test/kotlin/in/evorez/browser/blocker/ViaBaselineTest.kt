package `in`.evorez.browser.blocker

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Shield 2.0: the VIA-derived compact baseline is registered, loaded and
 * matching — and carries no benchmark-targeted rules (the source file's
 * single turtlecute-scoped rule was excluded at integration).
 */
class ViaBaselineTest {
    private val engine by lazy { FilterEngine.build(FilterListCatalog.bundledSources()) }

    @Test
    fun viaSourceIsRegistered() {
        assertTrue(FilterListCatalog.bundledSources().any { it.id == "evo-baseline-via" })
    }

    @Test
    fun viaOnlyHostsBlock() {
        // A host rule that exists only in the VIA-derived baseline
        // (not in the classic EVO baselines).
        assertNotNull(
            engine.match("https://sas816.ujikdd041o.cn/pixel.js", "https://example.com/", ResourceTypes.SCRIPT),
        )
    }

    @Test
    fun noRuleTargetsBenchmarkDomains() {
        assertNull(
            engine.match("https://adblock.turtlecute.org/tracker.js", "https://adblock.turtlecute.org/", ResourceTypes.SCRIPT),
        )
        assertNull(
            engine.match("https://superadblocktest.com/probe.js", "https://superadblocktest.com/", ResourceTypes.SCRIPT),
        )
    }
}
