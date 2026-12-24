package `in`.evorez.browser.design

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.min

/**
 * Content that glass surfaces may blur: EVO's own screens, or a web page whose
 * WebView draws inside the recorded layer.
 */
@Stable
class Backdrop(internal val layer: GraphicsLayer) {
    internal var origin by mutableStateOf(Offset.Zero)

    /**
     * Minimum gap between captures, in milliseconds: 0 records on every frame the
     * content draws. While a video plays the owner raises this (see BrowserScreen)
     * so the frosted page still refreshes, just at a few frames per second, instead
     * of copying a moving video surface into the layer sixty times a second.
     */
    var recordIntervalMs: Long = 0L

    /** Clock time of the last capture; plain field, only ever touched on the main thread. */
    internal var lastRecordUptime: Long = 0L
}

@Composable
fun rememberBackdrop(): Backdrop {
    val layer = rememberGraphicsLayer()
    // Kept as a texture that every pane samples. Otherwise each pane draws the page again, and
    // a WebView drawn several times a frame at different sizes can come out blank.
    return remember(layer) { Backdrop(layer.apply { compositingStrategy = CompositingStrategy.Offscreen }) }
}

fun Modifier.backdropSource(backdrop: Backdrop): Modifier = this
    .onGloballyPositioned { backdrop.origin = it.positionInRoot() }
    .drawWithContent {
        // Keep the normal display path for platform views such as WebView. Drawing the
        // captured layer as the page itself can flicker on hardware-composited surfaces.
        // Captures may be throttled (Backdrop.recordIntervalMs) while a video plays:
        // the panes keep sampling the last capture, refreshed a few times a second,
        // rather than the glass collapsing to an opaque slab for the whole video.
        val now = SystemClock.uptimeMillis()
        if (now - backdrop.lastRecordUptime >= backdrop.recordIntervalMs) {
            backdrop.lastRecordUptime = now
            backdrop.layer.record(
                IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)),
            ) { this@drawWithContent.drawContent() }
        }
        drawContent()
    }

/** Whether this device and these settings let glass process what is behind it. */
@Composable
fun glassSamples(): Boolean = Build.VERSION.SDK_INT >= 31 && Evo.glass.samplesBackdrop

/**
 * How glass evens out the brightness of what is behind it, so that a dark pane never turns
 * bright, nor a light one dark, and its labels stay readable over any page.
 */
internal object GlassTone {
    /**
     * [tone] scales the evening out (see [GlassStyle.tone]): at full transparency
     * it is 0, so the blurred page passes through untouched instead of being
     * lifted towards a white/grey wash behind the glass.
     */
    fun gain(dark: Boolean, tone: Float = 1f): Float {
        val base = if (dark) 0.62f else 0.6f
        return 1f + (base - 1f) * tone.coerceIn(0f, 1f)
    }

    fun lift(dark: Boolean, tone: Float = 1f): Float = (if (dark) 0.05f else 0.4f) * tone.coerceIn(0f, 1f)
}

/**
 * A pane of liquid glass: what is behind it blurred, made more vivid and evened out
 * (Android 12+), seen through a tinted body, with the page bent and lit along the rim
 * (Android 13+) and a shadow that never shows through. Solid when the user prefers that.
 *
 * [base] is the body colour. [minFill] keeps a pane legible where nothing is blurred behind it.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    backdrop: Backdrop? = null,
    base: Color = Evo.colors.glassTint,
    shadow: Float = 1f,
    minFill: Float = 0f,
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = Evo.glass
    val colors = Evo.colors
    val samples = backdrop != null && Build.VERSION.SDK_INT >= 31 && glass.samplesBackdrop
    val layers = if (samples) GlassLayers(rememberGraphicsLayer(), rememberGraphicsLayer(), remember { BackdropEffects() }) else null
    var position by remember { mutableStateOf(Offset.Zero) }
    // Labels over a page that isn't blurred need nearly all of the body behind them.
    // Ghost Mode at 200% is the exception: the pane is gone on purpose, icons and
    // all, so no floor may bring an opaque body back.
    val fill = if (glass.fadedOut) 0f
    else glass.fill.coerceAtLeast(if (samples) minFill else maxOf(minFill, UNBLURRED_FILL))

    Box(
        modifier
            .onGloballyPositioned { position = it.positionInRoot() }
            .drawBehind {
                val radius = cornerRadius.toPx().coerceAtMost(size.minDimension / 2)
                val outline = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(radius))) }
                if (shadow > 0f) glassShadow(outline, glass, colors.isDark, shadow)
                if (layers != null && backdrop != null && Build.VERSION.SDK_INT >= 31) {
                    drawBackdrop(layers, backdrop, position, outline, radius, glass, colors.isDark, base.copy(alpha = fill))
                }
            }
            .clip(RoundedCornerShape(cornerRadius))
            .glassBody(glass, colors, base.copy(alpha = if (samples) 0f else fill), cornerRadius),
        content = content,
    )
}

private const val UNBLURRED_FILL = 0.94f

/** The body of glass, with the light on its rim. */
fun Modifier.glassBody(glass: GlassStyle, colors: EvoColors, body: Color, cornerRadius: Dp): Modifier = drawBehind {
    if (body.alpha > 0f) drawRect(body)
    drawRim(glass, colors.isDark, cornerRadius.toPx())
    // A soft sheet of light along the top edge: the specular sheen that makes the
    // pane read as glass rather than frosted plastic, fading out a third down.
    if (glass.rim > 0f && size.height > 0f) {
        val sheen = glass.rim * if (colors.isDark) 0.07f else 0.13f
        drawRect(
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = sheen),
                1f to Color.Transparent,
            ),
            size = Size(size.width, size.height * 0.4f),
        )
    }
}

