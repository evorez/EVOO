package `in`.evorez.browser.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * Elastic overscroll (EVO2-22): pulling past either end stretches the
 * content with diminishing resistance up to [maxPx] on screen, the finger
 * stays linked to the raw pull, and release springs it home. The connection
 * buffers leftover scroll without consuming it, so collapsing headers and
 * inner lists keep their own behaviour, and boundaries never deform
 * permanently. Velocity carries into the stretch a little before settling.
 */
@Stable
class ElasticOverscrollState internal constructor(
    internal val maxPx: Float,
    private val scope: CoroutineScope,
) {
    var rawPull by mutableFloatStateOf(0f)
        internal set

    private var settleJob: Job? = null

    /** Resistance curve: near 1:1 near rest, asymptote at [maxPx]. */
    val offsetPx: Float
        get() = if (maxPx <= 0f) 0f else rawPull * maxPx / (maxPx + abs(rawPull))

    private fun settle(velocityPx: Float = 0f) {
        settleJob?.cancel()
        if (rawPull == 0f) return
        settleJob = scope.launch {
            val animatable = Animatable(rawPull)
            // A flick toward the stretch adds a touch of travel, then springs home.
            if (velocityPx * rawPull > 0f) {
                animatable.animateTo(
                    (rawPull + velocityPx * 0.08f).coerceIn(-maxPx * 3f, maxPx * 3f),
                    spring(dampingRatio = 1f, stiffness = 900f, visibilityThreshold = 0.5f),
                ) { rawPull = value }
            }
            animatable.animateTo(
                0f,
                spring(dampingRatio = 0.72f, stiffness = 320f, visibilityThreshold = 0.5f),
            ) { rawPull = value }
            rawPull = 0f
        }
    }

    val connection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.Drag) return Offset.Zero
            settleJob?.cancel()
            settleJob = null
            if (rawPull == 0f) return Offset.Zero
            // Moving back toward rest consumes 1:1 (in raw space) first, so
            // content does not jump while the stretch is being taken back.
            if (available.y * rawPull < 0f) {
                val before = rawPull
                rawPull += available.y
                return if (sign(rawPull) != sign(before)) {
                    rawPull = 0f
                    Offset(0f, -before)
                } else {
                    Offset(0f, available.y)
                }
            }
            return Offset.Zero
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.Drag && available.y != 0f) {
                // Buffer the leftover as raw pull but consume nothing: ancestor
                // connections (the collapsing header) see the same delta.
                rawPull = (rawPull + available.y).coerceIn(-maxPx * 3f, maxPx * 3f)
            }
            return Offset.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            settle(available.y)
            return Velocity.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            settle(available.y)
            return Velocity.Zero
        }
    }
}

@Composable
fun rememberElasticOverscroll(max: Dp = 56.dp): ElasticOverscrollState {
    val maxPx = with(LocalDensity.current) { max.toPx() }
    val scope = rememberCoroutineScope()
    return remember(maxPx, scope) { ElasticOverscrollState(maxPx, scope) }
}

/** Applies elastic overscroll to a scrolling container (draw-phase stretch). */
fun Modifier.elasticOverscroll(state: ElasticOverscrollState): Modifier = this
    .graphicsLayer { translationY = state.offsetPx }
    .nestedScroll(state.connection)

/** Convenience for settings-style screens. */
@Composable
fun Modifier.settingsElasticScroll(): Modifier = elasticOverscroll(rememberElasticOverscroll())
