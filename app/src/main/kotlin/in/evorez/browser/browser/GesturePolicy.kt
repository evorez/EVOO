package `in`.evorez.browser.browser

/**
 * The scroll/pull gesture mathematics of the address bar, pure so the thresholds
 * can be unit-tested. Distances scale with display density and inversely with the
 * user's gesture sensitivity (50..200; higher means less travel needed).
 */
internal object GesturePolicy {

    const val COLLAPSE_DISTANCE_DP = 96
    const val PULL_THRESHOLD_DP = 110
    const val SETTLE_COLLAPSED_AT = 0.5f
    private const val TOP_MARGIN_DP = 40

    /** Pixels of scroll that tuck the address bar fully away. */
    fun collapseDistancePx(density: Float, sensitivity: Int): Float =
        COLLAPSE_DISTANCE_DP * density * 100f / sensitivity

    /** Near the top of the page the address bar is always in its reading state. */
    fun isAtTop(scrollY: Int, density: Float): Boolean = scrollY <= TOP_MARGIN_DP * density

    /** Once released, the bar settles tucked past the halfway point, open before it. */
    fun settlesCollapsed(collapse: Float): Boolean = collapse >= SETTLE_COLLAPSED_AT

    /** How far a page is pulled, in pixels, before letting go reloads it. */
    fun pullThresholdPx(density: Float, sensitivity: Int): Float =
        PULL_THRESHOLD_DP * density * 100f / sensitivity
}
