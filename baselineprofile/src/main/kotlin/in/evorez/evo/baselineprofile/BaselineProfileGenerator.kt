package `in`.evorez.evo.baselineprofile

import androidx.benchmark.macro.ExperimentalBaselineProfilesApi
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates `baseline-prof.txt` for the app module: cold start plus a first-scroll
 * journey, so the first launch and first scroll are AOT-compiled on install.
 *
 * Run on a device or emulator with `./gradlew :app:generateBaselineProfile`, then
 * commit the generated `app/src/main/baseline-prof.txt`.
 */
@OptIn(ExperimentalBaselineProfilesApi::class)
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun startup() = baselineProfileRule.collectBaselineProfile(
        packageName = "in.evorez.evo",
    ) {
        pressHome()
        startActivityAndWait()
        // First-scroll journey through the new-tab page content.
        device.swipe(
            device.displayWidth / 2,
            device.displayHeight / 3,
            device.displayWidth / 2,
            device.displayHeight * 2 / 3,
            10,
        )
        device.waitForIdle()
    }
}
