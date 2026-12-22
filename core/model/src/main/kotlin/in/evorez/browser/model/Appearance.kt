package `in`.evorez.browser.model

import kotlinx.serialization.Serializable

@Serializable enum class GlassTint { ACCENT, SKY, VIOLET, ROSE, MINT, AMBER, GRAPHITE, WHITE }

/** The shape of the toolbar: a floating pill, a pill with two rows, a bar on the screen edge, or split. */
@Serializable enum class ToolbarStyle { FLOATING, EXPANDED, BAR, SPLIT }

/** Which edge the toolbar sits on; a split toolbar uses both. */
@Serializable enum class PillPosition { BOTTOM, TOP }

@Serializable enum class PillAlignment { LEFT, CENTER, RIGHT }

/** Which buttons the pill carries besides the address. */
@Serializable enum class PillContent { FULL, COMPACT, MINIMAL }

/** The glass material of the toolbar, its panel, sheets and messages. */
@Serializable
data class GlassSettings(
    /** 0 is opaque; 100 leaves only blur, tint, light and edges. */
    val transparency: Int = 42,
    val blur: Boolean = true,
    /** Blur radius in dp. */
    val blurRadius: Int = 24,
    val tint: GlassTint = GlassTint.ACCENT,
    val tintStrength: Int = 6,
    /** Lightens (positive) or darkens what shows through. */
    val brightness: Int = 0,
    /** Colour intensity of what shows through; 100 is unchanged. */
    val saturation: Int = 140,
    /** Bending of the page around the rim. */
    val refraction: Int = 50,
    val edgeHighlight: Int = 55,
    /** In tenths of a dp, so the stored value stays exact. */
    val borderWidth: Int = 10,
    val borderOpacity: Int = 10,
    val specular: Int = 40,
    val shadowStrength: Int = 40,
    /** Blur radius of the shadow, in dp. */
    val shadowSize: Int = 24,
    /** How far the shadow falls below the glass, in dp. */
    val shadowOffset: Int = 8,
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
    val style: ToolbarStyle = ToolbarStyle.FLOATING,
    val position: PillPosition = PillPosition.BOTTOM,
    val alignment: PillAlignment = PillAlignment.CENTER,
    /** In dp. */
    val height: Int = 58,
    /** Of the screen width left between the side margins. */
    val widthPercent: Int = 100,
    val sideMargin: Int = 12,
    /** Space between the pill and the screen edge (or navigation bar). */
    val edgeGap: Int = 8,
    val iconSize: Int = 22,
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
) {
    fun sanitized() = copy(
        height = height.coerceIn(ToolbarRanges.height),
        widthPercent = widthPercent.coerceIn(ToolbarRanges.widthPercent),
        sideMargin = sideMargin.coerceIn(ToolbarRanges.sideMargin),
        edgeGap = edgeGap.coerceIn(ToolbarRanges.edgeGap),
        iconSize = iconSize.coerceIn(ToolbarRanges.iconSize),
        spacing = spacing.coerceIn(ToolbarRanges.spacing),
    )
}

object ToolbarRanges {
    val height = 46..72
    val widthPercent = 60..100
    val sideMargin = 4..36
    val edgeGap = 0..40
    val iconSize = 18..28
    val spacing = 0..12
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
