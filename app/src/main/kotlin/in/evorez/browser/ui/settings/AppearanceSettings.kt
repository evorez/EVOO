package `in`.evorez.browser.ui.settings

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import `in`.evorez.browser.design.EvoSlider
import `in`.evorez.browser.design.settingsElasticScroll
import kotlin.math.roundToInt
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.Chip
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoPalette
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
import `in`.evorez.browser.model.FullscreenMode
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Appearance, with the addressBar previewed above the controls as they change. */
@Composable
internal fun AppearancePage(settings: BrowserSettings, update: Update) {
    // What a slider shows while it is dragged; saving replaces it.
    var draft by remember { mutableStateOf<BrowserSettings?>(null) }
    LaunchedEffect(settings) { draft = null }
    Column(Modifier.fillMaxSize()) {
        AddressBarPreview(draft ?: settings)
        Box(Modifier.weight(1f).settingsElasticScroll()) {
        GroupedList(
            Modifier.fillMaxSize().animateContentSize(Evo.motion.size()).verticalScroll(rememberSaveable(saver = ScrollState.Saver) { ScrollState(0) }).navigationBarsPadding(),
        ) {
            val preview: Preview = { change -> draft = change(settings) }
            ThemeSection(settings, update)
            LookSection(settings, update)
            GlassSection(settings, update, preview)
            BarsSection(settings, update, preview)
            MotionSection(settings, update, preview)
            OtherSections(settings, update)
            GroupBreak(32.dp)
        }
        }
    }
}

private typealias Change = BrowserSettings.() -> BrowserSettings
internal typealias Preview = (Change) -> Unit

private const val MAX_SAVED_LOOKS = 12

/** A slider that previews while dragged and saves when released. */
@Composable
internal fun LiveSlider(
    title: String,
    value: Int,
    range: IntRange,
    format: (Int) -> String,
    preview: Preview,
    update: Update,
    set: BrowserSettings.(Int) -> BrowserSettings,
) {
    var current by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(Modifier.cell().fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 11.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(title, style = Evo.type.body, color = Evo.colors.text, modifier = Modifier.weight(1f))
            Text(format(current.roundToInt()), style = Evo.type.body, color = Evo.colors.textMuted)
        }
        EvoSlider(
            current,
            {
                current = it
                val next = it.roundToInt()
                preview { set(next) }
            },
            range.first.toFloat()..range.last.toFloat(),
            title,
            onFinished = {
                val next = current.roundToInt()
                update { it.set(next) }
            },
        )
    }
}

private fun percentText(value: Int) = "$value%"

internal fun dpText(value: Int) = "$value dp"

@Composable
private fun LookSection(settings: BrowserSettings, update: Update) {
    var naming by remember { mutableStateOf(false) }
    SectionHeader("Glass style")
    Row(
        Modifier.cell().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GlassPreset.entries.forEach { preset ->
            Chip(preset.title, settings.glass == preset.glass, { update { it.withGlass { preset.glass } } })
        }
    }
    settings.userPresets.forEach { preset ->
        ListRow(
            preset.name,
            value = "Glass, address bar and motion",
            glyph = Glyphs.Layers,
            onClick = { update { it.withPreset(preset) } },
            trailing = {
                EvoIconButton(Glyphs.Trash, "Delete ${preset.name}", {
                    update { s -> s.copy(userPresets = s.userPresets.filter { it.id != preset.id }) }
                }, iconSize = 18.dp)
            },
        )
    }
    ListRow("Save this look", titleColor = Evo.colors.accent, onClick = { naming = true })
    if (naming) {
        var name by remember { mutableStateOf("") }
        EvoDialog(
            title = "Save look",
            onDismiss = { naming = false },
            confirmText = "Save",
            onConfirm = {
                val title = name.trim().ifEmpty { "My look" }.take(40)
                update {
                    val saved = LookPreset(UUID.randomUUID().toString(), title, it.glass, it.addressBar, it.motion)
                    it.copy(userPresets = (it.userPresets + saved).takeLast(MAX_SAVED_LOOKS))
                }
                naming = false
            },
        ) {
            EvoTextField(name, { name = it }, "Name")
        }
    }
}

