package `in`.evorez.browser.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.downloads.Transfer
import `in`.evorez.browser.model.DownloadRecord
import `in`.evorez.browser.model.DownloadStatus
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The download island: a dark glass pill under the status bar that carries the
 * newest download of this session — progress ring with percentage, file name and
 * rate while running, a check (or warning) when it settles. It does not fade on
 * a timer: it stays until swiped up (enter and exit share the top path), and a
 * tap opens Downloads. Motion follows the springs in Evo.motion, so reduced
 * motion settings flatten it to near-snaps; a flick dismissal keeps the finger's
 * velocity and may overshoot slightly, the way the gesture earned it.
 */
/** FIX-02 visibility decision: shown only when active and not covered by Downloads. */
internal fun downloadIslandVisible(active: Boolean, hiddenByScreen: Boolean): Boolean =
    active && !hiddenByScreen

@Composable
internal fun DownloadIsland(active: Boolean, modifier: Modifier = Modifier, hiddenByScreen: Boolean = false) {
    val scope = app
    val downloads = scope.container.downloads
    val records by downloads.records.collectAsStateWithLifecycle(initialValue = emptyList())
    val progress by downloads.progress.collectAsStateWithLifecycle()

    // Only downloads started in this session of the interface get an island;
    // yesterday's finished files must not greet every launch.
    val startedAt = remember { System.currentTimeMillis() }
    val dismissed = remember { mutableStateListOf<String>() }

    // A private tab's download stays behind the same lock as in the Downloads
    // list: while private tabs are locked, its name never reaches the island.
    val privateLocked = settingsState().privateTabLock && !scope.activity.privateUnlocked
    val fresh = records.filter {
        it.createdAt >= startedAt && it.id !in dismissed && !(privateLocked && downloads.isPrivate(it))
    }
    val candidate = fresh.firstOrNull {
        it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.PAUSED
    } ?: fresh.firstOrNull {
        it.status == DownloadStatus.COMPLETED || it.status == DownloadStatus.FAILED
    }
    val shown = if (active) candidate else null

    // EVO4-16: a completed download's island dismisses itself after the
    // check has had a moment to register; failures stay until swiped up.
    // (Swiping up at any point dismisses without cancelling, per record.)
    LaunchedEffect(shown?.id, shown?.status) {
        if (shown?.status == DownloadStatus.COMPLETED) {
            delay(3_500)
            shown?.let { dismissed.add(it.id) }
        }
    }

    val motion = Evo.motion
    val currentMotion by rememberUpdatedState(motion)
    val density = LocalDensity.current
    val enterTravelPx = with(density) { 120.dp.toPx() }
    val dismissExtraPx = with(density) { 48.dp.toPx() }
    val dismissThresholdPx = with(density) { 72.dp.toPx() }

    val offsetAnim = remember { Animatable(0f) }
    val alphaAnim = remember { Animatable(0f) }
    var islandHeightPx by remember { mutableIntStateOf(0) }
    var pressed by remember { mutableStateOf(false) }
    val pressScale by animateFloatAsState(
        if (pressed) 0.96f else 1f, currentMotion.effects(), label = "islandPress",
    )
    val animScope = rememberCoroutineScope()

    fun dismissCurrent(velocityPxPerSecond: Float) {
        val id = shown?.id ?: return
        val motionNow = currentMotion
        animScope.launch {
            val target = -(islandHeightPx.coerceAtLeast(120) + dismissExtraPx)
            // Bounce only when the flick itself carried the momentum (Apple guidance).
            val spec = if (!motionNow.enabled) {
                motionNow.spatial<Float>()
            } else {
                spring<Float>(
                    dampingRatio = if (abs(velocityPxPerSecond) > 800f) 0.8f else 1f,
                    stiffness = motionNow.stiffness,
                )
            }
            launch { alphaAnim.animateTo(0f, motionNow.effects()) }
            offsetAnim.animateTo(target, spec, initialVelocity = velocityPxPerSecond)
            dismissed.add(id)
        }
    }

    fun settleBack(velocityPxPerSecond: Float) {
        val motionNow = currentMotion
        animScope.launch {
            launch { alphaAnim.animateTo(1f, motionNow.effects()) }
            offsetAnim.animateTo(0f, motionNow.spatial(), initialVelocity = velocityPxPerSecond)
        }
    }

    // Arrive from the status bar, from the value currently on screen (interruptible).
    val shownId = shown?.id
    LaunchedEffect(shownId) {
        if (shownId == null) return@LaunchedEffect
        val motionNow = currentMotion
        offsetAnim.snapTo(-enterTravelPx)
        alphaAnim.snapTo(0f)
        launch { alphaAnim.animateTo(if (downloadIslandVisible(active, hiddenByScreen)) 1f else 0f, motionNow.effects()) }
        offsetAnim.animateTo(0f, motionNow.spatial())
    }

    // FIX-02: on the Downloads screen the island fades out in place (state and
    // animations preserved, downloads untouched) and fades back on leave —
    // no instant vanish/re-enter flicker, and a user-dismissed island stays
    // dismissed because `dismissed` is untouched.
    LaunchedEffect(hiddenByScreen) {
        alphaAnim.animateTo(if (hiddenByScreen) 0f else 1f, currentMotion.effects())
    }

    Box(
        modifier.fillMaxWidth().statusBarsPadding().padding(top = 10.dp, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        val record = shown ?: return@Box
        val transfer = progress[record.id]
        val received = transfer?.bytes ?: record.receivedBytes
        val total = transfer?.total?.takeIf { it > 0 } ?: record.totalBytes.takeIf { it > 0 }
        val fraction = if (total != null && total > 0) {
            (received.toFloat() / total).coerceIn(0f, 1f)
        } else {
            null
        }
        val othersActive = fresh.count {
            it.id != record.id &&
                (it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.PAUSED)
        }
        val subtitle = downloadSubtitle(record, received, total, transfer) +
            if (othersActive > 0 && record.status != DownloadStatus.FAILED) " \u00b7 +$othersActive more" else ""
        GlassSurface(
            modifier = Modifier
                .widthIn(max = 372.dp)
                .onSizeChanged { islandHeightPx = it.height }
                .graphicsLayer {
                    translationY = offsetAnim.value
                    alpha = alphaAnim.value.coerceIn(0f, 1f)
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .semantics {
                    if (downloadIslandVisible(active, hiddenByScreen)) {
                        role = Role.Button
                        contentDescription = "${record.fileName}, $subtitle. Double tap to open Downloads."
                        onClick {
                            scope.nav.open(Screen.Downloads)
                            true
                        }
                    }
                }
                .pointerInput(record.id, hiddenByScreen) {
                    if (hiddenByScreen) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        pressed = true
                        val startY = down.position.y
                        var dragging = false
                        var baseOffset = offsetAnim.value
                        val samples = mutableListOf(down.uptimeMillis to down.position.y)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.pressed) {
                                change.consume()
                                val dy = change.position.y - startY
                                if (!dragging && abs(dy) > viewConfiguration.touchSlop) {
                                    dragging = true
                                    // Grab from the presentation value, not the target.
                                    baseOffset = offsetAnim.value
                                }
                                if (dragging) {
                                    val raw = baseOffset + dy
                                    val target = if (raw <= 0f) {
                                        raw
                                    } else {
                                        rubberBand(raw, islandHeightPx.coerceAtLeast(1))
                                    }
                                    animScope.launch { offsetAnim.snapTo(target) }
                                }
                                samples += change.uptimeMillis to change.position.y
                                if (samples.size > 6) samples.removeAt(0)
                            } else {
                                pressed = false
                                if (!dragging) {
                                    scope.nav.open(Screen.Downloads)
                                } else {
                                    val velocity = gestureVelocity(samples)
                                    // Project where the flick is going, then decide (exponential decay).
                                    val projected = offsetAnim.value + (velocity / 1000f) * (0.998f / (1f - 0.998f))
                                    if (projected < -dismissThresholdPx) dismissCurrent(velocity) else settleBack(velocity)
                                }
                                change.consume()
                                break
                            }
                        }
                        pressed = false
                    }
                },
            cornerRadius = Evo.glass.corner(34.dp),
            base = Color(0xFF0B0B0D),
            minFill = 0.94f,
        ) {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DownloadBadge(record, fraction)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        record.fileName,
                        style = Evo.type.body.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        subtitle,
                        style = Evo.type.caption,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private fun downloadSubtitle(
    record: DownloadRecord,
    received: Long,
    total: Long?,
    transfer: Transfer?,
): String = when (record.status) {
    DownloadStatus.QUEUED -> "Queued\u2026"
    DownloadStatus.PAUSED -> "Paused \u00b7 ${amount(received, total)}"
    DownloadStatus.COMPLETED -> "Downloaded \u00b7 ${formatBytes(received)}"
    DownloadStatus.FAILED -> record.error?.take(64) ?: "Download failed"
    else -> {
        val amountText = amount(received, total)
        val speed = transfer?.bytesPerSecond?.takeIf { it > 0 }
        // EVO4-16: the percentage is shown ONCE, inside the badge circle;
        // the subtitle carries amounts and speed only.
        if (total != null && total > 0) {
            amountText + (speed?.let { " \u00b7 ${formatBytes(it)}/s" } ?: "")
        } else {
            "$amountText downloaded" + (speed?.let { " \u00b7 ${formatBytes(it)}/s" } ?: "")
        }
    }
}

private fun amount(received: Long, total: Long?): String =
    if (total != null && total > 0) "${formatBytes(received)} of ${formatBytes(total)}" else formatBytes(received)

/** Release velocity in px/s from the last few pointer samples. */
private fun gestureVelocity(samples: List<Pair<Long, Float>>): Float {
    if (samples.size < 2) return 0f
    val first = samples.first()
    val last = samples.last()
    val dtSeconds = (last.first - first.first) / 1000f
    if (dtSeconds <= 0f) return 0f
    return (last.second - first.second) / dtSeconds
}

/** Soft boundary: further past the edge, the less the island follows. */
private fun rubberBand(overshoot: Float, dimension: Int): Float {
    val constant = 0.55f
    return (overshoot * dimension * constant) / (dimension + constant * overshoot)
}

@Composable
private fun DownloadBadge(record: DownloadRecord, fraction: Float?) {
    val motion = Evo.motion
    val shownFraction by animateFloatAsState(
        fraction ?: 0f, motion.spatial(), label = "islandFraction",
    )
    val rotation by rememberInfiniteTransition(label = "islandSpin").animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(1200, easing = LinearEasing)),
        label = "islandSpinAngle",
    )
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        when (record.status) {
            DownloadStatus.COMPLETED -> {
                Box(
                    Modifier.fillMaxSize().clip(CircleShape).background(Color(0xFF30D158)),
                    contentAlignment = Alignment.Center,
                ) {
                    EvoIcon(Glyphs.Check, null, tint = Color.White, size = 20.dp)
                }
            }
            DownloadStatus.FAILED -> {
                Box(
                    Modifier.fillMaxSize().clip(CircleShape).background(Color(0xFFFF453A)),
                    contentAlignment = Alignment.Center,
                ) {
                    EvoIcon(Glyphs.Warning, null, tint = Color.White, size = 18.dp)
                }
            }
            else -> {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 3.dp.toPx()
                    val inset = stroke / 2
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawArc(
                        Color.White.copy(alpha = 0.22f), -90f, 360f, false,
                        topLeft = Offset(inset, inset), size = arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                    if (fraction != null) {
                        if (shownFraction > 0f) {
                            drawArc(
                                Color.White, -90f, 360f * shownFraction, false,
                                topLeft = Offset(inset, inset), size = arcSize,
                                style = Stroke(stroke, cap = StrokeCap.Round),
                            )
                        }
                    } else {
                        drawArc(
                            Color.White, rotation, 100f, false,
                            topLeft = Offset(inset, inset), size = arcSize,
                            style = Stroke(stroke, cap = StrokeCap.Round),
                        )
                    }
                }
                if (record.status == DownloadStatus.PAUSED) {
                    EvoIcon(Glyphs.Pause, null, tint = Color.White, size = 15.dp)
                } else if (fraction != null) {
                    Text(
                        "${percentOf(fraction)}%",
                        style = Evo.type.caption,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                    )
                } else {
                    EvoIcon(Glyphs.Download, null, tint = Color.White, size = 15.dp)
                }
            }
        }
    }
}

private fun percentOf(fraction: Float): Int = (fraction * 100).toInt().coerceIn(0, 100)
