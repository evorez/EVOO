package `in`.evorez.browser.ui

import android.graphics.Color
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge

/**
 * Edge-to-edge system bars whose icons stand out from what is behind them, dark or not at the
 * top and at the [bottom]. Nothing is drawn behind them, not even behind navigation buttons.
 */
fun ComponentActivity.applySystemBars(dark: Boolean, bottom: Boolean = dark) {
    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
        navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { bottom },
    )
    if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
}