@Composable
private fun ThemeSection(settings: BrowserSettings, update: Update) {
    SectionHeader("Theme")
    val systemDark = isSystemInDarkTheme()
    ThemeModeSlider(settings.theme, reducedMotion = settings.animationIntensity == AnimationIntensity.NONE) { theme ->
        val dark = when (theme) {
            ThemeId.OBSIDIAN -> true
            ThemeId.LIGHT -> false
            ThemeId.SYSTEM -> systemDark
        }
        update { it.copy(theme = theme, websiteDarkMode = dark) }
    }
    AccentRow(
        settings.accent, settings.customAccent,
        onSelect = { accent -> update { it.copy(accent = accent, customAccent = null) } },
        onCustom = { color -> update { it.copy(customAccent = color) } },
    )
    ListRow("Interface size", value = settings.density.label())
    Column(Modifier.cell().padding(horizontal = 16.dp, vertical = 8.dp)) {
        EvoSlider(
            value = settings.density.ordinal.toFloat(),
            onValueChange = { fraction ->
                val next = UiDensity.entries[fraction.roundToInt().coerceIn(0, UiDensity.entries.lastIndex)]
                if (next != settings.density) update { it.copy(density = next) }
            },
            range = 0f..UiDensity.entries.lastIndex.toFloat(),
            label = "Interface size",
            steps = UiDensity.entries.size - 2,
        )
        Row(Modifier.fillMaxWidth()) {
            UiDensity.entries.forEachIndexed { index, density ->
                if (index > 0) Spacer(Modifier.weight(1f))
                Text(density.label(), style = Evo.type.caption, color = Evo.colors.textMuted)
            }
        }
    }
    SwitchRow("High contrast", settings.highContrast, { on -> update { it.copy(highContrast = on) } })
    SwitchRow(
        "Lite Mode", settings.liteMode, { on -> update { it.copy(liteMode = on) } },
        subtitle = "Opaque surfaces, no blur or processing \u2014 independent of High contrast",
    )
    // How web pages themselves are darkened belongs with the theme, not with page sizing.
    val darkening = app.container.engine.capabilities.algorithmicDarkening
    // Page darkening follows the theme by default (picking a theme above
    // resyncs it); flipping this alone overrides pages only and must not
    // yank the chrome theme along with it (EVO-08).
    SwitchRow(
        "Darken light websites", settings.websiteDarkMode && darkening, { on -> update { it.copy(websiteDarkMode = on) } },
        subtitle = if (darkening) null else "Not supported by this WebView version",
        enabled = darkening,
    )
}

/**
 * A section heading that is itself the tappable card (EVO2-27): closed, it
 * stands alone as one rounded card; open, it merges into the section's card
 * (via [cell]) and the rows fold away beneath it. No chevron — the card is
 * the affordance.
 */
