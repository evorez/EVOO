package `in`.evorez.browser.ui.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.Chip
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoPalette
import `in`.evorez.browser.design.EvoSlider
import `in`.evorez.browser.design.EvoSwitch
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.GroupedList
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.LocalGlass
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.design.backdropSource
import `in`.evorez.browser.design.cell
import `in`.evorez.browser.design.glassSamples
import `in`.evorez.browser.design.glassStyle
import `in`.evorez.browser.design.glassTintColor
import `in`.evorez.browser.design.rememberBackdrop
import `in`.evorez.browser.engine.SecurityLevel
import `in`.evorez.browser.model.AccentColor
import `in`.evorez.browser.model.AnimationIntensity
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.DoubleTapAction
import `in`.evorez.browser.model.GlassPreset
import `in`.evorez.browser.model.GlassRanges
import `in`.evorez.browser.model.GlassSettings
import `in`.evorez.browser.model.GlassTint
import `in`.evorez.browser.model.HandMode
import `in`.evorez.browser.model.HexColor
import `in`.evorez.browser.model.HomeBackdrop
import `in`.evorez.browser.model.HomeSection
import `in`.evorez.browser.model.IconStyle
import `in`.evorez.browser.model.LookPreset
import `in`.evorez.browser.model.MAX_TABS
import `in`.evorez.browser.model.MotionRanges
import `in`.evorez.browser.model.MotionSettings
import `in`.evorez.browser.model.PerformancePreset
import `in`.evorez.browser.model.PillAlignment
import `in`.evorez.browser.model.PillContent
import `in`.evorez.browser.model.PillPosition
import `in`.evorez.browser.model.TabOverviewStyle
import `in`.evorez.browser.model.TabBarPosition
import `in`.evorez.browser.model.TabBarSettings
import `in`.evorez.browser.model.ThemeId
import `in`.evorez.browser.model.AddressBarRanges
import `in`.evorez.browser.model.AddressBarSettings
import `in`.evorez.browser.model.AddressBarStyle
import `in`.evorez.browser.model.TypographyStyle
import `in`.evorez.browser.model.UiDensity
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.browser.AddressBand
import `in`.evorez.browser.ui.browser.EdgeBar
import `in`.evorez.browser.ui.browser.GlassAddressBar
import `in`.evorez.browser.ui.browser.FloatingTabBar
import `in`.evorez.browser.ui.browser.TabBarTab
import `in`.evorez.browser.ui.browser.AddressBarActions
import `in`.evorez.browser.ui.browser.AddressBarMover
import `in`.evorez.browser.ui.browser.AddressBarState
import `in`.evorez.browser.ui.browser.AddressBarSwipe
import `in`.evorez.browser.ui.browser.homeBackdrop
import `in`.evorez.browser.ui.browser.nearTop
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The tab bar's own card, apart from the addressBar above: it comes and goes without touching the address pill. */
@Composable
internal fun TabBarSection(settings: BrowserSettings, update: Update, preview: Preview) {
    var open by remember { mutableStateOf(false) }
    val tabBar = settings.tabBar
    fun set(change: TabBarSettings.() -> TabBarSettings) = update { it.withTabBar { b -> b.change() } }
    fun tabBarOf(change: TabBarSettings.(Int) -> TabBarSettings): BrowserSettings.(Int) -> BrowserSettings =
        { value -> withTabBar { it.change(value) } }

    CollapsibleHeader("Tab bar", open) { open = !open }
    if (open) {
    SwitchRow(
        "Show tab bar", tabBar.enabled, { on -> set { copy(enabled = on) } },
        subtitle = "The open tabs in their own glass pill, apart from the addressBar — any addressBar style keeps its address pill while this is on",
    )
    if (tabBar.enabled) {
        ChoiceRow("Tab bar position", TabBarPosition.entries, tabBar.position, { it.label() }) { chosen -> set { copy(position = chosen) } }
        LiveSlider("Tab bar height", tabBar.height, AddressBarRanges.height, ::dpText, preview, update, tabBarOf { copy(height = it) })
        Note("Hold the tab bar — by a tab, say — and drag to move it to any edge; it docks wherever you drop it. Tap a tab to switch to it, × to close it, + for a new tab.")
    }
    }
}

internal val previewActions = AddressBarActions(
    edit = {}, site = {}, reload = {}, stop = {}, back = {}, forward = {}, history = {}, tabs = {}, newTab = {}, toolbar = {},
    doubleTap = null,
    swipe = object : AddressBarSwipe {
        override fun onDrag(x: Float, y: Float) = Unit
        override fun onRelease(x: Float, y: Float, velocityX: Float, velocityY: Float) = Unit
        override fun onCancel() = Unit
    },
)

