package `in`.evorez.browser.design

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.min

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
    // Kept as a texture that every pane samples. Otherwise each pane draws the page again, and
    // a WebView drawn several times a frame at different sizes can come out blank.
    return remember(layer) { Backdrop(layer.apply { compositingStrategy = CompositingStrategy.Offscreen }) }
}

/**
 * Set by the theme each frame: true only while the resolved glass actually
 * processes backdrops (blur/saturation/refraction active). Lite Mode turns
 * it false, and [backdropSource] then records nothing at all.
 */
object GlassBackdropRuntime {
    @Volatile
    var needed: Boolean = true
}

fun Modifier.backdropSource(backdrop: Backdrop): Modifier = this
    .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
    .drawWithContent {
        // Keep the normal display path for platform views such as WebView. Drawing the
        // captured layer as the page itself can flicker on hardware-composited surfaces.
        // Recording is a second full draw of the content: skipped entirely
        // when no glass surface will sample it (Lite Mode included).
        if (GlassBackdropRuntime.needed) {
            backdrop.layer.record { this@drawWithContent.drawContent() }
        }
        drawContent()
    }

/** Whether this device and these settings let glass process what is behind it. */
@Composable
fun glassSamples(): Boolean = Build.VERSION.SDK_INT >= 31 && Evo.glass.samplesBackdrop

/** Which corners are rounded: panels attached to a screen edge only round the free side. */
enum class GlassCorners { ALL, TOP, BOTTOM }

private fun GlassCorners.roundRect(bounds: Rect, radius: Float): RoundRect {
    val round = CornerRadius(radius.coerceAtLeast(0f))
    val top = if (this == GlassCorners.BOTTOM) CornerRadius.Zero else round
    val bottom = if (this == GlassCorners.TOP) CornerRadius.Zero else round
    return RoundRect(bounds, topLeft = top, topRight = top, bottomRight = bottom, bottomLeft = bottom)
}

class GlassShape(private val corners: GlassCorners, private val radius: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val pixels = min(with(density) { radius.toPx() }, size.minDimension / 2)
        return Outline.Rounded(corners.roundRect(Rect(Offset.Zero, size), pixels))
    }
}

/**
 * A liquid-glass panel: the backdrop blurred, recoloured and bent at the rim (Android 12+,
 * refraction 13+), a tinted body, a sheen, lit edges, a border and a shadow that never
 * shows through. All of it follows the user's glass settings.
 *
 * [base] is the body colour (a page's theme colour, for example). [minFill] keeps a
 * panel legible where nothing can be blurred behind it.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = Evo.glass.corner(28.dp),
    backdrop: Backdrop? = null,
    base: Color = Evo.colors.glassTint,
    shadow: Float = 1f,
    corners: GlassCorners = GlassCorners.ALL,
    minFill: Float = 0f,
    edges: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = Evo.glass
    val colors = Evo.colors
    val shape = remember(corners, cornerRadius) { GlassShape(corners, cornerRadius) }
    val samples = backdrop != null && Build.VERSION.SDK_INT >= 31 && glass.samplesBackdrop
    val layer = if (samples) rememberGraphicsLayer() else null
    val effects = remember { BackdropEffects() }
    var position by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier
            .onGloballyPositioned { position = it.positionInRoot() }
            .drawBehind {
                val radius = cornerRadius.toPx().coerceAtMost(size.minDimension / 2)
                val outline = Path().apply { addRoundRect(corners.roundRect(Rect(Offset.Zero, size), radius)) }
                if (shadow > 0f) glassShadow(outline, glass, shadow)
                if (layer != null && backdrop != null && Build.VERSION.SDK_INT >= 31) {
                    drawBackdrop(layer, effects, backdrop, position, outline, radius, glass)
                }
            }
            .clip(shape)
            .glassBody(glass, colors, base, glass.fill.coerceAtLeast(minFill), corners, cornerRadius, edges),
        content = content,
    )
}

/** The tinted body, sheen and edges of glass; a processed backdrop, if any, goes underneath. */
fun Modifier.glassBody(
    glass: GlassStyle,
    colors: EvoColors,
    base: Color,
    fill: Float,
    corners: GlassCorners,
    cornerRadius: Dp,
    edges: Boolean = true,
): Modifier = drawBehind {
    drawRect(base.copy(alpha = fill))
    if (glass.tintAlpha > 0f) drawRect(glass.tint.copy(alpha = glass.tintAlpha))
    if (glass.brightness != 0f) {
        val wash = if (glass.brightness > 0f) Color.White else Color.Black
        drawRect(wash.copy(alpha = abs(glass.brightness) * 0.7f))
    }
    if (glass.specular > 0f) drawSheen(glass.specular)
    if (edges) drawEdges(glass, colors, corners, cornerRadius.toPx())
}

/** Light catching the upper left of the pane. */
private fun DrawScope.drawSheen(strength: Float) {
    drawRect(
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.22f * strength),
            0.5f to Color.Transparent,
            start = Offset.Zero,
            end = Offset(size.width * 0.35f, size.height * 1.5f),
        ),
    )
    drawRect(
        Brush.radialGradient(
            listOf(Color.White.copy(alpha = 0.3f * strength), Color.Transparent),
            center = Offset(size.width * 0.16f, 0f),
            radius = (size.height * 1.4f).coerceAtLeast(1f),
        ),
    )
}