@Composable
internal fun CollapsibleHeader(title: String, open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.cell()
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = title) { onToggle() }
            .padding(start = 20.dp, end = 20.dp, top = 15.dp, bottom = 15.dp)
            .semantics {
                heading()
                this.selected = open
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = Evo.type.title.copy(fontWeight = FontWeight.SemiBold), color = Evo.colors.text, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun GlassSection(settings: BrowserSettings, update: Update, preview: Preview) {
    var open by rememberSaveable { mutableStateOf(false) }
    val glass = settings.glass
    fun glassOf(change: GlassSettings.(Int) -> GlassSettings): BrowserSettings.(Int) -> BrowserSettings =
        { value -> withGlass { it.change(value) } }

    CollapsibleHeader("Glass", open) { open = !open }
    if (open) {
    Note(
        when {
            Build.VERSION.SDK_INT < 31 -> "Blur needs Android 12 and refraction Android 13; on this device glass is drawn with a tint."
            Build.VERSION.SDK_INT < 33 -> "Blur, saturation and tint work on this device. Refraction needs Android 13."
            else -> "Applies to the floating address bar, its panel, menus and messages."
        },
    )
    LiveSlider("Transparency", glass.transparency, GlassRanges.transparency, ::percentText, preview, update, glassOf { copy(transparency = it) })
    SwitchRow("Blur", glass.blur, { on -> update { it.withGlass { g -> g.copy(blur = on) } } })
    if (glass.blur) {
        LiveSlider("Blur radius", glass.blurRadius, GlassRanges.blurRadius, ::dpText, preview, update, glassOf { copy(blurRadius = it) })
    }
    TintRow(glass.tint) { tint -> update { it.withGlass { g -> g.copy(tint = tint) } } }
    LiveSlider("Tint strength", glass.tintStrength, GlassRanges.tintStrength, ::percentText, preview, update, glassOf { copy(tintStrength = it) })
    LiveSlider("Brightness", glass.brightness, GlassRanges.brightness, { if (it > 0) "+$it" else "$it" }, preview, update, glassOf { copy(brightness = it) })
    LiveSlider("Saturation", glass.saturation, GlassRanges.saturation, ::percentText, preview, update, glassOf { copy(saturation = it) })
    LiveSlider("Refraction", glass.refraction, GlassRanges.refraction, ::percentText, preview, update, glassOf { copy(refraction = it) })
    LiveSlider("Edge highlight", glass.edgeHighlight, GlassRanges.edgeHighlight, ::percentText, preview, update, glassOf { copy(edgeHighlight = it) })
    LiveSlider("Border width", glass.borderWidth, GlassRanges.borderWidth, { "%.1f dp".format(it / 10f) }, preview, update, glassOf { copy(borderWidth = it) })
    LiveSlider("Border opacity", glass.borderOpacity, GlassRanges.borderOpacity, ::percentText, preview, update, glassOf { copy(borderOpacity = it) })
    LiveSlider("Specular light", glass.specular, GlassRanges.specular, ::percentText, preview, update, glassOf { copy(specular = it) })
    LiveSlider("Shadow strength", glass.shadowStrength, GlassRanges.shadowStrength, ::percentText, preview, update, glassOf { copy(shadowStrength = it) })
    LiveSlider("Shadow softness", glass.shadowSize, GlassRanges.shadowSize, ::dpText, preview, update, glassOf { copy(shadowSize = it) })
    LiveSlider("Shadow drop", glass.shadowOffset, GlassRanges.shadowOffset, ::dpText, preview, update, glassOf { copy(shadowOffset = it) })
    LiveSlider("Roundness", glass.rounding, GlassRanges.rounding, ::percentText, preview, update, glassOf { copy(rounding = it) })
    SwitchRow("Adapt colour to the page", settings.adaptiveTint, { on -> update { it.copy(adaptiveTint = on) } })
    SwitchRow(
        "Apply to Settings", settings.applyGlassToSettings,
        { on -> update { it.copy(applyGlassToSettings = on) } },
        subtitle = "Use this glass on Settings cards, headers and controls",
    )
    ListRow("Reset glass", titleColor = Evo.colors.accent, onClick = { update { it.copy(savedGlass = GlassSettings()) } })
    }
}

@Composable
private fun TintRow(current: GlassTint, onSelect: (GlassTint) -> Unit) {
    Column(Modifier.cell().fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp)) {
        Text("Tint colour", style = Evo.type.body, color = Evo.colors.text)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassTint.entries.forEach { tint ->
                val color = glassTintColor(tint, Evo.colors.accent, Evo.colors.isDark)
                Box(
                    Modifier.size(36.dp).clip(CircleShape)
                        .border(2.dp, if (tint == current) Evo.colors.text else Color.Transparent, CircleShape)
                        .padding(4.dp).clip(CircleShape).background(color)
                        .border(1.dp, Evo.colors.outline, CircleShape)
                        .clickable(role = Role.RadioButton) { onSelect(tint) }
                        .semantics {
                            contentDescription = "Tint " + tint.label()
                            this.selected = tint == current
                        },
                )
            }
        }
    }
}

/** Subhead inside the unified bars card. */
@Composable
private fun BarsSubhead(title: String) {
    Row(Modifier.cell().fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)) {
        Text(title, style = Evo.type.overline, color = Evo.colors.textMuted)
    }
}

/**
 * Address bar, tab bar and tab rail in ONE card (EVO-16): they are one
 * family of chrome, so they share a single collapsible card with clean
 * subheads instead of three separate duplicate cards.
 */
@Composable
private fun BarsSection(settings: BrowserSettings, update: Update, preview: Preview) {
    var open by rememberSaveable { mutableStateOf(false) }
    CollapsibleHeader("Address bar & tabs", open) { open = !open }
    if (open) {
        BarsSubhead("Address bar")
        AddressBarControls(settings, update, preview)
        BarsSubhead("Tab bar")
        TabBarControls(settings, update, preview)
        BarsSubhead("Tabs")
        ChoiceRow("Tab overview", TabOverviewStyle.entries, settings.tabOverviewStyle, { it.label() }) { style -> update { it.copy(tabOverviewStyle = style) } }
    }
}

