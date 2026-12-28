package `in`.evorez.browser.model

import kotlin.math.roundToInt
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable enum class GlassTint { ACCENT, SKY, VIOLET, ROSE, MINT, AMBER, GRAPHITE, WHITE }

/**
 * The shape of the address bar: separate pieces of glass around the address, one floating pill, a
 * pill with two rows, a bar on the screen edge, or split between top and bottom. The tab bar
 * is separate from the addressBar (see [TabBarSettings]) and can accompany any of these.
 */
@Serializable enum class AddressBarStyle { ISLANDS, FLOATING, EXPANDED, BAR, SPLIT }

/** What the start page is painted with when there is no wallpaper. */
@Serializable enum class HomeBackdrop { AURORA, DAWN, LAGOON, MEADOW, DUSK, PLAIN }

/**
 * Which edge the addressBar sits on; a split addressBar uses both. [FREE] rests wherever it was
 * dropped, which only the pill styles can.
 */
@Serializable enum class PillPosition { BOTTOM, TOP, FREE }

/** Which edge the tab bar sticks to; on the sides it stands upright. */
@Serializable enum class TabBarPosition { BOTTOM, TOP, LEFT, RIGHT }

/** The tab bar: the open tabs in their own glass pill, apart from the addressBar's address pill. */
@Serializable
data class TabBarSettings(
    val enabled: Boolean = true,
    val position: TabBarPosition = TabBarPosition.RIGHT,
    /** Pill thickness in dp. */
    val height: Int = 46,
) {
    fun sanitized() = copy(height = height.coerceIn(AddressBarRanges.height))
}

@Serializable enum class PillAlignment { LEFT, CENTER, RIGHT }

/** Which buttons the pill carries besides the address. */
@Serializable enum class PillContent { FULL, COMPACT, MINIMAL }

/** The glass material of the addressBar, its panel, sheets and messages. */
@Serializable
data class GlassSettings(
    /** 0 is opaque; 100 leaves only blur, tint, light and edges. */
    val transparency: Int = 100,
    val blur: Boolean = true,
    /** Blur radius in dp. */
    val blurRadius: Int = 1,
    val tint: GlassTint = GlassTint.ACCENT,
    val tintStrength: Int = 0,
    /** Lightens (positive) or darkens what shows through. */
    val brightness: Int = -17,
    /** Colour intensity of what shows through; 100 is unchanged. */
    val saturation: Int = 126,
    /** Bending of the page around the rim. */
    val refraction: Int = 82,
    val edgeHighlight: Int = 50,
    /** In tenths of a dp, so the stored value stays exact. */
    val borderWidth: Int = 0,
    val borderOpacity: Int = 62,
    val specular: Int = 0,
    val shadowStrength: Int = 47,
    /** Blur radius of the shadow, in dp. */
    val shadowSize: Int = 9,
    /** How far the shadow falls below the glass, in dp. */
    val shadowOffset: Int = 5,
    /** 0 is square corners; 100 is a capsule. */
    val rounding: Int = 100,
) {
    fun sanitized() = copy(
        transparency = transparency.coerceIn(GlassRanges.transparency),
        blurRadius = blurRadius.coerceIn(GlassRanges.blurRadius),
        tintStrength = tintStrength.coerceIn(GlassRanges.tintStrength),
        brightness = brightness.coerceIn(GlassRanges.brightness),
        saturation = saturation.coerceIn(GlassRanges.saturation),
        refraction = refraction.coerceIn(GlassRanges.refraction),
        edgeHighlight = edgeHighlight.coerceIn(GlassRanges.edgeHighlight),
        borderWidth = borderWidth.coerceIn(GlassRanges.borderWidth),
        borderOpacity = borderOpacity.coerceIn(GlassRanges.borderOpacity),
        specular = specular.coerceIn(GlassRanges.specular),
        shadowStrength = shadowStrength.coerceIn(GlassRanges.shadowStrength),
        shadowSize = shadowSize.coerceIn(GlassRanges.shadowSize),
        shadowOffset = shadowOffset.coerceIn(GlassRanges.shadowOffset),
        rounding = rounding.coerceIn(GlassRanges.rounding),
    )
}

