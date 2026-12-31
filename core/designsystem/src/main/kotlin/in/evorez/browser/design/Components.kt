package `in`.evorez.browser.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import kotlin.math.roundToInt
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Icon button with a 44dp target and a spoken label. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EvoIconButton(
    glyph: Glyph,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Evo.colors.text,
    onLongClick: (() -> Unit)? = null,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .combinedClickable(enabled = enabled, role = Role.Button, onClick = onClick, onLongClick = onLongClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        EvoIcon(glyph, null, tint = if (enabled) tint else tint.copy(alpha = 0.3f), size = iconSize)
    }
}

enum class ButtonEmphasis { PRIMARY, TONAL, PLAIN, DANGER }

@Composable
fun EvoButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasis: ButtonEmphasis = ButtonEmphasis.TONAL,
    enabled: Boolean = true,
    glyph: Glyph? = null,
) {
    val colors = Evo.colors
    val (background, content) = when (emphasis) {
        ButtonEmphasis.PRIMARY -> colors.accent to colors.onAccent
        ButtonEmphasis.TONAL -> colors.fill to colors.text
        ButtonEmphasis.PLAIN -> Color.Transparent to colors.accent
        ButtonEmphasis.DANGER -> colors.fill to colors.danger
    }
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 46.dp)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (glyph != null) {
            EvoIcon(glyph, null, tint = content, size = 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text, style = if (emphasis == ButtonEmphasis.PRIMARY) Evo.type.headline else Evo.type.label,
            color = content, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The title of a group of rows. It stands in line with their text, outside the card. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = Evo.type.overline,
        color = Evo.colors.textMuted,
        modifier = modifier.padding(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 9.dp).semantics { heading() },
    )
}

/** Small print under a card. */
@Composable
fun SectionFooter(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = Evo.type.caption,
        color = Evo.colors.textMuted,
        modifier = modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 12.dp),
    )
}

private val ROW_PADDING = 16.dp
private val TILE_SIZE = 30.dp
private val ROW_GAP = 14.dp

/** The size of a picture that starts a row, and where the text beside it begins. */
val LEADING_SIZE = 36.dp
val LEADING_INSET = ROW_PADDING + LEADING_SIZE + ROW_GAP

/** A white symbol on a coloured rounded square, the way settings are listed. */
@Composable
fun IconTile(glyph: Glyph, color: Color, modifier: Modifier = Modifier, size: Dp = TILE_SIZE) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.27f)).background(
            Brush.verticalGradient(listOf(lerp(color, Color.White, 0.14f), color)),
        ),
        contentAlignment = Alignment.Center,
    ) {
        EvoIcon(glyph, null, tint = Color.White, size = size * 0.62f)
    }
}

/** The arrow at the end of rows that open another page. */
@Composable
fun Chevron() {
    EvoIcon(Glyphs.Forward, null, tint = Evo.colors.textMuted.copy(alpha = 0.55f), size = 18.dp)
}

/**
 * One row of a card. With a [tile] colour the glyph becomes a tile, [value] stands before the end
 * and [opensPage] adds the arrow. Outside a [GroupedList] it is a plain row.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    glyph: Glyph? = null,
    glyphTint: Color = Evo.colors.accent,
    tile: Color? = null,
    /** Stands where the glyph would, [LEADING_SIZE] wide. */
    leading: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    titleColor: Color = Evo.colors.text,
    value: String? = null,
    opensPage: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    val iconSize = if (leading != null) LEADING_SIZE else if (tile != null) TILE_SIZE else 23.dp
    Row(
        modifier
            .cell(if (glyph != null || leading != null) ROW_PADDING + iconSize + ROW_GAP else ROW_PADDING)
            .fillMaxWidth()
            .then(
                if (onClick != null || onLongClick != null) {
                    Modifier.combinedClickable(enabled = enabled, onClick = onClick ?: {}, onLongClick = onLongClick)
                } else Modifier,
            )
            .alpha(if (enabled) 1f else 0.4f)
            .defaultMinSize(minHeight = 52.dp)
            .padding(horizontal = ROW_PADDING, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(ROW_GAP))
        } else if (glyph != null) {
            if (tile != null) IconTile(glyph, tile) else EvoIcon(glyph, null, tint = glyphTint, size = iconSize)
            Spacer(Modifier.width(ROW_GAP))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = Evo.type.body, color = titleColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) {
                Text(subtitle, style = Evo.type.caption, color = Evo.colors.textMuted, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        }
        if (value != null) {
            Spacer(Modifier.width(12.dp))
            Text(value, style = Evo.type.body, color = Evo.colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
        // EVO2-28: rows that open a page carry no trailing chevron; the whole
        // row is the affordance (pressed feedback + semantics stay).
    }
}

/** One option of several: a tick stands at the end of the chosen row. */
@Composable
fun CheckRow(
    title: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    enabled: Boolean = true,
    glyph: Glyph? = null,
    actions: @Composable (RowScope.() -> Unit)? = null,
) {
    ListRow(
        title,
        modifier.semantics {
            this.selected = selected
            role = Role.RadioButton
        },
        subtitle = subtitle,
        value = value,
        glyph = glyph,
        enabled = enabled,
        onClick = onSelect,
        trailing = {
            actions?.invoke(this)
            Box(Modifier.size(22.dp)) { if (selected) EvoIcon(Glyphs.Check, null, tint = Evo.colors.accent, size = 21.dp) }
        },
    )
}

/** A row that shows the current choice and opens a menu with the others. */
@Composable
fun <T> MenuRow(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier.cell()) {
        ListRow(
            title, value = label(selected), onClick = { open = true },
            trailing = { EvoIcon(Glyphs.UpDown, null, tint = Evo.colors.textMuted, size = 16.dp) },
        )
        Box(Modifier.align(Alignment.BottomEnd)) {
            OptionMenu(open, { open = false }) {
                options.forEach { option ->
                    OptionItem(label(option), { open = false; onSelect(option) }, checked = option == selected)
                }
            }
        }
    }
}

