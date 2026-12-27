package `in`.evorez.browser.ui.browser

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import `in`.evorez.browser.design.Backdrop
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.model.HandMode
import `in`.evorez.browser.model.TabBarPosition
import `in`.evorez.browser.model.TabBarSettings
import `in`.evorez.browser.model.PillPosition
import `in`.evorez.browser.model.AddressBarPlacement
import `in`.evorez.browser.model.AddressBarSettings
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Test tag of the dot the addressBar shrinks to. */
const val ADDRESS_BAR_DOT_TAG = "toolbar-dot"

/** How close to the top or bottom a dropped pill docks there. */
internal val TOOLBAR_SNAP = 64.dp

/** Upward speed that counts as flicking the dot open rather than moving it. */
private val FLICK = 900.dp

private val DOT_SIZE = 52.dp

/** Carries the pill under the finger, from picking it up until it is dropped somewhere. */
@Stable
class AddressBarMover {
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

    /** Where the pill would land if dropped now, relative to [area]; null until both are known. */
    fun landingRect(): Rect? {
        if (area.isEmpty || rest.isEmpty) return null
        return Rect(
            rest.left + drag.x - area.left,
            rest.top + drag.y - area.top,
            rest.right + drag.x - area.left,
            rest.bottom + drag.y - area.top,
        )
    }

    /** Leaves the pill under the finger until its new place has been saved and [settle] is called. */
    fun drop() {
        lifted = false
        val dropped = landingRect()
        if (dropped == null || !onDrop(dropped, area)) returning = true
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
internal fun rememberAddressBarMover(place: Any?): AddressBarMover {
    val mover = remember { AddressBarMover() }
    val spec = Evo.motion.spatial(0.001f)
    DisposableEffect(place) {
        mover.settle()
        onDispose {}
    }
    LaunchedEffect(mover.returning) { if (mover.returning) mover.glideBack(spec) }
    return mover
}

/** Lets [mover] carry a pill that rests at an edge. */
internal fun Modifier.carriedBy(mover: AddressBarMover): Modifier = this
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
internal fun Modifier.holdGesture(mover: AddressBarMover?, onHold: () -> Unit): Modifier {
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
            AddressBarPlacement.edge(x, placeable.width, constraints.maxWidth) + moved.x.roundToInt(),
            AddressBarPlacement.edge(y, placeable.height, constraints.maxHeight) + moved.y.roundToInt(),
        )
    }
}

/** Tells [mover] which part of the screen the pill and the dot may use, clear of the system bars. */
@Composable
internal fun MovableArea(mover: AddressBarMover, content: @Composable () -> Unit = {}) {
    Box(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(6.dp)
            .onGloballyPositioned { mover.area = it.boundsInRoot() },
    ) { content() }
}

/** The pill resting wherever it was dropped, over the page. */
@Composable
internal fun FreeAddressBar(
    state: AddressBarState,
    actions: AddressBarActions,
    look: AddressBarSettings,
    mover: AddressBarMover,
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

/** How far a held finger may wander on the tab bar before a hold stops counting as one. */
private val TAB_BAR_DRIFT = 96.dp

/**
 * Hold the tab bar and drag it about. Unlike [holdGesture], which needs the finger still
 * for the whole long press, this tolerates the wandering a finger does while resting on
 * the tabs themselves: held for a long press within [TAB_BAR_DRIFT] of where it landed,
 * the bar is picked up — haptic and all — and follows from there. A tap is left to the
 * tabs, a sweep to scrolling them, and a hold released where it started runs [onHold].
 * Watches from outside its children and takes the touch only once it has become a hold.
 */
@Composable
internal fun Modifier.tabBarHoldDrag(mover: AddressBarMover?, onHold: () -> Unit): Modifier {
    val hold by rememberUpdatedState(onHold)
    val haptics = LocalHapticFeedback.current
    return pointerInput(mover) {
        val driftLimit = TAB_BAR_DRIFT.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var before = Offset.Zero
            var carried = Offset.Zero
            var activated = false
            var finished = false
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val amount = change.positionChange()
                    if (!change.pressed) {
                        // Only a gesture that became a hold takes the release; a plain
                        // tap is left unconsumed for the tab or + it landed on.
                        if (activated) {
                            change.consume()
                            val m = mover
                            if (carried.getDistance() > viewConfiguration.touchSlop && m != null && m.enabled) {
                                m.drop()
                            } else {
                                m?.cancel()
                                hold()
                            }
                        }
                        finished = true
                        break
                    }
                    if (event.changes.size > 1) break
                    if (!activated) {
                        before += amount
                        val held = change.uptimeMillis - down.uptimeMillis
                        if (before.getDistance() <= driftLimit && held >= viewConfiguration.longPressTimeoutMillis) {
                            activated = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val m = mover
                            if (m != null && m.enabled) {
                                m.lift()
                                m.dragBy(before)
                            }
                        } else if (before.getDistance() > driftLimit) {
                            // A sweep across the tabs to scroll them: leave the touch alone.
                            break
                        }
                    } else {
                        val m = mover
                        if (m != null && m.enabled) {
                            change.consume()
                            carried += amount
                            m.dragBy(amount)
                        }
                    }
                }
            } finally {
                // Cancelled halfway, by a dialog for example: back to where it was.
                if (activated && !finished) mover?.cancel()
            }
        }
    }
}