object GlassRanges {
    val transparency = 0..100
    val blurRadius = 0..48
    val tintStrength = 0..100
    val brightness = -50..50
    val saturation = 0..200
    val refraction = 0..100
    val edgeHighlight = 0..100
    val borderWidth = 0..30
    val borderOpacity = 0..100
    val specular = 0..100
    val shadowStrength = 0..100
    val shadowSize = 0..48
    val shadowOffset = 0..24
    val rounding = 0..100
}

/** Size, placement and behaviour of the floating pill. */
@Serializable
data class AddressBarSettings(
    val style: AddressBarStyle = AddressBarStyle.ISLANDS,
    val position: PillPosition = PillPosition.BOTTOM,
    val alignment: PillAlignment = PillAlignment.CENTER,
    /** In dp. */
    val height: Int = 53,
    /** Of the screen width left between the side margins. */
    val widthPercent: Int = 100,
    val sideMargin: Int = 16,
    /** Space between the pill and the screen edge (or navigation bar). */
    val edgeGap: Int = 7,
    val iconSize: Int = 24,
    /** Space between the pill's buttons. */
    val spacing: Int = 2,
    val content: PillContent = PillContent.FULL,
    /** Slide the pill away instead of shrinking it while reading. */
    val hideWhenScrolling: Boolean = false,
    /** Bring the pill back as soon as the page is scrolled up. */
    val expandOnScrollUp: Boolean = true,
    /** Float over pages with their own bottom bar instead of sitting below them. */
    val floatOverPageBars: Boolean = false,
    /** Dragging the pill up opens its panel. */
    val dragToExpand: Boolean = false,
    /** How long the page took to load, under its address. */
    val showLoadTime: Boolean = false,
    /** The bookmark star beside the address; Reload then stays in the menu when space is short. */
    val showBookmarkStar: Boolean = false,
    /** Centre of a [PillPosition.FREE] pill, in thousandths of the screen it can move over. */
    val freeX: Int = 500,
    val freeY: Int = 820,
    /** Centre of the dot the addressBar shrinks to; X is null until it is first moved. */
    val dotX: Int? = null,
    val dotY: Int = 900,
) {
    /**
     * Whether the pill rests away from the edges. Free positioning was
     * removed (EVO-09): the bar only ever docks to the top or the bottom, so
     * this is always false; [PillPosition.FREE] survives only so installs
     * saved with it still decode, and [sanitized] docks them at the bottom.
     */
    val isFree: Boolean get() = false
    val isMovable: Boolean get() = style != AddressBarStyle.BAR && style != AddressBarStyle.SPLIT

    fun sanitized() = copy(
            position = if (position == PillPosition.FREE) PillPosition.BOTTOM else position,
            freeX = freeX.coerceIn(AddressBarRanges.place),
            freeY = freeY.coerceIn(AddressBarRanges.place),
            dotX = dotX?.coerceIn(AddressBarRanges.place),
            dotY = dotY.coerceIn(AddressBarRanges.place),
            height = height.coerceIn(AddressBarRanges.height),
            widthPercent = widthPercent.coerceIn(AddressBarRanges.widthPercent),
            sideMargin = sideMargin.coerceIn(AddressBarRanges.sideMargin),
            edgeGap = edgeGap.coerceIn(AddressBarRanges.edgeGap),
            iconSize = iconSize.coerceIn(AddressBarRanges.iconSize),
            spacing = spacing.coerceIn(AddressBarRanges.spacing),
    )
}

object AddressBarRanges {
    val height = 46..72
    val widthPercent = 60..100
    val sideMargin = 4..36
    val edgeGap = 0..40
    val iconSize = 18..28
    val spacing = 0..12
    val place = 0..1000
}

