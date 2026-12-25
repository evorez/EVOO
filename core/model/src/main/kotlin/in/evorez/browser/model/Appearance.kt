package `in`.evorez.browser.model

import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

@Serializable enum class GlassTint { ACCENT, SKY, VIOLET, ROSE, MINT, AMBER, GRAPHITE, WHITE }

/**
 * The shape of the toolbar: separate pieces of glass around the address, one floating pill, a
 * pill with two rows, a bar on the screen edge, split between top and bottom, or a tab bar
 * holding the open tabs instead of an address.
 */
@Serializable enum class ToolbarStyle { ISLANDS, FLOATING, EXPANDED, BAR, SPLIT, TAB_BAR }

/** What the start page is painted with when there is no wallpaper. */
@Serializable enum class HomeBackdrop { AURORA, DAWN, LAGOON, MEADOW, DUSK, PLAIN }

/**
 * Which edge the toolbar sits on; a split toolbar uses both. [FREE] rests wherever it was
 * dropped, which only the pill styles can. [LEFT] and [RIGHT] are the side edges, which
 * only the tab bar uses: there it stands upright instead of lying along the top or bottom.
 */
@Serializable enum class PillPosition { BOTTOM, TOP, FREE, LEFT, RIGHT }

@Serializable enum class PillAlignment { LEFT, CENTER, RIGHT }

/** Which buttons the pill carries besides the address. */
@Serializable enum class PillContent { FULL, COMPACT, MINIMAL }