@Composable
private fun AddressBarControls(settings: BrowserSettings, update: Update, preview: Preview) {
    val look = settings.addressBar
    fun set(change: AddressBarSettings.() -> AddressBarSettings) = update { it.withAddressBar { t -> t.change() } }
    fun addressBarOf(change: AddressBarSettings.(Int) -> AddressBarSettings): BrowserSettings.(Int) -> BrowserSettings =
        { value -> withAddressBar { it.change(value) } }
    val pill = look.style != AddressBarStyle.BAR

    ChoiceRow("Style", AddressBarStyle.entries, look.style, { it.label() }) { chosen -> set { copy(style = chosen) } }
    if (look.style != AddressBarStyle.SPLIT) {
        PositionRow(look) { chosen -> set { copy(position = chosen) } }
    }
    SwitchRow(
        "Bookmark star", look.showBookmarkStar, { on -> set { copy(showBookmarkStar = on) } },
    )
    SwitchRow("Page load time", look.showLoadTime, { on -> set { copy(showLoadTime = on) } })
    ChoiceRow("Buttons", PillContent.entries, look.content, { it.label() }) { chosen -> set { copy(content = chosen) } }
    LiveSlider("Height", look.height, AddressBarRanges.height, ::dpText, preview, update, addressBarOf { copy(height = it) })
    if (pill) {
        LiveSlider("Width", look.widthPercent, AddressBarRanges.widthPercent, ::percentText, preview, update, addressBarOf { copy(widthPercent = it) })
        if (look.widthPercent < 100) {
            ChoiceRow("Alignment", PillAlignment.entries, look.alignment, { it.label() }) { chosen -> set { copy(alignment = chosen) } }
        }
        LiveSlider("Side margin", look.sideMargin, AddressBarRanges.sideMargin, ::dpText, preview, update, addressBarOf { copy(sideMargin = it) })
        LiveSlider("Gap from the edge", look.edgeGap, AddressBarRanges.edgeGap, ::dpText, preview, update, addressBarOf { copy(edgeGap = it) })
    }
    LiveSlider("Icon size", look.iconSize, AddressBarRanges.iconSize, ::dpText, preview, update, addressBarOf { copy(iconSize = it) })
    LiveSlider("Button spacing", look.spacing, AddressBarRanges.spacing, ::dpText, preview, update, addressBarOf { copy(spacing = it) })

    SwitchRow("Collapse while scrolling", settings.collapseAddressBarOnScroll, { on -> update { it.copy(collapseAddressBarOnScroll = on) } })
    if (settings.collapseAddressBarOnScroll) {
        SwitchRow(
            "Hide completely while reading", look.hideWhenScrolling, { on -> set { copy(hideWhenScrolling = on) } },
        )
        SwitchRow("Show again on scrolling up", look.expandOnScrollUp, { on -> set { copy(expandOnScrollUp = on) } })
    }
    if (pill) {
        SwitchRow(
            "Float over page bars", look.floatOverPageBars, { on -> set { copy(floatOverPageBars = on) } },
        )
    }
    SwitchRow(
        "Page panel", look.dragToExpand, { on -> set { copy(dragToExpand = on) } },
    )
    ListRow("Reset address bar", titleColor = Evo.colors.accent, onClick = { update { it.copy(savedAddressBar = AddressBarSettings()) } })
}

@Composable
private fun MotionSection(settings: BrowserSettings, update: Update, preview: Preview) {
    var open by rememberSaveable { mutableStateOf(false) }
    val motion = settings.motion
    fun motionOf(change: MotionSettings.(Int) -> MotionSettings): BrowserSettings.(Int) -> BrowserSettings =
        { value -> withMotion { it.change(value) } }

    CollapsibleHeader("Motion", open) { open = !open }
    if (open) {
    ChoiceRow("Animation", AnimationIntensity.entries, settings.animationIntensity, { it.label() }) { value -> update { it.copy(animationIntensity = value) } }
    LiveSlider("Spring stiffness", motion.stiffness, MotionRanges.stiffness, { "$it" }, preview, update, motionOf { copy(stiffness = it) })
    LiveSlider("Spring damping", motion.damping, MotionRanges.damping, ::percentText, preview, update, motionOf { copy(damping = it) })
    LiveSlider("Gesture sensitivity", motion.gestureSensitivity, MotionRanges.gestureSensitivity, ::percentText, preview, update, motionOf { copy(gestureSensitivity = it) })
    SwitchRow("Haptic feedback", settings.haptics, { on -> update { it.copy(haptics = on) } })
    ListRow("Reset motion", titleColor = Evo.colors.accent, onClick = { update { it.copy(savedMotion = MotionSettings()) } })
    Note("Lower damping bounces more. Android's \"Remove animations\" setting is always respected.")
    }
}