/** Where a addressBar that is dragged across the screen comes to rest. */
object AddressBarPlacement {
    /**
     * [addressBar] after its pill was dropped with its centre at ([x], [y]) in an area of [width]
     * by [height]. Within [snap] of the top or bottom it docks there, as if it had never left.
     */
    fun drop(addressBar: AddressBarSettings, x: Float, y: Float, width: Float, height: Float, snap: Float): AddressBarSettings {
        if (width <= 0f || height <= 0f) return addressBar
        // EVO-09: the bar only docks — dropped anywhere, it settles on the
        // nearer edge instead of resting free mid-screen.
        return if (y <= height / 2f) addressBar.copy(position = PillPosition.TOP)
        else addressBar.copy(position = PillPosition.BOTTOM)
    }

    /**
     * [settings] after the tab bar was dropped occupying ([left], [top]) to ([right], [bottom])
     * of an area of [width] by [height]: the bar docks to the edge it landed nearest. The
     * measure is the gap to each edge, not the centre, so a wide bar pulled sideways still
     * counts as reaching the side; the centre distance settles near-ties, as in a corner.
     * The bar never floats free — there is always an edge for it to stick to.
     */
    fun dropTabBar(
        settings: TabBarSettings,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        width: Float,
        height: Float,
    ): TabBarSettings {
        if (width <= 0f || height <= 0f) return settings
        val cx = (left + right) / 2
        val cy = (top + bottom) / 2
        fun score(gap: Float, centre: Float) = gap.coerceAtLeast(0f) * 50f + centre
        val position = listOf(
            TabBarPosition.TOP to score(top, cy),
            TabBarPosition.BOTTOM to score(height - bottom, height - cy),
            TabBarPosition.LEFT to score(left, cx),
            TabBarPosition.RIGHT to score(width - right, width - cx),
        ).minBy { it.second }.first
        return settings.copy(position = position)
    }

    /** [addressBar] after its dot was dropped with its centre at ([x], [y]). */
    fun dropDot(addressBar: AddressBarSettings, x: Float, y: Float, width: Float, height: Float): AddressBarSettings =
        if (width <= 0f || height <= 0f) addressBar else addressBar.copy(dotX = permille(x, width), dotY = permille(y, height))

    /** The left or top edge of something [size] long centred at [place], kept inside [available]. */
    fun edge(place: Int, size: Int, available: Int): Int =
        (place * available / 1000 - size / 2).coerceIn(0, (available - size).coerceAtLeast(0))

    private fun permille(value: Float, total: Float) = (value / total * 1000).roundToInt().coerceIn(AddressBarRanges.place)
}

/** Springs and gestures. Reduced-motion settings still take priority. */
@Serializable
data class MotionSettings(
    val stiffness: Int = 1500,
    /** Damping ratio in percent: low is bouncy, 100 settles without overshoot. */
    val damping: Int = 100,
    /** Percent; higher needs shorter swipes. */
    val gestureSensitivity: Int = 200,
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

/** A look the user saved: glass, pill and motion together. */
@Serializable
data class LookPreset(
    val id: String,
    val name: String,
    val glass: GlassSettings,
    @SerialName("toolbar") val addressBar: AddressBarSettings,
    val motion: MotionSettings,
)

/** Built-in materials. They change the glass only, not sizes or behaviour. */
enum class GlassPreset(val title: String, val glass: GlassSettings) {
    FROSTED("Frosted", GlassSettings()),
    CLEAR(
        "Clear",
        GlassSettings(
            // Enough blur and body that text behind never competes with the controls.
            transparency = 72, blurRadius = 8, tintStrength = 0, saturation = 125, refraction = 80,
            edgeHighlight = 80, borderOpacity = 20, specular = 65,
        ),
    ),
    TINTED("Tinted", GlassSettings(transparency = 45, tintStrength = 36, saturation = 170, specular = 35)),
    DEEP("Deep blur", GlassSettings(transparency = 56, blurRadius = 44, saturation = 180, refraction = 30)),
    SOLID(
        "Solid",
        GlassSettings(
            transparency = 0, blur = false, tintStrength = 0, saturation = 100, refraction = 0,
            edgeHighlight = 0, borderOpacity = 14, specular = 0, shadowStrength = 24,
        ),
    ),
}
