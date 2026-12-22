package `in`.evorez.browser.design

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.model.BlurQuality

/**
 * Content that glass surfaces may blur: EVO's own screens, or a web page whose
 * WebView draws inside the recorded layer.
 */
@Stable
class Backdrop(internal val layer: GraphicsLayer) {
    internal var origin by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { Backdrop(layer) }
}

fun Modifier.backdropSource(backdrop: Backdrop): Modifier = this
    .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
    .drawWithContent {
        backdrop.layer.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.layer)
    }

/** Whether this device and these settings let glass blur what is behind it. */
@Composable
fun glassBlurs(): Boolean = Build.VERSION.SDK_INT >= 31 && Evo.glass.blurQuality != BlurQuality.OFF

/**
 * A liquid-glass panel: optional backdrop blur (Android 12+) with edge refraction
 * (Android 13+), adaptive tint, a lit edge and a shadow that never shows through.
 *
 * The user's glass opacity replaces the alpha of [tint]. Set [minAlpha] where the
 * panel floats over content that can't be blurred and would compete with it.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = Evo.glass.cornerRadius,
    backdrop: Backdrop? = null,
    tint: Color = Evo.colors.glassTint,
    shadow: Dp = 18.dp,
    minAlpha: Float = 0f,
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = Evo.glass
    val highlight = Evo.colors.glassHighlight
    val dark = Evo.colors.isDark
    val shape = RoundedCornerShape(cornerRadius)
    val canBlur = backdrop != null && Build.VERSION.SDK_INT >= 31 && glass.blurQuality != BlurQuality.OFF
    val blurLayer = if (canBlur) rememberGraphicsLayer() else null
    var position by remember { mutableStateOf(Offset.Zero) }
    // Without a blurred backdrop the tint must be more opaque to keep text legible.
    val glassAlpha = if (canBlur) glass.opacity * 0.8f else (glass.opacity + 0.24f).coerceAtMost(0.97f)
    val alpha = glassAlpha.coerceAtLeast(minAlpha)

    Box(
        modifier
            .onGloballyPositioned { position = it.positionInRoot() }
            .drawBehind {
                val radius = cornerRadius.toPx().coerceAtMost(size.minDimension / 2)
                val outline = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius))) }
                if (shadow > 0.dp) softShadow(outline, shadow.toPx(), dark)
                if (blurLayer != null && backdrop != null && Build.VERSION.SDK_INT >= 31) {
                    drawBlurredBackdrop(blurLayer, backdrop, position, outline, radius, glass.blur.toPx(), glass.refraction, glass.blurQuality)
                }
            }
            .clip(shape)
            .drawBehind {
                drawRect(tint.copy(alpha = alpha))
                val radius = cornerRadius.toPx().coerceAtMost(size.minDimension / 2)
                val stroke = 1.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to highlight,
                        0.45f to highlight.copy(alpha = highlight.alpha * 0.12f),
                        1f to highlight.copy(alpha = highlight.alpha * 0.45f),
                    ),
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(radius),
                    style = Stroke(stroke),
                )
            },
        content = content,
    )
}

/** A drop shadow clipped to the outside of the shape, so translucent glass gets no grey slab behind it. */
private fun DrawScope.softShadow(outline: Path, radius: Float, dark: Boolean) {
    if (Build.VERSION.SDK_INT < 28) return
    clipPath(outline, clipOp = ClipOp.Difference) {
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.TRANSPARENT
            setShadowLayer(radius, 0f, radius * 0.35f, Color.Black.copy(alpha = if (dark) 0.55f else 0.16f).toArgb())
        }
        drawIntoCanvas { canvas -> canvas.nativeCanvas.drawPath(outline.asAndroidPath(), paint) }
    }
}

@RequiresApi(31)
private fun DrawScope.drawBlurredBackdrop(
    layer: GraphicsLayer,
    backdrop: Backdrop,
    position: Offset,
    outline: Path,
    cornerPx: Float,
    blurPx: Float,
    refraction: Float,
    quality: BlurQuality,
) {
    val radius = if (quality == BlurQuality.HIGH) blurPx else blurPx * 0.7f
    val size = IntSize(this.size.width.toInt().coerceAtLeast(1), this.size.height.toInt().coerceAtLeast(1))
    layer.record(size = size) {
        translate(backdrop.origin.x - position.x, backdrop.origin.y - position.y) { drawLayer(backdrop.layer) }
    }
    var effect = RenderEffect.createBlurEffect(radius.coerceAtLeast(1f), radius.coerceAtLeast(1f), Shader.TileMode.CLAMP)
    if (Build.VERSION.SDK_INT >= 33 && refraction > 0f && quality == BlurQuality.HIGH) {
        effect = RenderEffect.createChainEffect(Refraction.effect(size, cornerPx, refraction * 28f), effect)
    }
    layer.renderEffect = effect.asComposeRenderEffect()
    clipPath(outline) { drawLayer(layer) }
}

@RequiresApi(33)
private object Refraction {
    private const val SHADER = """
        uniform shader content;
        uniform float2 size;
        uniform float corner;
        uniform float strength;
        float roundRect(float2 p, float2 b, float r) {
            float2 q = abs(p) - b + r;
            return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
        }
        half4 main(float2 coord) {
            float2 halfSize = size * 0.5;
            float2 p = coord - halfSize;
            float d = roundRect(p, halfSize, corner);
            float edge = clamp(1.0 + d / max(corner, 24.0), 0.0, 1.0);
            float2 direction = normalize(p + float2(0.001, 0.001));
            return content.eval(coord - direction * edge * edge * strength);
        }
    """

    fun effect(size: IntSize, corner: Float, strength: Float): RenderEffect {
        val shader = RuntimeShader(SHADER)
        shader.setFloatUniform("size", size.width.toFloat(), size.height.toFloat())
        shader.setFloatUniform("corner", corner)
        shader.setFloatUniform("strength", strength)
        return RenderEffect.createRuntimeShaderEffect(shader, "content")
    }
}