/** A small floating menu next to what opened it. */
@Composable
fun OptionMenu(open: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = Evo.colors
    DropdownMenu(
        expanded = open,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Evo.glass.corner(26.dp)),
        containerColor = if (colors.isDark) colors.surfaceRaised else colors.surface,
        tonalElevation = 0.dp,
        shadowElevation = 14.dp,
        border = if (colors.isDark) BorderStroke(0.7.dp, Color.White.copy(alpha = 0.12f)) else null,
        modifier = Modifier.widthIn(min = 220.dp, max = 300.dp),
        content = content,
    )
}

/** One line of an [OptionMenu]; [checked] keeps room for a tick in front. */
@Composable
fun OptionItem(text: String, onClick: () -> Unit, checked: Boolean? = null, glyph: Glyph? = null, danger: Boolean = false, enabled: Boolean = true) {
    val color = if (danger) Evo.colors.danger else Evo.colors.text
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (checked != null) selected = checked }
            .alpha(if (enabled) 1f else 0.4f)
            .defaultMinSize(minHeight = 46.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (checked != null || glyph != null) {
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                if (glyph != null) EvoIcon(glyph, null, tint = color, size = 20.dp)
                else if (checked == true) EvoIcon(Glyphs.Check, null, tint = color, size = 18.dp)
            }
            Spacer(Modifier.width(12.dp))
        }
        Text(text, style = Evo.type.body, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The shared liquid switch (EVO2-07): the thumb stretches as it travels,
 * squashes under the finger, and settles with a slight overshoot. It can be
 * dragged 1:1 across the track and commits at the midpoint; a tap toggles.
 * One Animatable drives the thumb (EVO4-07), so programmatic toggles, drag
 * releases and rapid re-toggles all continue from the current value and
 * velocity — no backward snap when a drag lets go. Reduced motion snaps
 * without stretch. Used by every switch in EVO.
 */
@Composable
fun EvoSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, enabled: Boolean = true, label: String? = null) {
    val motion = Evo.motion
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current
    var dragging by remember { mutableStateOf(false) }
    var dragPlace by remember { mutableFloatStateOf(if (checked) 1f else 0f) }
    val placeAnim = remember { Animatable(if (checked) 1f else 0f) }
    val animScope = rememberCoroutineScope()
    val switchSpec = if (motion.enabled) {
        spring<Float>(dampingRatio = 0.55f, stiffness = 420f, visibilityThreshold = 0.001f)
    } else {
        snap<Float>()
    }
    LaunchedEffect(checked) {
        if (!dragging) placeAnim.animateTo(if (checked) 1f else 0f, switchSpec)
    }
    val place = if (dragging) dragPlace else placeAnim.value
    val track by animateColorAsState(if (checked) EvoPalette.SWITCH_ON else Evo.colors.fill.copy(alpha = 0.3f), motion.effects(), label = "track")
    // Liquid deformation: stretch peaks mid-travel; a press squashes slightly.
    val travelling = motion.enabled && (dragging || place > 0.02f && place < 0.98f)
    val stretch = if (travelling) 1f + 0.38f * sin((place.coerceIn(0f, 1f) * PI).toFloat()) else 1f
    val pressSquash = if (pressed && enabled) 0.9f else 1f
    val thumbW = 38f * stretch * pressSquash
    Box(
        Modifier
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
            .then(
                if (onCheckedChange != null) {
                    Modifier.toggleable(
                        checked, interaction, indication = null,
                        enabled = enabled, role = Role.Switch, onValueChange = { value ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCheckedChange(value)
                        },
                    )
                } else Modifier,
            )
            .then(
                if (onCheckedChange != null && enabled) {
                    Modifier.pointerInput(checked) {
                        val velocityTracker = VelocityTracker()
                        detectHorizontalDragGestures(
                            onDragStart = {
                                dragging = true
                                // Grab the thumb where it actually is — even
                                // mid-flight from a rapid toggle.
                                dragPlace = placeAnim.value.coerceIn(0f, 1f)
                                velocityTracker.resetTracking()
                            },
                            onHorizontalDrag = { change, amount ->
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val trackPx = size.width.toFloat().coerceAtLeast(1f)
                                val next = (dragPlace + amount / trackPx * 1.6f).coerceIn(0f, 1f)
                                dragPlace = next
                            },
                            onDragEnd = {
                                val target = dragPlace > 0.5f
                                val releaseVelocity = velocityTracker.calculateVelocity().x /
                                    size.width.toFloat().coerceAtLeast(1f) * 1.6f
                                dragging = false
                                if (target != checked) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCheckedChange(target)
                                }
                                // Continue from the released position with the
                                // finger's velocity — the thumb never jumps
                                // backwards to where its own clock was.
                                animScope.launch {
                                    placeAnim.snapTo(dragPlace)
                                    placeAnim.animateTo(
                                        if (target) 1f else 0f, switchSpec,
                                        initialVelocity = releaseVelocity,
                                    )
                                }
                                dragPlace = if (target) 1f else 0f
                            },
                            onDragCancel = {
                                dragging = false
                                animScope.launch {
                                    placeAnim.snapTo(dragPlace)
                                    placeAnim.animateTo(if (checked) 1f else 0f, switchSpec)
                                }
                                dragPlace = if (checked) 1f else 0f
                            },
                        )
                    }
                } else Modifier,
            )
            .minimumInteractiveComponentSize()
            .size(62.dp, 28.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(track),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset {
                    val travel = (58f - thumbW).coerceAtLeast(0f)
                    IntOffset(((2f + place.coerceIn(0f, 1f) * travel).dp.toPx()).roundToInt(), 0)
                }
                .graphicsLayer {
                    // Travelling thins the thumb; pressing fattens it (the
                    // width squashes) — volume reads as liquid either way.
                    val travellingScale = if (travelling) 1f - 0.1f * abs(place - 0.5f) * 2f else 1f
                    scaleY = travellingScale * if (pressed && enabled) 1.08f else 1f
                }
                .shadow(2.dp, CircleShape)
                .size(thumbW.dp, 24.dp)
                .background(Color.White, CircleShape),
        )
    }
}

