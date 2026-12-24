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
    return GlassStyle(
        fill = when {
            solid -> 1f
            blurs -> 1f - transparency * 0.92f
            // Without blur, sharp text behind would compete with the labels.
            else -> 1f - transparency * 0.06f
        },
        blur = if (blurs) lerp(30.dp, 12.dp, transparency) else 0.dp,
        saturation = if (blurs) 1.8f else 1f,
        refraction = if (blurs) 1f else 0f,
        rim = if (solid) 0f else if (batterySaver) 0.4f else 1f,
        borderAlpha = if (highContrast) 0.5f else 0.12f,
        shadowAlpha = if (glass.shadow) 0.22f else 0f,
        shadowRadius = 24.dp,
        shadowOffset = 6.dp,
    )
}