/** The glass material of the toolbar, its panel, sheets and messages. */
@Serializable
data class GlassSettings(
    /** 0 is opaque; 100 leaves only blur, tint, light and edges. */
    val transparency: Int = 40,
    val blur: Boolean = true,
    /** Blur radius in dp. */
    val blurRadius: Int = 28,
    val tint: GlassTint = GlassTint.ACCENT,
    val tintStrength: Int = 0,
    /** Lightens (positive) or darkens what shows through. */
    val brightness: Int = 0,
    /** Colour intensity of what shows through; 100 is unchanged. */
    val saturation: Int = 160,
    /** Bending of the page around the rim. */
    val refraction: Int = 50,
    val edgeHighlight: Int = 75,
    /** In tenths of a dp, so the stored value stays exact. */
    val borderWidth: Int = 7,
    val borderOpacity: Int = 14,
    val specular: Int = 25,
    val shadowStrength: Int = 18,
    /** Blur radius of the shadow, in dp. */
    val shadowSize: Int = 20,
    /** How far the shadow falls below the glass, in dp. */
    val shadowOffset: Int = 4,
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
data class ToolbarSettings(
    val style: ToolbarStyle = ToolbarStyle.ISLANDS,
    val position: PillPosition = PillPosition.BOTTOM,
    val alignment: PillAlignment = PillAlignment.CENTER,
    /** In dp. */
    val height: Int = 50,
    /** Of the screen width left between the side margins. */
    val widthPercent: Int = 100,
    val sideMargin: Int = 16,
    /** Space between the pill and the screen edge (or navigation bar). */
    val edgeGap: Int = 8,
    val iconSize: Int = 21,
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
    val dragToExpand: Boolean = true,
    /** How long the page took to load, under its address. */
    val showLoadTime: Boolean = true,
    /** The bookmark star beside the address; Reload then stays in the menu when space is short. */
    val showBookmarkStar: Boolean = true,
    /** Centre of a [PillPosition.FREE] pill, in thousandths of the screen it can move over. */
    val freeX: Int = 500,
    val freeY: Int = 820,
    /** Centre of the dot the toolbar shrinks to; X is null until it is first moved. */
    val dotX: Int? = null,
    val dotY: Int = 900,
) {
    /** Whether the pill rests away from the edges. The bar and split styles always dock. */
    val isFree: Boolean get() = position == PillPosition.FREE && isMovable

    /** The tab bar standing along the left or right edge instead of the top or bottom. */
    val isSideBar: Boolean
        get() = style == ToolbarStyle.TAB_BAR && (position == PillPosition.LEFT || position == PillPosition.RIGHT)

    val isMovable: Boolean get() = style != ToolbarStyle.BAR && style != ToolbarStyle.SPLIT

    fun sanitized(): ToolbarSettings {
        // Only the tab bar sticks to a side edge, and it never floats free: dropped
        // anywhere, it docks to the nearest edge instead.
        val placed = when {
            style == ToolbarStyle.TAB_BAR && position == PillPosition.FREE ->
                copy(position = PillPosition.BOTTOM)
            style != ToolbarStyle.TAB_BAR && (position == PillPosition.LEFT || position == PillPosition.RIGHT) ->
                copy(position = PillPosition.BOTTOM)
            else -> this
        }
        return placed.copy(
            freeX = freeX.coerceIn(ToolbarRanges.place),
            freeY = freeY.coerceIn(ToolbarRanges.place),
            dotX = dotX?.coerceIn(ToolbarRanges.place),
            dotY = dotY.coerceIn(ToolbarRanges.place),
            height = height.coerceIn(ToolbarRanges.height),
            widthPercent = widthPercent.coerceIn(ToolbarRanges.widthPercent),
            sideMargin = sideMargin.coerceIn(ToolbarRanges.sideMargin),
            edgeGap = edgeGap.coerceIn(ToolbarRanges.edgeGap),
            iconSize = iconSize.coerceIn(ToolbarRanges.iconSize),
            spacing = spacing.coerceIn(ToolbarRanges.spacing),
        )
    }
}

object ToolbarRanges {
    val height = 46..72
    val widthPercent = 60..100
    val sideMargin = 4..36
    val edgeGap = 0..40
    val iconSize = 18..28
    val spacing = 0..12
    val place = 0..1000
}

/** Where a toolbar that is dragged across the screen comes to rest. */
object ToolbarPlacement {
    /**
     * [toolbar] after its pill was dropped with its centre at ([x], [y]) in an area of [width]
     * by [height]. Within [snap] of the top or bottom it docks there, as if it had never left.
     */
    fun drop(toolbar: ToolbarSettings, x: Float, y: Float, width: Float, height: Float, snap: Float): ToolbarSettings {
        if (width <= 0f || height <= 0f) return toolbar
        return when {
            y <= snap -> toolbar.copy(position = PillPosition.TOP)
            y >= height - snap -> toolbar.copy(position = PillPosition.BOTTOM)
            else -> toolbar.copy(position = PillPosition.FREE, freeX = permille(x, width), freeY = permille(y, height))
        }
    }

    /**
     * [toolbar] after its tab bar was dropped occupying ([left], [top]) to ([right], [bottom])
     * of an area of [width] by [height]: the bar docks to the edge it landed nearest. The
     * measure is the gap to each edge, not the centre, so a wide bar pulled sideways still
     * counts as reaching the side; the centre distance settles near-ties, as in a corner.
     * The bar never floats free — there is always an edge for it to stick to.
     */
    fun dropTabBar(
        toolbar: ToolbarSettings,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        width: Float,
        height: Float,
    ): ToolbarSettings {
        if (width <= 0f || height <= 0f) return toolbar
        val cx = (left + right) / 2
        val cy = (top + bottom) / 2
        fun score(gap: Float, centre: Float) = gap.coerceAtLeast(0f) * 50f + centre
        val position = listOf(
            PillPosition.TOP to score(top, cy),
            PillPosition.BOTTOM to score(height - bottom, height - cy),
            PillPosition.LEFT to score(left, cx),
            PillPosition.RIGHT to score(width - right, width - cx),
        ).minBy { it.second }.first
        return toolbar.copy(position = position)
    }

    /** [toolbar] after its dot was dropped with its centre at ([x], [y]). */
    fun dropDot(toolbar: ToolbarSettings, x: Float, y: Float, width: Float, height: Float): ToolbarSettings =
        if (width <= 0f || height <= 0f) toolbar else toolbar.copy(dotX = permille(x, width), dotY = permille(y, height))

    /** The left or top edge of something [size] long centred at [place], kept inside [available]. */
    fun edge(place: Int, size: Int, available: Int): Int =
        (place * available / 1000 - size / 2).coerceIn(0, (available - size).coerceAtLeast(0))

    private fun permille(value: Float, total: Float) = (value / total * 1000).roundToInt().coerceIn(ToolbarRanges.place)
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

/** A look the user saved: glass, pill and motion together. */
@Serializable
data class LookPreset(
    val id: String,
    val name: String,
    val glass: GlassSettings,
    val toolbar: ToolbarSettings,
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