/**
 * A slider with the restored thin-track geometry (Batch 3): one 6dp track,
 * accent only to the current fraction, and a compact 36x24 thumb. The thumb
 * alone carries liquid glass (translucent bubble, specular highlight,
 * tinted lower refraction) unless the material is solid (High Contrast /
 * Lite Mode), where it falls back to a solid pill. It stretches along
 * travel, squashes under the finger and springs back on release; reduced
 * motion removes the deformation. Dragging tracks the finger 1:1 (with
 * optional steps); tapping jumps. Semantics expose value/range and
 * Increase/Decrease actions.
 */
@Composable
fun EvoSlider(value: Float, onValueChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, label: String, steps: Int = 0, onFinished: (() -> Unit)? = null) {
    val accent = Evo.colors.accent
    val restTrack = Evo.colors.fill
    val glass = Evo.glass
    // High Contrast / Lite (and a fully opaque glass style) force a solid
    // thumb; translucent liquid glass only where the material is glassy.
    val solidThumb = glass.fill >= 0.999f
    val motion = Evo.motion
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val min = range.start
    val max = range.endInclusive
    fun fractionOf(v: Float): Float = if (max > min) ((v - min) / (max - min)).coerceIn(0f, 1f) else 0f
    fun snap(v: Float): Float {
        if (steps <= 0) return v.coerceIn(min, max)
        val stepSize = (max - min) / (steps + 1)
        return (min + ((v - min) / stepSize).roundToInt() * stepSize).coerceIn(min, max)
    }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(fractionOf(value)) }
    var lastEmitted by remember { mutableFloatStateOf(value) }
    LaunchedEffect(value) { if (!dragging) dragFraction = fractionOf(value) }
    val shown = if (dragging) dragFraction else fractionOf(value)
    val stretch by animateFloatAsState(
        if (dragging && motion.enabled) 1.32f else 1f,
        if (motion.enabled) spring(dampingRatio = 0.55f, stiffness = 420f) else snap(),
        label = "sliderThumb",
    )
    fun emit(fraction: Float) {
        val next = snap(min + fraction.coerceIn(0f, 1f) * (max - min))
        if (next != lastEmitted) {
            if (steps > 0) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            lastEmitted = next
            onValueChange(next)
        } else if (!dragging) {
            onValueChange(next)
        }
    }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(36.dp)
            .semantics {
                contentDescription = label
                customActions = listOf(
                    CustomAccessibilityAction("Increase") {
                        val step = if (steps > 0) (max - min) / (steps + 1) else (max - min) / 20f
                        onValueChange(snap(value + step)); onFinished?.invoke(); true
                    },
                    CustomAccessibilityAction("Decrease") {
                        val step = if (steps > 0) (max - min) / (steps + 1) else (max - min) / 20f
                        onValueChange(snap(value - step)); onFinished?.invoke(); true
                    },
                )
            }
            .pointerInput(range, steps) {
                detectTapGestures { offset ->
                    emit(offset.x / size.width.toFloat())
                    onFinished?.invoke()
                }
            }
            .pointerInput(range, steps, onFinished) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        dragFraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        emit(dragFraction)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        emit(dragFraction)
                    },
                    onDragEnd = {
                        dragging = false
                        onFinished?.invoke()
                    },
                    onDragCancel = { dragging = false },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        // Restored thin-track geometry (pre-Batch-2): one 6dp track line —
        // rest colour full width, accent only to the current fraction.
        // No capsule progress pill.
        Canvas(Modifier.fillMaxWidth().height(6.dp).align(Alignment.Center)) {
            val round = CornerRadius(size.height / 2)
            drawRoundRect(restTrack, cornerRadius = round)
            if (shown > 0f) {
                val end = size.width * shown
                val start = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - end
                drawRoundRect(accent, Offset(start, 0f), Size(end, size.height), round)
            }
        }
        // Liquid-glass thumb (the track stays thin; only the thumb is
        // glass): a translucent bubble with a top specular highlight and a
        // faint tinted lower refraction, stretching along travel and
        // squashing across it, springing back on release. In High
        // Contrast / Lite it falls back to the old solid white pill.
        val thumbWidth = (36f * stretch).dp
        val thumbHeight = (24f * (1f - (stretch - 1f) * 0.55f).coerceIn(0.78f, 1f)).dp
        val travelPx = with(density) { (maxWidth - thumbWidth).toPx() }
        Box(
            Modifier
                .offset { IntOffset((shown * travelPx).roundToInt(), 0) }
                .shadow(3.dp, CircleShape)
                .size(thumbWidth, thumbHeight)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        if (solidThumb) listOf(Color.White, Color.White)
                        else listOf(Color.White.copy(alpha = 0.78f), Color.White.copy(alpha = 0.42f)),
                    ),
                )
                .border(
                    1.dp,
                    if (solidThumb) Evo.colors.separator.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.65f),
                    CircleShape,
                ),
        ) {
            if (!solidThumb) {
                // Specular highlight along the top of the bubble.
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.75f)),
                )
                // Faint tinted refraction gathering at the lower edge.
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(glass.tint.copy(alpha = 0.16f + glass.tintAlpha * 0.35f)),
                )
            }
        }
    }
}

