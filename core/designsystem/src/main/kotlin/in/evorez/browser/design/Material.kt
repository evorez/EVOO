package `in`.evorez.browser.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import `in`.evorez.browser.model.GlassSettings

/** The material of floating surfaces, resolved for the device from the user's settings. */
@Immutable
data class GlassStyle(
    /** Alpha of the body over what is behind it. */
    val fill: Float,
    val blur: Dp,
    /** Colour intensity of what shows through; 1 leaves it as it is. */
    val saturation: Float,
    /**
     * How strongly the page behind is evened out (the [GlassTone] gain/lift), 0 to 1.
     * Fades to 0 at full transparency so the slider's end really is clear glass
     * behind it, with only the rim to define the pane.
     */
    val tone: Float = 1f,
    /** Bending of the page around the rim, from 0 to 1. */
    val refraction: Float,
    /** Brightness of the light caught by the rim, from 0 to 1. */
    val rim: Float,
    val borderAlpha: Float,
    val shadowAlpha: Float,
    val shadowRadius: Dp,
    val shadowOffset: Dp,
) {
    /** Whether the glass needs a copy of what is behind it at all. */
    val samplesBackdrop: Boolean get() = blur > 0.dp

    /**
     * Sheets hold long lists of text. Some phones report that they blur what is behind a window
     * and don't, so what shows through has to stay faint enough to read over without any blur.
     */
    val sheetFill: Float get() = 1f - (1f - fill) * 0.06f
}

/**
 * Resolves the settings for this device. [canBlur] is false before Android 12, where nothing
 * behind the glass can be processed; battery saver turns processing off too, and high contrast
 * makes every surface solid.
 */
fun glassStyle(glass: GlassSettings, canBlur: Boolean, highContrast: Boolean = false, batterySaver: Boolean = false): GlassStyle {
    val solid = glass.solid || highContrast
    val blurs = canBlur && !solid && !batterySaver
    val transparency = glass.transparency / 100f
    // The top of the slider is genuinely clear: the body reaches 0 alpha at 100%
    // (no leftover white/grey patch), and the page behind stops being evened out,
    // so only the blurred page, the specular rim and the hairline remain.
    val clearOut = smoothstep(0.85f, 1f, transparency)
    return GlassStyle(
        fill = when {
            solid -> 1f
            blurs -> (1f - transparency * 0.92f) * (1f - clearOut)
            // Without blur, sharp text behind would compete with the labels.
            else -> 1f - transparency * 0.06f
        },
        blur = if (blurs) lerp(30.dp, 12.dp, transparency) else 0.dp,
        saturation = if (blurs) 1.8f + (1.2f - 1.8f) * transparency else 1f,
        tone = if (blurs) 1f - smoothstep(0.6f, 1f, transparency) else 0f,
        refraction = if (blurs) 1f else 0f,
        rim = if (solid) 0f else if (batterySaver) 0.4f else 1f,
        borderAlpha = when {
            highContrast -> 0.5f
            // As the body clears, the outline has to carry the pane's definition.
            blurs -> 0.12f + (0.3f - 0.12f) * smoothstep(0.6f, 1f, transparency)
            else -> 0.12f
        },
        shadowAlpha = if (glass.shadow) 0.22f else 0f,
        shadowRadius = 24.dp,
        shadowOffset = 6.dp,
    )
}

/** 0 at [edge0], 1 at [edge1], easing between; 0 outside and 1 inside the range. */
internal fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