/** Colour and detail for the glass to blur and bend. */
@Composable
internal fun MockPage(modifier: Modifier) {
    Box(modifier.background(Brush.linearGradient(listOf(Color(0xFFFF8A5B), Color(0xFFD65DB1), Color(0xFF4D7CFE))))) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Liquid glass", style = Evo.type.display, color = Color.White)
            repeat(9) { line ->
                Box(
                    Modifier.fillMaxWidth(if (line % 3 == 2) 0.55f else 0.9f).height(8.dp).clip(CircleShape)
                        .background(if (line % 2 == 0) Color.White.copy(alpha = 0.85f) else Color(0xFF1B1F3B).copy(alpha = 0.7f)),
                )
            }
        }
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 28.dp).size(70.dp).clip(CircleShape).background(Color(0xFFFFD23F)))
    }
}

/** The themes as little screens, each in its own colours, with a mark under the chosen one. */
@Composable
internal fun ThemePicker(selected: ThemeId, accent: AccentColor, modifier: Modifier = Modifier, onSelect: (ThemeId) -> Unit) {
    val systemDark = isSystemInDarkTheme()
    Row(
        modifier.cell().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 14.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ThemeId.entries.forEach { theme ->
            val chosen = theme == selected
            Column(
                Modifier.width(92.dp).clip(RoundedCornerShape(18.dp)).selectable(chosen, role = Role.RadioButton) { onSelect(theme) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ThemeThumbnail(theme, accent, systemDark)
                Spacer(Modifier.height(8.dp))
                Text(theme.label(), style = Evo.type.caption, color = Evo.colors.text, maxLines = 1)
                Spacer(Modifier.height(8.dp))
                RadioMark(chosen)
            }
        }
    }
}

/** Light, System, Dark in slider order, with their spoken names. */
private val THEME_STOPS = listOf(
    ThemeId.LIGHT to "Light",
    ThemeId.SYSTEM to "System",
    ThemeId.OBSIDIAN to "Dark",
)

private val THEME_THUMB = 44.dp

/** The glyph for a stop: sun, moon, or both for the one that follows the system. */
@Composable
private fun ThemeStopIcon(theme: ThemeId, tint: Color, size: androidx.compose.ui.unit.Dp) {
    when (theme) {
        ThemeId.LIGHT -> EvoIcon(Glyphs.Sun, null, tint = tint, size = size)
        ThemeId.OBSIDIAN -> EvoIcon(Glyphs.Moon, null, tint = tint, size = size)
        ThemeId.SYSTEM -> Box(Modifier.size(size)) {
            EvoIcon(Glyphs.Moon, null, tint = tint, size = size * 0.72f, modifier = Modifier.align(Alignment.BottomStart))
            EvoIcon(Glyphs.Sun, null, tint = tint, size = size * 0.5f, modifier = Modifier.align(Alignment.TopEnd))
        }
    }
}

/**
 * The theme as a three-stop slider (EVO-10). While the finger is down the
 * thumb is set directly from the pointer on every event — no spring, no lag;
 * the spring runs only when the finger lifts and the thumb settles onto the
 * nearest stop. The new theme (and with it webpage darkening) is committed
 * only on that confirmed settle, or on tapping a stop or its label. Cancelling
 * the gesture glides back to the current theme without committing. With
 * reduced motion the settle is immediate. Stops mirror in RTL, and the whole
 * control exposes slider semantics (position + one action per stop).
 */
@Composable
internal fun ThemeModeSlider(
    selected: ThemeId,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    onSelect: (ThemeId) -> Unit,
) {
    val colors = Evo.colors
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val selectedIndex = THEME_STOPS.indexOfFirst { it.first == selected }.coerceIn(0, THEME_STOPS.lastIndex)
    val thumb = remember { Animatable(selectedIndex / 2f) }
    var dragging by remember { mutableStateOf(false) }
    val commit by rememberUpdatedState(onSelect)

    // Arriving here with a different theme (reset, backup import) moves the thumb.
    LaunchedEffect(selectedIndex) {
        if (!dragging && abs(thumb.value - selectedIndex / 2f) > 0.001f) {
            if (reducedMotion) thumb.snapTo(selectedIndex / 2f)
            else thumb.animateTo(selectedIndex / 2f, spring(stiffness = 300f))
        }
    }

    fun settleTo(index: Int, commitSelection: Boolean) {
        val stop = index.coerceIn(0, THEME_STOPS.lastIndex)
        val target = stop / 2f
        scope.launch {
            if (reducedMotion) thumb.snapTo(target) else thumb.animateTo(target, spring(stiffness = 300f))
        }
        if (commitSelection) commit(THEME_STOPS[stop].first)
    }

    Column(
        modifier.cell().fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp).selectableGroup(),
    ) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().height(56.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = "Theme"
                    progressBarRangeInfo = ProgressBarRangeInfo(selectedIndex.toFloat(), 0f..THEME_STOPS.lastIndex.toFloat())
                    customActions = THEME_STOPS.map { (theme, label) ->
                        CustomAccessibilityAction(label) { commit(theme); true }
                    }
                }
                .pointerInput(selectedIndex, rtl, reducedMotion) {
                    val thumbPx = THEME_THUMB.toPx()
                    fun fractionAt(posX: Float): Float {
                        val usable = (size.width - thumbPx).coerceAtLeast(1f)
                        val raw = ((posX - thumbPx / 2) / usable).coerceIn(0f, 1f)
                        return if (rtl) 1f - raw else raw
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startFraction = thumb.value
                        thumb.stop()
                        var isDragging = false
                        var cancelled = false
                        var upX = down.position.x
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null) {
                                cancelled = true
                                break
                            }
                            upX = change.position.x
                            if (!change.pressed) break
                            if (!isDragging && abs(change.position.x - down.position.x) > viewConfiguration.touchSlop) {
                                isDragging = true
                                dragging = true
                            }
                            if (isDragging) {
                                change.consume()
                                val usable = (size.width - thumbPx).coerceAtLeast(1f)
                                val delta = (change.position.x - down.position.x) / usable * if (rtl) -1f else 1f
                                thumb.snapTo((startFraction + delta).coerceIn(0f, 1f))
                            }
                        }
                        dragging = false
                        when {
                            cancelled -> settleTo(selectedIndex, commitSelection = false)
                            isDragging -> {
                                val nearest = (thumb.value * THEME_STOPS.lastIndex).roundToInt()
                                settleTo(nearest, commitSelection = nearest != selectedIndex)
                            }
                            else -> {
                                // A tap on the track chooses the nearest stop.
                                val nearest = (fractionAt(upX) * THEME_STOPS.lastIndex).roundToInt()
                                settleTo(nearest, commitSelection = nearest != selectedIndex)
                            }
                        }
                    }
                },
        ) {
            val usable = maxWidth - THEME_THUMB
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).background(colors.fill))
            THEME_STOPS.forEachIndexed { index, _ ->
                val centre = THEME_THUMB / 2 + usable * (index / 2f)
                Box(
                    Modifier.offset(x = centre - 3.dp, y = 25.dp).size(6.dp).clip(CircleShape)
                        .background(if (index == selectedIndex) colors.accent else colors.textMuted.copy(alpha = 0.45f)),
                )
            }
            val fraction = thumb.value
            val nearestIndex = (fraction * THEME_STOPS.lastIndex).roundToInt().coerceIn(0, THEME_STOPS.lastIndex)
            val centre = THEME_THUMB / 2 + usable * (if (rtl) 1f - fraction else fraction)
            Box(
                Modifier.offset(x = centre - THEME_THUMB / 2, y = 6.dp).size(THEME_THUMB).clip(CircleShape)
                    .background(colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                ThemeStopIcon(THEME_STOPS[nearestIndex].first, colors.onAccent, 22.dp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            THEME_STOPS.forEachIndexed { index, (theme, label) ->
                val chosen = index == selectedIndex
                Box(
                    Modifier.weight(1f).heightIn(min = 44.dp)
                        .selectable(chosen, role = Role.RadioButton) {
                            settleTo(index, commitSelection = index != selectedIndex)
                        }
                        .semantics { this.selected = chosen }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = Evo.type.label,
                        color = if (chosen) colors.text else colors.textMuted,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** A filled circle with a tick, or an empty ring. */
@Composable
internal fun RadioMark(chosen: Boolean) {
    Box(
        Modifier.size(22.dp).clip(CircleShape)
            .then(if (chosen) Modifier.background(Evo.colors.accent) else Modifier.border(1.5.dp, Evo.colors.textMuted.copy(alpha = 0.5f), CircleShape)),
        contentAlignment = Alignment.Center,
    ) {
        if (chosen) EvoIcon(Glyphs.Check, null, tint = Evo.colors.onAccent, size = 14.dp)
    }
}

@Composable
internal fun ThemeThumbnail(theme: ThemeId, accent: AccentColor, systemDark: Boolean) {
    // The themes that follow the system show both of their sides.
    val follows = theme == ThemeId.SYSTEM
    val first = EvoPalette.colors(theme, accent, systemDark = if (follows) false else systemDark, highContrast = false)
    val second = if (follows) EvoPalette.colors(theme, accent, systemDark = true, highContrast = false) else first
    val outline = Evo.colors.outline
    Canvas(Modifier.size(58.dp, 112.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, outline, RoundedCornerShape(12.dp))) {
        for ((colors, left, right) in listOf(Triple(first, 0f, size.width / 2), Triple(second, size.width / 2, size.width))) {
            clipRect(left = left, right = right) {
                drawRect(colors.background)
                val gap = 6.dp.toPx()
                val round = CornerRadius(5.dp.toPx())
                drawRoundRect(colors.text, Offset(gap, 12.dp.toPx()), Size(size.width * 0.44f, 5.dp.toPx()), CornerRadius(3.dp.toPx()))
                drawRoundRect(colors.surface, Offset(gap, 24.dp.toPx()), Size(size.width - gap * 2, 26.dp.toPx()), round)
                drawRoundRect(colors.surface, Offset(gap, 55.dp.toPx()), Size(size.width - gap * 2, 26.dp.toPx()), round)
                drawRoundRect(colors.accent, Offset(gap * 2, 31.dp.toPx()), Size(12.dp.toPx(), 12.dp.toPx()), CornerRadius(3.5.dp.toPx()))
                drawRoundRect(colors.accent.copy(alpha = 0.5f), Offset(gap * 2, 62.dp.toPx()), Size(12.dp.toPx(), 12.dp.toPx()), CornerRadius(3.5.dp.toPx()))
                drawRoundRect(colors.surfaceRaised, Offset(gap * 1.5f, size.height - 20.dp.toPx()), Size(size.width - gap * 3, 13.dp.toPx()), CornerRadius(7.dp.toPx()))
            }
        }
    }
}

/** The start page's own backgrounds, as swatches. */
@Composable
internal fun BackdropPicker(selected: HomeBackdrop, photo: Boolean, onSelect: (HomeBackdrop) -> Unit) {
    Row(
        Modifier.cell().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        HomeBackdrop.entries.forEach { backdrop ->
            val chosen = !photo && backdrop == selected
            Column(
                Modifier.clip(RoundedCornerShape(16.dp)).selectable(chosen, role = Role.RadioButton) { onSelect(backdrop) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(64.dp, 100.dp).clip(RoundedCornerShape(16.dp)).homeBackdrop(backdrop, Evo.colors)
                        .border(if (chosen) 3.dp else 1.dp, if (chosen) Evo.colors.accent else Evo.colors.outline, RoundedCornerShape(16.dp)),
                )
                Spacer(Modifier.height(6.dp))
                Text(backdrop.label(), style = Evo.type.caption, color = if (chosen) Evo.colors.accent else Evo.colors.text)
            }
        }
    }
}

/** Only the pill styles can rest away from the edges. */
@Composable
internal fun PositionRow(look: AddressBarSettings, onSelect: (PillPosition) -> Unit) {
    // EVO-09: Top or Bottom only — free positioning is gone.
    val options = PillPosition.entries.filter { it != PillPosition.FREE }
    ChoiceRow("Position", options, look.position.takeIf { it in options } ?: PillPosition.BOTTOM, { it.label() }, onSelect)
}

@Composable
internal fun AccentRow(selected: AccentColor, custom: Long?, onSelect: (AccentColor) -> Unit, onCustom: (Long) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    if (choosing) AccentDialog(custom, onDismiss = { choosing = false }, onSelect = onCustom)
    Row(Modifier.cell().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AccentColor.entries.forEach { accent ->
            val color = EvoPalette.accent(accent, Evo.colors.isDark)
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .border(2.dp, if (custom == null && accent == selected) Evo.colors.text else Color.Transparent, CircleShape)
                    .padding(5.dp).clip(CircleShape).background(color)
                    .clickable(role = Role.RadioButton) { onSelect(accent) }
                    .semantics {
                        contentDescription = accent.label()
                        this.selected = custom == null && accent == selected
                    },
            )
        }
        val rainbow = remember { Brush.sweepGradient((0..6).map { Color.hsv(it * 60f % 360f, 0.7f, 0.95f) }) }
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .border(2.dp, if (custom != null) Evo.colors.text else Color.Transparent, CircleShape)
                .padding(5.dp).clip(CircleShape)
                .then(if (custom != null) Modifier.background(Color(custom)) else Modifier.background(rainbow))
                .clickable(role = Role.RadioButton) { choosing = true }
                .semantics {
                    contentDescription = "Your own colour" + custom?.let { ", " + HexColor.format(it) }.orEmpty()
                    this.selected = custom != null
                },
        )
    }
}

/** Any accent: by hue and strength, or typed as a hex code. */
@Composable
internal fun AccentDialog(current: Long?, onDismiss: () -> Unit, onSelect: (Long) -> Unit) {
    val start = current ?: (EvoPalette.accent(AccentColor.SAPPHIRE, Evo.colors.isDark).toArgb().toLong() and 0xFFFFFFFFL)
    var text by remember { mutableStateOf(HexColor.format(start)) }
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(start.toInt(), it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var strength by remember { mutableFloatStateOf(hsv[1]) }
    var brightness by remember { mutableFloatStateOf(hsv[2]) }
    val chosen = HexColor.parse(text)

    fun mix() {
        text = HexColor.format(Color.hsv(hue, strength, brightness).toArgb().toLong() and 0xFFFFFFFFL)
    }
    EvoDialog(
        title = "Accent colour",
        onDismiss = onDismiss,
        confirmText = "Use",
        onConfirm = {
            if (chosen != null) {
                onSelect(chosen)
                onDismiss()
            }
        },
    ) {
        Box(
            Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(14.dp))
                .background(chosen?.let { Color(it) } ?: Evo.colors.outline),
        )
        Spacer(Modifier.height(10.dp))
        EvoTextField(
            text,
            { typed ->
                text = typed.take(7)
                HexColor.parse(text)?.let {
                    android.graphics.Color.colorToHSV(it.toInt(), hsv)
                    hue = hsv[0]
                    strength = hsv[1]
                    brightness = hsv[2]
                }
            },
            "#007AFF",
        )
        Spacer(Modifier.height(8.dp))
        EvoSlider(hue, { hue = it.coerceAtMost(359.9f); mix() }, 0f..360f, "Hue")
        EvoSlider(strength, { strength = it; mix() }, 0f..1f, "Strength")
        EvoSlider(brightness, { brightness = it; mix() }, 0f..1f, "Brightness")
        Text(
            if (chosen == null) "Enter a colour like #007AFF." else "Lightened or darkened where needed to stay readable.",
            style = Evo.type.caption, color = Evo.colors.textMuted,
        )
    }
}

private const val WALLPAPER_EDGE = 2400

/** Copies the picked image, scaled down, into app storage; returns its file name. */
internal fun storeWallpaper(context: Context, uri: Uri): String? = try {
    val bitmap = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val largest = maxOf(info.size.width, info.size.height)
            if (largest > WALLPAPER_EDGE) {
                decoder.setTargetSize(info.size.width * WALLPAPER_EDGE / largest, info.size.height * WALLPAPER_EDGE / largest)
            }
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > WALLPAPER_EDGE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }
    bitmap?.let {
        val name = "wallpaper-${System.currentTimeMillis()}.jpg"
        File(context.filesDir, name).outputStream().use { out -> it.compress(Bitmap.CompressFormat.JPEG, 90, out) }
        name
    }
} catch (e: IOException) {
    null
} catch (e: SecurityException) {
    null
}

@Composable
internal fun HomeSettings(settings: BrowserSettings, update: Update) {
    val scope = app
    val context = LocalContext.current

    fun removeWallpaper() {
        settings.wallpaperFile?.let { File(context.filesDir, it).delete() }
        update { it.copy(wallpaperFile = null) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val previous = settings.wallpaperFile
        scope.container.scope.launch {
            val name = withContext(Dispatchers.IO) { storeWallpaper(context.applicationContext, uri) }
            if (name == null) {
                scope.vm.message = UiMessage("Could not use that image")
                return@launch
            }
            previous?.let { File(context.filesDir, it).delete() }
            update { it.copy(wallpaperFile = name) }
        }
    }

    SectionHeader("Greeting")
    EvoTextField(
        settings.greeting, { value -> update { it.copy(greeting = value.take(60)) } }, "Time-of-day greeting",
        Modifier.cell(), plain = true,
    )

    SectionHeader("Background")
    BackdropPicker(settings.homeBackdrop, settings.wallpaperFile != null) { backdrop ->
        settings.wallpaperFile?.let { File(context.filesDir, it).delete() }
        update { it.copy(homeBackdrop = backdrop, wallpaperFile = null) }
    }
    ListRow("Choose a photo", titleColor = Evo.colors.accent, onClick = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    })
    if (settings.wallpaperFile != null) ListRow("Remove photo", titleColor = Evo.colors.danger, onClick = ::removeWallpaper)

    SectionHeader("Sections")
    val order = (settings.homeSections + HomeSection.entries).distinct()
    fun move(index: Int, by: Int) {
        val target = index + by
        if (target !in order.indices) return
        val changed = order.toMutableList().apply { add(target, removeAt(index)) }
        update { it.copy(homeSections = changed) }
    }
    order.forEachIndexed { index, section ->
        val visible = section !in settings.hiddenHomeSections
        ListRow(
            section.label(),
            onClick = { update { it.copy(hiddenHomeSections = if (visible) it.hiddenHomeSections + section else it.hiddenHomeSections - section) } },
            trailing = {
                EvoIconButton(Glyphs.Up, "Move ${section.label()} up", { move(index, -1) }, enabled = index > 0, iconSize = 16.dp)
                EvoIconButton(Glyphs.Down, "Move ${section.label()} down", { move(index, 1) }, enabled = index < order.lastIndex, iconSize = 16.dp)
                Spacer(Modifier.width(4.dp))
                EvoSwitch(visible, null, label = "Show ${section.label()}")
            },
        )
    }
    Note("What appears on a new tab, in order.")
}

@Composable
internal fun GestureSettings(settings: BrowserSettings, update: Update) {
    SectionHeader("Address bar gestures")
    SwitchRow("Swipe sideways to switch tabs", settings.swipeTabs, { on -> update { it.copy(swipeTabs = on) } })
    SwitchRow(
        "Swipe up for all tabs", settings.swipeUpOverview, { on -> update { it.copy(swipeUpOverview = on) } },
        subtitle = if (settings.addressBar.dragToExpand) "A long swipe; a short one opens the page panel" else null,
    )
    SwitchRow("Swipe down to hide the addressBar", settings.swipeDownCollapse, { on -> update { it.copy(swipeDownCollapse = on) } })
    ChoiceRow("Double tap", DoubleTapAction.entries, settings.doubleTapAction, { it.label() }) { action -> update { it.copy(doubleTapAction = action) } }
    if (settings.addressBar.position == PillPosition.TOP) Note("With the addressBar at the top, swipe the other way.")

    SectionHeader("Page gestures")
    SwitchRow("Pull down to refresh", settings.pullToRefresh, { on -> update { it.copy(pullToRefresh = on) } })
    SwitchRow(
        "Swipe from the edge to go back or forward", settings.edgeHistorySwipe, { on -> update { it.copy(edgeHistorySwipe = on) } },
        subtitle = "With gesture navigation, Android's own back gesture uses the screen edges",
    )

    SectionHeader("One-handed use")
    ChoiceRow("Place controls for", HandMode.entries, settings.handMode, { "${it.label()} hand" }) { mode -> update { it.copy(handMode = mode) } }

    SectionHeader("Tabs")
    SwitchRow("Restore tabs when EVO opens", settings.restoreTabs, { on -> update { it.copy(restoreTabs = on) } })
    SwitchRow(
        "Open pop-ups and new windows in the background", settings.openLinksInBackground,
        { on -> update { it.copy(openLinksInBackground = on) } },
    )
    SliderRow("Tab limit", settings.maxTabs.coerceAtMost(MAX_TABS).toFloat(), 5f..MAX_TABS.toFloat(), { "${it.roundToInt()}" }) { value ->
        update { it.copy(maxTabs = value.roundToInt()) }
    }
    Note("Past the limit, the least recently used unpinned tabs move to Recently closed.")
    ChoiceRow("Free up tabs you haven't looked at for", IDLE_CHOICES, settings.suspendAfterMinutes, ::idleText) { minutes ->
        update { it.copy(suspendAfterMinutes = minutes) }
    }
    Note("Their pages leave memory and load again when you return. Pinned tabs and tabs playing something stay.")
}

private val IDLE_CHOICES = listOf(1, 5, 15, 30, 60, 0)

internal fun idleText(minutes: Int) = when (minutes) {
    0 -> "Never"
    60 -> "1 hour"
    else -> "$minutes min"
}
