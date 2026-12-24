package `in`.evorez.browser.model

import kotlinx.serialization.Serializable

/** What the start page is painted with when there is no wallpaper. */
@Serializable enum class HomeBackdrop { AURORA, DAWN, LAGOON, MEADOW, DUSK, PLAIN }

/** The material of the toolbar, sheets and messages: liquid glass, or a plain solid surface. */
@Serializable
data class GlassSettings(
    /** Neither blurred nor see-through; [transparency] then has no effect. */
    val solid: Boolean = false,
    /**
     * How much of the page shows through the glass, in percent. 0–100 goes from
     * solid to clear glass; past 100% is Ghost Mode, where the glass itself
     * (blur, rim, border, shadow) fades away until only the icons remain.
     */
    val transparency: Int = 60,
    val shadow: Boolean = true,
) {
    /** Ghost Mode: beyond fully transparent, the pane itself disappears. */
    val ghost: Boolean get() = transparency > 100

    fun sanitized() = copy(transparency = transparency.coerceIn(TRANSPARENCY))

    companion object {
        val TRANSPARENCY = 0..200
    }
}

/** Springs and gestures. Reduced-motion settings still take priority. */
@Serializable
data class MotionSettings(
    val stiffness: Int = 420,
    /** Damping ratio in percent: low is bouncy, 100 settles without overshoot. */
    val damping: Int = 82,
    /** Percent; higher needs shorter swipes. */
    val gestureSensitivity: Int = 100,
) {
    fun sanitized() = copy(
        stiffness = stiffness.coerceIn(MotionRanges.stiffness),
        damping = damping.coerceIn(MotionRanges.damping),
        gestureSensitivity = gestureSensitivity.coerceIn(MotionRanges.gestureSensitivity),
    )
}

object MotionRanges {
    val stiffness = 100..1500
    val damping = 40..100
    val gestureSensitivity = 50..200
}