/**
 * The tab bar on its own, apart from the addressBar: the open tabs in a glass pill docked to
 * one edge of the screen — along the top or bottom, or standing upright along the left or
 * right. [topOffset] and [bottomOffset] stack it beside the addressBar when both share an
 * edge. Holding it and dragging carries it under the finger to another edge, where it
 * docks; holding it still opens the tab overview. Carried to a side edge and held there,
 * the bar tucks away to a slim line; once out, it stays out until then.
 */
@Composable
internal fun FloatingTabBar(
    state: AddressBarState,
    actions: AddressBarActions,
    tabBar: TabBarSettings,
    mover: AddressBarMover,
    backdrop: Backdrop?,
    tint: Color?,
    topOffset: Dp = 8.dp,
    bottomOffset: Dp = 8.dp,
) {
    // Docked along a side edge, the bar stays out once shown; it hides only when dragged
    // to an edge and held there, then rests as a slim line to tap back out.
    var edgeOpen by remember { mutableStateOf(true) }
    val edgeZone = with(LocalDensity.current) { 36.dp.toPx() }
    var edgeGlow by remember { mutableStateOf<Pair<TabBarPosition, Float>?>(null) }
    val scope = rememberCoroutineScope()
    var dwellJob by remember { mutableStateOf<Job?>(null) }
    var dwellSide by remember { mutableStateOf<TabBarPosition?>(null) }
    fun stopDwell() {
        dwellJob?.cancel()
        dwellJob = null
        dwellSide = null
        edgeGlow = null
    }
    LaunchedEffect(mover.lifted) {
        if (!mover.lifted) {
            stopDwell()
            return@LaunchedEffect
        }
        snapshotFlow { mover.landingRect() }.collect { rect ->
            val areaWidth = mover.area.width
            val side = when {
                rect == null || areaWidth <= 0f -> null
                rect.left < edgeZone -> TabBarPosition.LEFT
                areaWidth - rect.right < edgeZone -> TabBarPosition.RIGHT
                else -> null
            }
            if (side == null) {
                stopDwell()
            } else if (dwellSide != side) {
                stopDwell()
                dwellSide = side
                val held = side
                dwellJob = scope.launch {
                    animate(0f, 1f, animationSpec = tween(700, easing = LinearEasing)) { value, _ ->
                        if (dwellSide == held) edgeGlow = held to value
                    }
                    if (dwellSide == held) {
                        mover.drop()
                        mover.settle()
                        edgeOpen = false
                        dwellSide = null
                        edgeGlow = null
                    }
                }
            }
        }
    }
    MovableArea(mover) {
        Box(Modifier.fillMaxSize()) {
            when (tabBar.position) {
                TabBarPosition.TOP -> Box(Modifier.align(Alignment.TopCenter).padding(top = topOffset)) {
                    HorizontalTabBar(state, actions, tabBar, mover, backdrop, tint)
                }
                TabBarPosition.BOTTOM -> Box(Modifier.align(Alignment.BottomCenter).padding(bottom = bottomOffset)) {
                    HorizontalTabBar(state, actions, tabBar, mover, backdrop, tint)
                }
                TabBarPosition.LEFT, TabBarPosition.RIGHT -> BoxWithConstraints(
                    Modifier.fillMaxSize().padding(horizontal = 8.dp),
                    contentAlignment = if (tabBar.position == TabBarPosition.LEFT) Alignment.CenterStart else Alignment.CenterEnd,
                ) {
                    val length = maxHeight * 0.62f
                    if (edgeOpen) {
                        TabBarSurface(
                            state, actions, tabBar, mover, backdrop, tint, vertical = true,
                            modifier = Modifier.width(tabItemSize(tabBar.height.dp) + 16.dp).heightIn(max = length),
                        )
                    } else {
                        Box(
                            Modifier.width(10.dp).fillMaxHeight(0.16f)
                                .clickable(role = Role.Button, onClickLabel = "Show tab bar") { edgeOpen = true }
                                .semantics { contentDescription = "Show tab bar" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.height(maxHeight * 0.08f).width(2.dp).clip(RoundedCornerShape(1.dp))
                                    .background(Evo.colors.accent.copy(alpha = 0.9f)),
                            )
                        }
                    }
                }
            }
            val glow = edgeGlow
            if (glow != null) {
                val (side, fraction) = glow
                Box(
                    Modifier
                        .align(if (side == TabBarPosition.LEFT) Alignment.CenterStart else Alignment.CenterEnd)
                        .width((2f + 4f * fraction).dp)
                        .fillMaxHeight(0.08f + 0.32f * fraction)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Evo.colors.danger.copy(alpha = 0.4f + 0.6f * fraction)),
                )
            }
        }
    }
}

