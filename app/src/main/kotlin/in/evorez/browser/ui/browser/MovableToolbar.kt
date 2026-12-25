package `in`.evorez.browser.ui.browser

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import `in`.evorez.browser.design.Backdrop
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.model.HandMode
import `in`.evorez.browser.model.PillPosition
import `in`.evorez.browser.model.ToolbarPlacement
import `in`.evorez.browser.model.ToolbarSettings
import kotlin.math.abs
import kotlin.math.roundToInt

/** Test tag of the dot the toolbar shrinks to. */
const val TOOLBAR_DOT_TAG = "toolbar-dot"

/** How close to the top or bottom a dropped pill docks there. */
internal val TOOLBAR_SNAP = 64.dp

/** Upward speed that counts as flicking the dot open rather than moving it. */
private val FLICK = 900.dp

private val DOT_SIZE = 52.dp

/** Carries the pill under the finger, from picking it up until it is dropped somewhere. */
@Stable
class ToolbarMover {
    /** Where the pill can go, in root coordinates. */
    var area = Rect.Zero

    /** Where the pill rests while it isn't being moved. */
    private var rest = Rect.Zero

    var lifted by mutableStateOf(false)
        private set
    var drag by mutableStateOf(Offset.Zero)
        private set

    /** Lets plain vertical drags move the pill too, once it floats free of the edges. */
    var free = false

    /** Whether the current style can be moved at all. */
    var enabled = false

    /**
     * Saves the place the pill was dropped at — its bounds, relative to [area]'s top-left —
     * and whether that is somewhere new. The bounds matter to the tab bar, which docks to
     * the edge its rim landed nearest rather than the one its centre did.
     */
    var onDrop: (dropped: Rect, area: Rect) -> Boolean = { _, _ -> false }

    /** The pill was dropped where it already belonged and is on its way back there. */
    var returning by mutableStateOf(false)
        private set

    fun restsAt(coordinates: LayoutCoordinates) {
        if (lifted || drag != Offset.Zero || !coordinates.isAttached) return
        rest = Rect(coordinates.positionInRoot(), coordinates.size.toSize())
    }

    fun lift() {
        lifted = true
        returning = false
    }

    fun dragBy(amount: Offset) {
        val center = rest.center + drag + amount
        if (area.isEmpty || rest.isEmpty) return
        // The pill stops at the screen's edge instead of leaving it, and turns back at once.
        val halfWidth = minOf(rest.width, area.width) / 2
        val halfHeight = minOf(rest.height, area.height) / 2
        drag = Offset(
            center.x.coerceIn(area.left + halfWidth, area.right - halfWidth),
            center.y.coerceIn(area.top + halfHeight, area.bottom - halfHeight),
        ) - rest.center
    }

    /** Leaves the pill under the finger until its new place has been saved and [settle] is called. */
    fun drop() {
        lifted = false
        val dropped = Rect(
            rest.left + drag.x - area.left,
            rest.top + drag.y - area.top,
            rest.right + drag.x - area.left,
            rest.bottom + drag.y - area.top,
        )
        if (area.isEmpty || !onDrop(dropped, area)) returning = true
    }

    /** Puts the pill back where it was picked up. */
    fun cancel() {
        lifted = false
        returning = true
    }

    /** The pill's own position has caught up with where it was dragged. */
    fun settle() {
        lifted = false
        returning = false
        drag = Offset.Zero
    }

    suspend fun glideBack(spec: AnimationSpec<Float>) {
        val from = drag
        animate(1f, 0f, animationSpec = spec) { value, _ -> drag = from * value }
        settle()
    }
}

/** [place] identifies where the pill now belongs; once that changes, its drag is over. */
@Composable
internal fun rememberToolbarMover(place: Any?): ToolbarMover {
    val mover = remember { ToolbarMover() }
    val spec = Evo.motion.spatial(0.001f)
    DisposableEffect(place) {
        mover.settle()
        onDispose {}
    }
    LaunchedEffect(mover.returning) { if (mover.returning) mover.glideBack(spec) }
    return mover
}

/** Lets [mover] carry a pill that rests at an edge. */
internal fun Modifier.carriedBy(mover: ToolbarMover): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            placeable.place(mover.drag.x.roundToInt(), mover.drag.y.roundToInt())
        }
    }
    .onGloballyPositioned(mover::restsAt)