@Composable
private fun OtherSections(settings: BrowserSettings, update: Update) {
    val scope = app
    SectionHeader("Type and icons")
    ChoiceRow(
        "Typography",
        listOf(TypographyStyle.MODERN, TypographyStyle.SYSTEM, TypographyStyle.EVO),
        when (settings.typography) {
            TypographyStyle.EDITORIAL -> TypographyStyle.EVO
            TypographyStyle.MONOSPACE -> TypographyStyle.SYSTEM
            else -> settings.typography
        },
        { if (it == TypographyStyle.EVO) "EVO" else it.label() },
    ) { style -> update { it.copy(typography = style) } }
    ChoiceRow("Icon weight", IconStyle.entries, settings.iconStyle, { it.label() }) { style -> update { it.copy(iconStyle = style) } }

    SectionHeader("Web pages")
    SliderRow("Text size", settings.textZoomPercent.toFloat(), 50f..200f, { "${(it / 10).roundToInt() * 10}%" }) { value ->
        update { it.copy(textZoomPercent = (value / 10).roundToInt() * 10) }
    }
    SwitchRow("Always allow zoom", settings.forceEnableZoom, { on -> update { it.copy(forceEnableZoom = on) } })
}

/** The addressBar over a busy page, drawn with the settings being edited. */
@Composable
internal fun AddressBarPreview(settings: BrowserSettings) {
    val colors = Evo.colors
    val glass = glassStyle(
        settings.glass,
        accent = colors.accent,
        dark = colors.isDark,
        canBlur = Build.VERSION.SDK_INT >= 31,
        highContrast = settings.highContrast,
        liteMode = settings.liteMode,
        batterySaver = settings.performance == PerformancePreset.BATTERY_SAVER,
        adaptiveTint = settings.adaptiveTint,
    )
    val backdrop = rememberBackdrop()
    val look = settings.addressBar
    val state = AddressBarState(
        label = "evorez.in", security = SecurityLevel.SECURE, loading = false, blocked = 7, blockingEnabled = true,
        tabCount = 3, private = false, canGoBack = true, canGoForward = false, onNewTabPage = false, handMode = settings.handMode,
        loadMillis = 480L.takeIf { settings.addressBar.showLoadTime }, bookmarked = true.takeIf { settings.addressBar.showBookmarkStar },
        tabBarTabs = listOf(
            TabBarTab("preview-github", "https://github.com", "GitHub", active = true),
            TabBarTab("preview-arena", "https://arena.ai", "Arena AI", active = false),
            TabBarTab("preview-example", "https://example.com", "Example", active = false),
        ),
    )
    val previewMover = remember { AddressBarMover() }
    CompositionLocalProvider(LocalGlass provides glass) {
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(196.dp)
                .clip(RoundedCornerShape(glass.corner(24.dp)))
                .clearAndSetSemantics { contentDescription = "Address bar preview" },
        ) {
            MockPage(Modifier.fillMaxSize().backdropSource(backdrop))
            val top = look.nearTop() && look.style != AddressBarStyle.SPLIT
            val edge = if (top) Alignment.TopCenter else Alignment.BottomCenter
            if (look.style == AddressBarStyle.BAR) {
                EdgeBar(state, previewActions, look, colors.surface, collapsed = false, onExpand = {}, modifier = Modifier.align(edge))
            } else {
                if (look.style == AddressBarStyle.SPLIT) {
                    AddressBand(state, previewActions, colors.surface, Modifier.align(Alignment.TopCenter))
                }
                GlassAddressBar(
                    state, previewActions, look, collapse = { 0f }, onExpand = {},
                    modifier = Modifier.align(edge).padding(vertical = look.edgeGap.dp),
                    backdrop = backdrop.takeIf { glassSamples() }, floating = true,
                )
            }
            // The tab bar previews alongside the addressBar, on its own edge.
            if (settings.tabBar.enabled) {
                FloatingTabBar(state, previewActions, settings.tabBar, previewMover, backdrop.takeIf { glassSamples() }, tint = null)
            }
        }
    }
}

