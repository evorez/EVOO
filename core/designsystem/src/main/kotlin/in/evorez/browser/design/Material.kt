package `in`.evorez.browser.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.model.GlassSettings
import `in`.evorez.browser.model.GlassTint

/** The glass material, resolved for the theme and the device from the user's settings. */
@Immutable
data class GlassStyle(
    /** Alpha of the glass body over what is behind it. */
    val fill: Float,
    val blur: Dp,
    val tint: Color,
    val tintAlpha: Float,
    /** A white (positive) or black (negative) wash, -0.5 to 0.5. */
    val brightness: Float,
    val saturation: Float,
    val refraction: Float,
    val highlight: Float,
    val borderWidth: Dp,
    val borderAlpha: Float,
    val specular: Float,
    val shadowAlpha: Float,
    val shadowRadius: Dp,
    val shadowOffset: Dp,
    val rounding: Float,
    val adaptiveTint: Boolean = true,
) {
    /** A corner radius scaled by the roundness setting; [full] is the radius at 100%. */
    fun corner(full: Dp): Dp = full * rounding

    /** Whether the glass needs a copy of what is behind it at all. */
    val samplesBackdrop: Boolean get() = blur > 0.dp || saturation != 1f || refraction > 0f

    /** Sheets hold long lists of text, so they follow the transparency over a narrower range. */
    val sheetFill: Float get() = 1f - (1f - fill) * 0.45f
}

fun glassTintColor(tint: GlassTint, accent: Color, dark: Boolean): Color = when (tint) {
    GlassTint.ACCENT -> accent
    GlassTint.SKY -> Color(0xFF38A7F4)
    GlassTint.VIOLET -> Color(0xFF8B5CF6)
    GlassTint.ROSE -> Color(0xFFF2477E)
    GlassTint.MINT -> Color(0xFF16B89E)
    GlassTint.AMBER -> Color(0xFFF2A11B)
    GlassTint.GRAPHITE -> if (dark) Color.Black else Color(0xFF5B6270)
    GlassTint.WHITE -> Color.White
}

/**
 * Resolves the settings for this theme and device. [canBlur] is false before Android 12,
 * where nothing behind the glass can be processed.
 *
 * High Contrast and Lite Mode are independent (Batch 3): High Contrast is an
 * accessibility look (solid body, stronger border, contrast-boosted palette
 * handled by the caller); Lite Mode is a performance mode (no processing at
 * all — no blur, refraction, saturation, specular, highlight lighting or
 * shadows — and a fully opaque body). Either may be on without the other;
 * both together simply combine. Turning Lite Mode off recomputes from the
 * untouched saved glass settings, so customization is restored as-is.
 */
fun glassStyle(
    glass: GlassSettings,
    accent: Color,
    dark: Boolean,
    canBlur: Boolean,
    highContrast: Boolean = false,
    batterySaver: Boolean = false,
    liteMode: Boolean = false,
    adaptiveTint: Boolean = true,
): GlassStyle {
    val processes = canBlur && !highContrast && !liteMode && !batterySaver
    val blurs = glass.blur && processes
    val solid = highContrast || liteMode
    var transparency = glass.transparency / 100f
    // Blur wanted but unavailable: keep sharp content behind from competing with text,
    // while every step of the slider still shows. Solid modes skip the math entirely.
    if (!solid && glass.blur && !blurs) transparency *= 0.6f
    if (solid) transparency = 0f
    val border = if (highContrast) maxOf(glass.borderWidth, 10) else glass.borderWidth
    val shadow = glass.shadowStrength / 100f * if (dark) 1.2f else 0.45f
    return GlassStyle(
        fill = 1f - transparency,
        blur = if (blurs) glass.blurRadius.dp else 0.dp,
        tint = glassTintColor(glass.tint, accent, dark),
        tintAlpha = if (solid) 0f else glass.tintStrength / 100f * 0.55f,
        brightness = if (solid) 0f else glass.brightness / 100f,
        saturation = if (processes) glass.saturation / 100f else 1f,
        refraction = if (processes) glass.refraction / 100f else 0f,
        // Edge lighting is decorative: Lite Mode switches it off with the rest
        // of the expensive rendering; High Contrast keeps its lit edge.
        highlight = if (liteMode) 0f else glass.edgeHighlight / 100f,
        borderWidth = (border / 10f).dp,
        borderAlpha = if (highContrast) maxOf(glass.borderOpacity / 100f, 0.5f) else glass.borderOpacity / 100f,
        specular = if (solid || batterySaver) 0f else glass.specular / 100f,
        shadowAlpha = if (solid) 0f else shadow.coerceAtMost(0.95f),
        shadowRadius = glass.shadowSize.dp,
        shadowOffset = glass.shadowOffset.dp,
        rounding = glass.rounding / 100f,
        adaptiveTint = adaptiveTint,
    )
}