/**
 * Press and hold: letting go runs [onHold], and moving first picks the pill up. Watches from
 * outside its children and takes the touch from them only once it has become a hold.
 */
@Composable
internal fun Modifier.holdGesture(mover: ToolbarMover?, onHold: () -> Unit): Modifier {
    val hold by rememberUpdatedState(onHold)
    val haptics = LocalHapticFeedback.current
    return pointerInput(mover) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed || event.changes.size > 1) break
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                }
                true
            }
            if (ended == true) return@awaitEachGesture

            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            var moved = Offset.Zero
            var carrying = false
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    val amount = change.positionChange()
                    change.consume()
                    if (!change.pressed) {
                        if (carrying) mover?.drop() else hold()
                        carrying = false
                        break
                    }
                    moved += amount
                    if (!carrying && mover?.enabled == true && moved.getDistance() > viewConfiguration.touchSlop) {
                        carrying = true
                        mover.lift()
                    }
                    if (carrying) mover?.dragBy(amount)
                }
            } finally {
                // Cancelled halfway, by a dialog for example: back to where it was.
                if (carrying) mover?.cancel()
            }
        }
    }
}

/** Centres the content on ([x], [y]) thousandths of the space it is given, without leaving it. */
private fun Modifier.centredAt(x: Int, y: Int, drag: () -> Offset): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) {
        val moved = drag()
        placeable.place(
            ToolbarPlacement.edge(x, placeable.width, constraints.maxWidth) + moved.x.roundToInt(),
            ToolbarPlacement.edge(y, placeable.height, constraints.maxHeight) + moved.y.roundToInt(),
        )
    }
}

/** Tells [mover] which part of the screen the pill and the dot may use, clear of the system bars. */
@Composable
internal fun MovableArea(mover: ToolbarMover, content: @Composable () -> Unit = {}) {
    Box(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(6.dp)
            .onGloballyPositioned { mover.area = it.boundsInRoot() },
    ) { content() }
}

/** The pill resting wherever it was dropped, over the page. */
@Composable
internal fun FreeToolbar(
    state: ToolbarState,
    actions: ToolbarActions,
    look: ToolbarSettings,
    mover: ToolbarMover,
    collapse: () -> Float,
    onExpand: () -> Unit,
    backdrop: Backdrop?,
    tint: Color?,
) {
    MovableArea(mover) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Narrower than a docked pill, or there would be no room to move it sideways.
            val width = min(maxWidth * 0.86f * (look.widthPercent / 100f), 420.dp)
            Box(Modifier.centredAt(look.freeX, look.freeY) { mover.drag }) {
                GlassPill(
                    state, actions, look, width, collapse, onExpand,
                    modifier = Modifier.onGloballyPositioned(mover::restsAt),
                    backdrop = backdrop, floating = true, tint = tint,
                )
            }
        }
    }
}

/**
 * The tab bar standing along the left or right edge: the same glass pill, upright, with the
 * tabs in a column and the + at the foot. Holding it and dragging carries it under the
 * finger to another edge, where it docks; holding it still opens the tab overview.
 */