/** A hairline all around, and light caught at two opposite corners like on a polished edge. */
private fun DrawScope.drawRim(glass: GlassStyle, dark: Boolean, radiusPx: Float) {
    val radius = radiusPx.coerceAtMost(size.minDimension / 2)
    val hairline = 0.7.dp.toPx()
    val border = if (dark) Color.White.copy(alpha = glass.borderAlpha) else Color.Black.copy(alpha = glass.borderAlpha * 0.6f)
    strokeInside(radius, hairline, SolidColor(border), inset = 0f)
    if (glass.rim <= 0f) return
    val light = glass.rim * if (dark) 0.5f else 0.95f
    strokeInside(
        radius, 1.dp.toPx(),
        Brush.linearGradient(
            0f to Color.White.copy(alpha = light),
            0.32f to Color.White.copy(alpha = light * 0.18f),
            0.68f to Color.White.copy(alpha = light * 0.12f),
            1f to Color.White.copy(alpha = light * 0.6f),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        ),
        inset = hairline * 0.6f,
    )
}

private fun DrawScope.strokeInside(radius: Float, stroke: Float, brush: Brush, inset: Float) {
    val margin = inset + stroke / 2
    if (size.width <= margin * 2 || size.height <= margin * 2) return
    drawRoundRect(
        brush, Offset(margin, margin), Size(size.width - margin * 2, size.height - margin * 2),
        CornerRadius((radius - margin).coerceAtLeast(0f)), style = Stroke(stroke),
    )
}

/** A drop shadow clipped to the outside of the shape, so translucent glass gets no grey slab behind it. */
private fun DrawScope.glassShadow(outline: Path, glass: GlassStyle, dark: Boolean, scale: Float) {
    if (Build.VERSION.SDK_INT < 28 || glass.shadowAlpha <= 0f) return
    val blur = (glass.shadowRadius.toPx() * scale).coerceAtLeast(1f)
    val fall = glass.shadowOffset.toPx() * scale
    val strength = glass.shadowAlpha * if (dark) 1.8f else 0.75f
    clipPath(outline, clipOp = ClipOp.Difference) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.TRANSPARENT
            setShadowLayer(blur, 0f, fall, Color.Black.copy(alpha = strength).toArgb())
        }
        drawIntoCanvas { canvas -> canvas.nativeCanvas.drawPath(outline.asAndroidPath(), paint) }
    }
}

/** What one pane draws of the page: the frosted middle, and the bent, clearer strip along the rim. */
private class GlassLayers(val middle: GraphicsLayer, val rim: GraphicsLayer, val effects: BackdropEffects)

@RequiresApi(31)
private fun DrawScope.drawBackdrop(
    layers: GlassLayers,
    backdrop: Backdrop,
    position: Offset,
    outline: Path,
    cornerPx: Float,
    glass: GlassStyle,
    dark: Boolean,
    body: Color,
) {
    val size = IntSize(this.size.width.toInt().coerceAtLeast(1), this.size.height.toInt().coerceAtLeast(1))
    fun record(layer: GraphicsLayer) = layer.record(size = size) {
        translate(backdrop.origin.x - position.x, backdrop.origin.y - position.y) { drawLayer(backdrop.layer) }
    }
    record(layers.middle)
    layers.middle.renderEffect = layers.effects.middle(glass.blur.toPx(), glass.saturation, glass.tone, dark)
    val bends = Build.VERSION.SDK_INT >= 33 && glass.refraction > 0f
    if (bends) {
        record(layers.rim)
        layers.rim.renderEffect = layers.effects.rim(size, cornerPx, RIM.toPx(), glass.refraction * 26.dp.toPx(), 1.5.dp.toPx(), glass.saturation, glass.tone, dark)
    }
    clipPath(outline) {
        drawLayer(layers.middle)
        drawRect(body)
        if (bends) drawLayer(layers.rim)
    }
}