/** The tab bar lying along the top or bottom: as wide as the screen allows, up to a cap. */
@Composable
private fun HorizontalTabBar(
    state: AddressBarState,
    actions: AddressBarActions,
    tabBar: TabBarSettings,
    mover: AddressBarMover,
    backdrop: Backdrop?,
    tint: Color?,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        TabBarSurface(
            state, actions, tabBar, mover, backdrop, tint, vertical = false,
            modifier = Modifier.width(min(maxWidth, 640.dp)),
        )
    }
}

/** The tab bar's glass pill: tabs in a row, or in a column when it stands along a side. */
@Composable
private fun TabBarSurface(
    state: AddressBarState,
    actions: AddressBarActions,
    tabBar: TabBarSettings,
    mover: AddressBarMover,
    backdrop: Backdrop?,
    tint: Color?,
    vertical: Boolean,
    modifier: Modifier = Modifier,
) {
    val itemSize = tabItemSize(tabBar.height.dp)
    // Raised a little while it is carried, like the pill.
    val lift by animateFloatAsState(if (mover.lifted) 1.04f else 1f, Evo.motion.spatial(0.001f), label = "lift")
    GlassSurface(
        modifier
            .testTag(TAB_BAR_TAG)
            .carriedBy(mover)
            .graphicsLayer {
                scaleX = lift
                scaleY = lift
            }
            .borderProgress(state, 999.dp)
            .semantics {
                contentDescription = "Tab bar: ${state.tabBarTabs.size} tabs. Hold and drag to move it to an edge"
            },
        cornerRadius = 999.dp,
        backdrop = backdrop,
        base = tint ?: Evo.colors.glassTint,
        minFill = floatingFill(true, backdrop),
    ) {
        if (vertical) {
            // fillMaxWidth: the bar is itemSize + 16dp wide, so without it the
            // column hugs the start edge and the pills sit off-centre.
            Column(Modifier.padding(4.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                TabBarColumn(
                    state, actions, itemSize,
                    modifier = Modifier.tabBarHoldDrag(mover) { actions.tabs() },
                )
            }
        } else {
            Row(
                Modifier.height(tabBar.height.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TabBarRow(
                    state, actions, itemSize,
                    modifier = Modifier.fillMaxWidth().tabBarHoldDrag(mover) { actions.tabs() },
                )
            }
        }
    }
}

/**
 * All that is left of a minimised addressBar. A tap or an upward flick opens it again, a drag
 * moves it, and holding it opens the page's quick actions.
 */
@Composable
internal fun AddressBarDot(
    state: AddressBarState,
    look: AddressBarSettings,
    progress: () -> Float,
    backdrop: Backdrop?,
    onOpen: () -> Unit,
    onHold: () -> Unit,
    onMoved: (AddressBarSettings) -> Unit,
) {
    val open by rememberUpdatedState(onOpen)
    val hold by rememberUpdatedState(onHold)
    val current by rememberUpdatedState(look)
    val mover = rememberAddressBarMover(look.dotX to look.dotY)
    mover.onDrop = { dropped, area ->
        val moved = AddressBarPlacement.dropDot(current, dropped.center.x, dropped.center.y, area.width, area.height)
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
                        .testTag(ADDRESS_BAR_DOT_TAG)
                        .onGloballyPositioned(mover::restsAt)
                        .graphicsLayer {
                            scaleX = appear.value
                            scaleY = appear.value
                        }
                        .semantics {
                            contentDescription = "Address bar, minimised"
                            onClick("Show address bar") { open(); true }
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
private fun DotFace(state: AddressBarState, progress: () -> Float) {
    Box(Modifier.size(DOT_SIZE), contentAlignment = Alignment.Center) {
        if (state.loading) {
            CircularProgressIndicator(
                progress = progress, modifier = Modifier.size(DOT_SIZE - 6.dp), color = Evo.colors.accent,
                strokeWidth = 2.dp, trackColor = Color.Transparent,
            )
        }
        // A secure page needs no mark; the dot wears the site's initial instead.
        val mark = securityIcon(state)
        if (mark != null) {
            val (icon, tint) = mark
            EvoIcon(icon, null, tint = if (state.private) Evo.colors.privateAccent else tint, size = 20.dp)
        } else {
            Text(
                state.label.firstOrNull()?.uppercase() ?: "E",
                style = Evo.type.label,
                color = if (state.private) Evo.colors.privateAccent else Evo.colors.text,
            )
        }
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

/** Whether the addressBar is nearer the top of the screen than the bottom. */
internal fun AddressBarSettings.nearTop(): Boolean = if (isFree) freeY < 500 else position == PillPosition.TOP