@Composable
internal fun SideTabBar(
    state: ToolbarState,
    actions: ToolbarActions,
    look: ToolbarSettings,
    mover: ToolbarMover,
    backdrop: Backdrop?,
    tint: Color?,
) {
    val metrics = look.metrics()
    val itemSize = tabItemSize(metrics)
    // Raised a little while it is carried, like the pill.
    val lift by animateFloatAsState(if (mover.lifted) 1.04f else 1f, Evo.motion.spatial(0.001f), label = "lift")
    Box(
        Modifier.fillMaxSize(),
        contentAlignment = if (look.position == PillPosition.LEFT) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        BoxWithConstraints(Modifier.padding(horizontal = look.edgeGap.dp)) {
            val length = maxHeight * 0.62f
            GlassSurface(
                Modifier
                    .width(itemSize + 16.dp)
                    .heightIn(max = length)
                    .testTag(TOOLBAR_TAG)
                    .carriedBy(mover)
                    .graphicsLayer {
                        scaleX = lift
                        scaleY = lift
                    },
                cornerRadius = Evo.glass.corner(metrics.height / 2),
                backdrop = backdrop,
                base = tint ?: Evo.colors.glassTint,
                minFill = floatingFill(true, backdrop),
            ) {
                Column(
                    Modifier.padding(4.dp).heightIn(max = length - 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TabBarColumn(
                        state, actions, itemSize,
                        modifier = Modifier.holdGesture(mover) { actions.tabs() },
                    )
                }
            }
        }
    }
}

/**
 * All that is left of a minimised toolbar. A tap or an upward flick opens it again, a drag
 * moves it, and holding it opens the page's quick actions.
 */
@Composable
internal fun ToolbarDot(
    state: ToolbarState,
    look: ToolbarSettings,
    progress: () -> Float,
    backdrop: Backdrop?,
    onOpen: () -> Unit,
    onHold: () -> Unit,
    onMoved: (ToolbarSettings) -> Unit,
) {
    val open by rememberUpdatedState(onOpen)
    val hold by rememberUpdatedState(onHold)
    val current by rememberUpdatedState(look)
    val mover = rememberToolbarMover(look.dotX to look.dotY)
    mover.onDrop = { dropped, area ->
        val moved = ToolbarPlacement.dropDot(current, dropped.center.x, dropped.center.y, area.width, area.height)
        if (moved != current) onMoved(moved)
        moved != current
    }
    val flick = with(LocalDensity.current) { FLICK.toPx() }
    val x = look.dotX ?: if (state.handMode == HandMode.RIGHT) 1000 else 0
    val motion = Evo.motion
    val appear = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, motion.spatial(0.001f)) }

    MovableArea(mover) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.centredAt(x, look.dotY) { mover.drag }) {
                GlassSurface(
                    Modifier
                        .testTag(TOOLBAR_DOT_TAG)
                        .onGloballyPositioned(mover::restsAt)
                        .graphicsLayer {
                            scaleX = appear.value
                            scaleY = appear.value
                        }
                        .semantics {
                            contentDescription = "Toolbar, minimised"
                            onClick("Show toolbar") { open(); true }
                            customActions = listOf(CustomAccessibilityAction("Page actions") { hold(); true })
                        }
                        .pointerInput(Unit) {
                            val velocity = VelocityTracker()
                            var total = Offset.Zero
                            detectDragGestures(
                                onDragStart = {
                                    velocity.resetTracking()
                                    total = Offset.Zero
                                    mover.lift()
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    total += amount
                                    velocity.addPosition(change.uptimeMillis, total)
                                    mover.dragBy(amount)
                                },
                                onDragEnd = {
                                    val speed = velocity.calculateVelocity()
                                    if (speed.y < -flick && abs(speed.y) > abs(speed.x)) {
                                        mover.cancel()
                                        open()
                                    } else {
                                        mover.drop()
                                    }
                                },
                                onDragCancel = mover::cancel,
                            )
                        }
                        .pointerInput(Unit) { detectTapGestures(onLongPress = { hold() }, onTap = { open() }) },
                    cornerRadius = DOT_SIZE / 2,
                    backdrop = backdrop,
                    minFill = floatingFill(true, backdrop),
                ) {
                    DotFace(state, progress)
                }
            }
        }
    }
}

@Composable
private fun DotFace(state: ToolbarState, progress: () -> Float) {
    Box(Modifier.size(DOT_SIZE), contentAlignment = Alignment.Center) {
        if (state.loading) {
            CircularProgressIndicator(
                progress = progress, modifier = Modifier.size(DOT_SIZE - 6.dp), color = Evo.colors.accent,
                strokeWidth = 2.dp, trackColor = Color.Transparent,
            )
        }
        val (icon, tint) = securityIcon(state)
        EvoIcon(icon, null, tint = if (state.private) Evo.colors.privateAccent else tint, size = 20.dp)
        if (state.blocked > 0 && state.blockingEnabled) {
            Text(
                if (state.blocked > 99) "99+" else state.blocked.toString(),
                style = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 10.sp, lineHeight = 13.sp),
                color = Evo.colors.onAccent,
                modifier = Modifier.align(Alignment.TopEnd).clip(CircleShape).background(Evo.colors.accent).padding(horizontal = 4.dp),
            )
        }
    }
}

/** Whether the toolbar is nearer the top of the screen than the bottom. */
internal fun ToolbarSettings.nearTop(): Boolean = if (isFree) freeY < 500 else position == PillPosition.TOP