/** How far in from the edge the page is bent. */
private val RIM = 15.dp

/** Builds the effects once per size and setting rather than every frame. */
private class BackdropEffects {
    private class Kept {
        var key: List<Any>? = null
        var effect: androidx.compose.ui.graphics.RenderEffect? = null
    }

    private val middle = Kept()
    private val rim = Kept()
    private var lens: Any? = null

    private inline fun Kept.get(wanted: List<Any>, make: () -> RenderEffect): androidx.compose.ui.graphics.RenderEffect? {
        if (wanted != key) {
            key = wanted
            effect = make().asComposeRenderEffect()
        }
        return effect
    }

    @RequiresApi(31)
    fun middle(blur: Float, saturation: Float, tone: Float, dark: Boolean) =
        middle.get(listOf(blur, saturation, tone, dark)) { evened(blur, saturation, tone, dark) }

    @RequiresApi(33)
    fun rim(size: IntSize, corner: Float, width: Float, bend: Float, blur: Float, saturation: Float, tone: Float, dark: Boolean) =
        rim.get(listOf(size, corner, width, bend, blur, saturation, tone, dark)) {
            val shader = lens as? Lens ?: Lens().also { lens = it }
            RenderEffect.createChainEffect(shader.effect(size, corner, width, bend), evened(blur, saturation, tone, dark))
        }

    @RequiresApi(31)
    private fun evened(blur: Float, saturation: Float, tone: Float, dark: Boolean): RenderEffect {
        val colors = ColorMatrix().apply { setSaturation(saturation) }
        val gain = GlassTone.gain(dark, tone)
        val lift = GlassTone.lift(dark, tone) * 255f
        colors.postConcat(ColorMatrix(floatArrayOf(gain, 0f, 0f, 0f, lift, 0f, gain, 0f, 0f, lift, 0f, 0f, gain, 0f, lift, 0f, 0f, 0f, 1f, 0f)))
        val filter = ColorMatrixColorFilter(colors)
        return if (blur < 0.5f) RenderEffect.createColorFilterEffect(filter)
        else RenderEffect.createColorFilterEffect(filter, RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP))
    }
}

/**
 * The rim of a thick, rounded pane. It shows the page from further in, more so towards the
 * edge and a little differently for each colour, and fades into the frosted middle.
 */
@RequiresApi(33)
private class Lens {
    private val shader = RuntimeShader(SHADER)

    fun effect(size: IntSize, corner: Float, width: Float, bend: Float): RenderEffect {
        val half = min(size.width, size.height) / 2f
        shader.setFloatUniform("size", size.width.toFloat(), size.height.toFloat())
        shader.setFloatUniform("corner", corner.coerceAtMost(half))
        shader.setFloatUniform("rim", width.coerceAtMost(half))
        shader.setFloatUniform("bend", bend)
        return RenderEffect.createRuntimeShaderEffect(shader, "content")
    }

    private companion object {
        const val SHADER = """
            uniform shader content;
            uniform float2 size;
            uniform float corner;
            uniform float rim;
            uniform float bend;
            float roundRect(float2 p, float2 b, float r) {
                float2 q = abs(p) - b + r;
                return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
            }
            half4 main(float2 coord) {
                float2 halfSize = size * 0.5;
                float2 p = coord - halfSize;
                float d = roundRect(p, halfSize, corner);
                float t = clamp(1.0 + d / rim, 0.0, 1.0);
                if (t <= 0.0) return half4(0.0);
                float2 slope = float2(
                    roundRect(p + float2(1.0, 0.0), halfSize, corner) - roundRect(p - float2(1.0, 0.0), halfSize, corner),
                    roundRect(p + float2(0.0, 1.0), halfSize, corner) - roundRect(p - float2(0.0, 1.0), halfSize, corner));
                float2 inward = -slope / max(length(slope), 0.001);
                float2 shift = inward * bend * (1.0 - sqrt(max(1.0 - t * t, 0.0)));
                half4 seen = content.eval(coord + shift);
                seen.r = content.eval(coord + shift * 1.08).r;
                seen.b = content.eval(coord + shift * 0.92).b;
                return half4(seen.rgb, 1.0) * half(t * t * 0.6);
            }
        """
    }
}