/** A capsule to filter or pick with: filled with the accent while selected. */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, glyph: Glyph? = null) {
    val colors = Evo.colors
    val content = if (selected) colors.onAccent else colors.text
    Row(
        modifier
            .clip(CircleShape)
            .background(if (selected) colors.accent else colors.fill)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics {
                role = Role.Tab
                this.selected = selected
            }
            .defaultMinSize(minHeight = 36.dp)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) {
            EvoIcon(glyph, null, tint = content, size = 16.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = Evo.type.label, color = content, maxLines = 1)
    }
}

/**
 * A few choices of equal weight in one capsule, with a pane that slides under the chosen one.
 * Give each option a [glyphs] entry to show symbols instead of words; the words are then spoken.
 */
@Composable
fun <T> SegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    glyphs: List<Glyph>? = null,
    height: Dp = 36.dp,
    track: Color = Evo.colors.fill,
    pane: Color = if (Evo.colors.isDark) Color(0xFF636366) else Color.White,
) {
    val colors = Evo.colors
    val index = options.indexOfFirst { it.first == selected }
    val place by animateFloatAsState(index.coerceAtLeast(0).toFloat(), Evo.motion.spatial(0.001f), label = "segment")
    Row(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(track)
            .drawBehind {
                if (index < 0) return@drawBehind
                val inset = 2.dp.toPx()
                val width = size.width / options.size
                val left = place * width
                val x = if (layoutDirection == LayoutDirection.Ltr) left else size.width - left - width
                drawRoundRect(
                    pane, Offset(x + inset, inset), Size(width - inset * 2, size.height - inset * 2),
                    CornerRadius(size.height / 2),
                )
            }
            .selectableGroup(),
    ) {
        options.forEachIndexed { i, (option, name) ->
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .selectable(i == index, role = Role.Tab, onClick = { onSelect(option) })
                    .then(if (glyphs != null) Modifier.semantics { contentDescription = name } else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                if (glyphs != null) {
                    EvoIcon(glyphs[i], null, tint = if (i == index) colors.text else colors.textMuted, size = 19.dp)
                } else {
                    Text(
                        name, style = Evo.type.label.copy(fontSize = 14.sp, fontWeight = if (i == index) FontWeight.SemiBold else FontWeight.Medium),
                        color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun EvoTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    glyph: Glyph? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    focusRequester: FocusRequester? = null,
    /** Without a field of its own, to sit in a card as one of its rows. */
    plain: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = singleLine,
        textStyle = Evo.type.body.copy(color = Evo.colors.text),
        cursorBrush = SolidColor(Evo.colors.accent),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        modifier = modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .semantics { contentDescription = placeholder },
        decorationBox = { inner ->
            Row(
                Modifier
                    .then(
                        if (plain) Modifier else Modifier.clip(RoundedCornerShape(Evo.glass.corner(if (singleLine) 24.dp else 18.dp))).background(Evo.colors.fill),
                    )
                    .defaultMinSize(minHeight = if (plain) 52.dp else 46.dp)
                    .padding(horizontal = if (plain) ROW_PADDING else 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (glyph != null) {
                    EvoIcon(glyph, null, tint = Evo.colors.textMuted, size = 18.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(placeholder, style = Evo.type.body, color = Evo.colors.textMuted, maxLines = 1)
                    inner()
                }
                trailing?.invoke()
            }
        },
    )
}

/** A round glass-like button that floats in a title bar. */
@Composable
fun BarButton(glyph: Glyph, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Evo.colors.text) {
    EvoIconButton(glyph, description, onClick, modifier.barPiece(), tint = tint)
}

/** The raised capsule behind the buttons of a title bar. */
@Composable
private fun Modifier.barPiece(): Modifier {
    val colors = Evo.colors
    return shadow(if (colors.isDark) 0.dp else 5.dp, CircleShape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f))
        .background(if (colors.isDark) colors.surfaceRaised else colors.surface, CircleShape)
        .border(0.7.dp, if (colors.isDark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.05f), CircleShape)
}

/** How far the large title of a screen has been scrolled away. */
@Stable
private class TitleState {
    var height by mutableFloatStateOf(0f)
    var hidden by mutableFloatStateOf(0f)
    val fraction: Float get() = if (height > 0f) (hidden / height).coerceIn(0f, 1f) else 0f

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
            if (available.y < 0f) move(available.y) else Offset.Zero

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (available.y > 0f) move(available.y) else Offset.Zero

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            if (fraction > 0f && fraction < 1f) animate(hidden, if (fraction > 0.5f) height else 0f) { value, _ -> hidden = value }
            return Velocity.Zero
        }
    }

    private fun move(delta: Float): Offset {
        val before = hidden
        hidden = (before - delta).coerceIn(0f, height)
        return Offset(0f, before - hidden)
    }
}

/**
 * A full screen whose title is one element that morphs (EVO2-24): expanded
 * it sits centred and large below the bar; scrolling shrinks it in place
 * into the centred toolbar title, and scrolling back reverses it. The same
 * [TitleState] nested-scroll connection drives both directions, with a
 * snap on release; reduced motion switches at the midpoint instead.
 */
@Composable
fun ScreenScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable (RowScope.() -> Unit)? = null,
    /** Extra buttons beside Back, at the start of the header (e.g. a search toggle). */
    leadingActions: @Composable (RowScope.() -> Unit)? = null,
    /**
     * Replaces the centred title while non-null (Settings search expands its
     * field here, in the header itself, instead of opening a body field).
     */
    headerContent: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = remember { TitleState() }
    val density = LocalDensity.current
    SideEffect { if (state.height == 0f) state.height = with(density) { 44.dp.toPx() } }
    val motion = Evo.motion
    val rawFraction = state.fraction
    val fraction = if (motion.enabled) rawFraction else if (rawFraction > 0.5f) 1f else 0f
    val separator = Evo.colors.separator
    val expandedFont = Evo.type.display.fontSize
    val compactFont = Evo.type.headline.fontSize
    val titleFont = (expandedFont.value * (1f - fraction) + compactFont.value * fraction).sp
    Column(modifier.fillMaxSize().background(Evo.colors.background).statusBarsPadding().nestedScroll(state.connection)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height((104.dp * (1f - fraction) + 56.dp * fraction))
                .clipToBounds()
                .drawBehind { drawRect(separator.copy(alpha = separator.alpha * fraction), Offset(0f, size.height - 0.7.dp.toPx()), Size(size.width, 0.7.dp.toPx())) },
        ) {
            if (headerContent != null) {
                Box(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 8.dp)) {
                    headerContent()
                }
            } else {
                // The one title: centred, morphing size and staff position with
                // scroll. Expanded it may take two lines at a modest inset so
                // long page names ("Gestures and navigation") are never cut to
                // "Gestures and na…"; compact it returns to the single-line
                // toolbar title between Back and the actions.
                Text(
                    title,
                    style = Evo.type.display.copy(
                        fontSize = titleFont,
                        lineHeight = (titleFont.value * 1.08f).sp,
                    ),
                    color = Evo.colors.text,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = (20.dp * (1f - fraction)))
                        .padding(horizontal = 24.dp + (96.dp - 24.dp) * fraction)
                        .semantics { heading() },
                    maxLines = if (fraction < 0.5f) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(Modifier.align(Alignment.TopStart).padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                BarButton(Glyphs.Back, "Back", onBack)
                if (leadingActions != null) leadingActions()
            }
            if (actions != null) {
                Row(
                    Modifier.align(Alignment.TopEnd).padding(top = 2.dp).barPiece().defaultMinSize(minHeight = 44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
        }
        content()
    }
}

@Composable
fun EmptyState(glyph: Glyph, title: String, message: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        EvoIcon(glyph, null, tint = Evo.colors.textMuted.copy(alpha = 0.7f), size = 48.dp)
        Spacer(Modifier.height(14.dp))
        Text(title, style = Evo.type.title, color = Evo.colors.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(message, style = Evo.type.label.copy(fontWeight = FontWeight.Normal), color = Evo.colors.textMuted, textAlign = TextAlign.Center)
    }
}

/** An alert: a rounded card in the middle of the screen with its buttons side by side. */
@Composable
fun EvoDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String?,
    onConfirm: () -> Unit = {},
    dismissText: String? = "Cancel",
    danger: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Evo.colors
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        ScaledDensity {
            Column(
                Modifier
                    .padding(horizontal = 28.dp, vertical = 24.dp)
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Evo.glass.corner(34.dp)))
                    .background(if (colors.isDark) colors.surfaceRaised else colors.surface)
                    .semantics { paneTitle = title }
                    .padding(16.dp),
            ) {
                Text(
                    title, style = Evo.type.headline, color = colors.text,
                    modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 6.dp).semantics { heading() },
                )
                Spacer(Modifier.height(8.dp))
                Column(Modifier.weight(1f, fill = false).padding(horizontal = 8.dp)) {
                    CompositionLocalProvider(LocalContentColor provides colors.text, LocalTextStyle provides Evo.type.label.copy(fontWeight = FontWeight.Normal)) {
                        content()
                    }
                }
                if (dismissText != null || confirmText != null) {
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (dismissText != null) EvoButton(dismissText, onDismiss, Modifier.weight(1f))
                        if (confirmText != null) {
                            EvoButton(
                                confirmText, onConfirm, Modifier.weight(1f),
                                emphasis = if (danger) ButtonEmphasis.DANGER else ButtonEmphasis.PRIMARY,
                            )
                        }
                    }
                }
            }
        }
    }
}
