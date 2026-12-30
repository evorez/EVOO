package `in`.evorez.browser.ui

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.DisplayMode
import `in`.evorez.browser.model.DisplayModes
import `in`.evorez.browser.model.PerformancePreset
import `in`.evorez.browser.model.RefreshRate

/**
 * Asks the display for the refresh rate chosen in Settings, and pages to draw at it.
 *
 * The window belongs to the view system, which owns its surface, so the request is made
 * through the window's display mode instead of Surface.setFrameRate. Android 15 and later
 * can also vary the rate per view; the page is told there through the engine.
 */
@Composable
internal fun RefreshRatePolicy(settings: BrowserSettings) {
    val view = LocalView.current
    val activity = app.activity
    val vm = app.vm
    val saver = settings.performance == PerformancePreset.BATTERY_SAVER
    val wanted = if (saver && settings.refreshRate == RefreshRate.HIGHEST) RefreshRate.SYSTEM else settings.refreshRate
    // Folding, rotating or moving to another display can change what is on offer.
    DisposableEffect(wanted, LocalConfiguration.current) {
        val display = view.display
        val mode = display?.let {
            DisplayModes.pick(it.supportedModes.map(::describeMode), describeMode(it.mode), wanted)
        }
        val window = activity.window
        val id = mode?.id ?: 0
        if (window.attributes.preferredDisplayModeId != id) {
            window.attributes = window.attributes.apply { preferredDisplayModeId = id }
        }
        if (Build.VERSION.SDK_INT >= 35) window.isFrameRatePowerSavingsBalanced = wanted != RefreshRate.HIGHEST
        vm.frameRate = mode?.hertz
        onDispose {}
    }
}

/** Describes a platform display mode for picking (shared with the settings UI). */
internal fun describeMode(mode: android.view.Display.Mode) =
    DisplayMode(mode.modeId, mode.physicalWidth, mode.physicalHeight, mode.refreshRate)