private fun DrawScope.drawEdges(glass: GlassStyle, colors: EvoColors, corners: GlassCorners, radiusPx: Float) {
    val radius = radiusPx.coerceAtMost(size.minDimension / 2)
    val width = glass.borderWidth.toPx()
    if (width > 0f && glass.borderAlpha > 0f) {
        val color = if (colors.isDark) Color.White.copy(alpha = glass.borderAlpha) else Color.Black.copy(alpha = glass.borderAlpha * 0.8f)
        strokeInside(corners, radius, width, SolidColor(color), inset = 0f)
    }
    val light = (glass.highlight * if (colors.isDark) 0.45f else 1.35f).coerceAtMost(1f)
    if (light > 0f) {
        strokeInside(
            corners, radius, 1.dp.toPx(),
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = light),
                0.45f to Color.White.copy(alpha = light * 0.12f),
                1f to Color.White.copy(alpha = light * 0.45f),
            ),
            inset = width,
        )
    }
}

private fun DrawScope.strokeInside(corners: GlassCorners, radius: Float, stroke: Float, brush: Brush, inset: Float) {
    val margin = inset + stroke / 2
    if (size.width <= margin * 2 || size.height <= margin * 2) return
    val bounds = Rect(margin, margin, size.width - margin, size.height - margin)
    val path = Path().apply { addRoundRect(corners.roundRect(bounds, radius - margin)) }
    drawPath(path, brush, style = Stroke(stroke))
}

/** A drop shadow clipped to the outside of the shape, so translucent glass gets no grey slab behind it. */
private fun DrawScope.glassShadow(outline: Path, glass: GlassStyle, scale: Float) {
    if (Build.VERSION.SDK_INT < 28 || glass.shadowAlpha <= 0f) return
    val blur = (glass.shadowRadius.toPx() * scale).coerceAtLeast(1f)
    val fall = glass.shadowOffset.toPx() * scale
    clipPath(outline, clipOp = ClipOp.Difference) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.TRANSPARENT
            setShadowLayer(blur, 0f, fall, Color.Black.copy(alpha = glass.shadowAlpha).toArgb())
        }
        drawIntoCanvas { canvas -> canvas.nativeCanvas.drawPath(outline.asAndroidPath(), paint) }
    }
}

@RequiresApi(31)
private fun DrawScope.drawBackdrop(
    layer: GraphicsLayer,
    effects: BackdropEffects,
    backdrop: Backdrop,
    position: Offset,
    outline: Path,
    cornerPx: Float,
    glass: GlassStyle,
) {
    val size = IntSize(this.size.width.toInt().coerceAtLeast(1), this.size.height.toInt().coerceAtLeast(1))
    layer.record(size = size) {
        translate(backdrop.origin.x - position.x, backdrop.origin.y - position.y) { drawLayer(backdrop.layer) }
    }
    layer.renderEffect = effects.get(size, cornerPx, glass.blur.toPx(), glass.saturation, glass.refraction * 24.dp.toPx())
    clipPath(outline) { drawLayer(layer) }
}

/** Builds the backdrop's effect chain once per size and setting rather than every frame. */
private class BackdropEffects {
    private var key: List<Any>? = null
    private var effect: androidx.compose.ui.graphics.RenderEffect? = null
    private var lens: Any? = null

    @RequiresApi(31)
    fun get(size: IntSize, corner: Float, blur: Float, saturation: Float, bend: Float): androidx.compose.ui.graphics.RenderEffect? {
        val wanted = listOf<Any>(size, corner, blur, saturation, bend)
        if (wanted == key) return effect
        key = wanted
        var chain: RenderEffect? = if (blur >= 0.5f) RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP) else null
        if (saturation != 1f) {
            val filter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(saturation) })
            val inner = chain
            chain = if (inner == null) RenderEffect.createColorFilterEffect(filter) else RenderEffect.createColorFilterEffect(filter, inner)
        }
        if (Build.VERSION.SDK_INT >= 33 && bend > 0f) {
            val shaderLens = lens as? Lens ?: Lens().also { lens = it }
            val refraction = shaderLens.effect(size, corner, bend)
            val inner = chain
            chain = if (inner == null) refraction else RenderEffect.createChainEffect(refraction, inner)
        }
        effect = chain?.asComposeRenderEffect()
        return effect
    }
}

/** Bends the picture near the rim, like the edge of a thick pane. */
@RequiresApi(33)
private class Lens {
    private val shader = RuntimeShader(SHADER)

    fun effect(size: IntSize, corner: Float, strength: Float): RenderEffect {
        shader.setFloatUniform("size", size.width.toFloat(), size.height.toFloat())
        shader.setFloatUniform("corner", corner)
        shader.setFloatUniform("strength", strength)
        return RenderEffect.createRuntimeShaderEffect(shader, "content")
    }

    private companion object {
        const val SHADER = """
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
    }
}
