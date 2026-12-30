package `in`.evorez.browser.model

import kotlin.math.abs

/** One mode a display offers. */
data class DisplayMode(val id: Int, val width: Int, val height: Int, val hertz: Float)

object DisplayModes {
    /** Displays report 59.94 or 119.88 for what is sold as 60 or 120. */
    private const val TOLERANCE = 1.5f

    /**
     * The distinct refresh rates this display genuinely reports, highest first —
     * the only rates the settings UI may offer (EVO2-09): the UI must never
     * promise 90/120 Hz on hardware that lacks them.
     */
    fun supported( modes: List<DisplayMode>): List<Int> =
        modes.map { it.hertz.toInt() }.distinct().sortedDescending()

    /**
     * The mode to ask for, or null to leave the choice to the system: the fastest one at the
     * [current] resolution that is no faster than [wanted], and never slower than 60 Hz.
     */
    fun pick(modes: List<DisplayMode>, current: DisplayMode, wanted: RefreshRate): DisplayMode? {
        val limit = wanted.hertz ?: return null
        val usable = modes.filter { it.width == current.width && it.height == current.height }
        return usable.filter { it.hertz <= limit + TOLERANCE }.maxByOrNull { it.hertz }
            ?: usable.minByOrNull { abs(it.hertz - limit) }
    }
}
