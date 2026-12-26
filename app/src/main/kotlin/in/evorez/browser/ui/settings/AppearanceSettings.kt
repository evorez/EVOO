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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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

/** Appearance, with the addressBar previewed above the controls as they change. */
@Composable
internal fun AppearancePage(settings: BrowserSettings, update: Update) {
    // What a slider shows while it is dragged; saving replaces it.
    var draft by remember { mutableStateOf<BrowserSettings?>(null) }
    LaunchedEffect(settings) { draft = null }
    Column(Modifier.fillMaxSize()) {
        AddressBarPreview(draft ?: settings)
        GroupedList(Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            val preview: Preview = { change -> draft = change(settings) }
            ThemeSection(settings, update)
            LookSection(settings, update)
            GlassSection(settings, update, preview)
            ToolbarSection(settings, update, preview)
            TabBarSection(settings, update, preview)
            MotionSection(settings, update, preview)
            OtherSections(settings, update)
            GroupBreak(32.dp)
        }
    }
}

private typealias Change = BrowserSettings.() -> BrowserSettings
private typealias Preview = (Change) -> Unit

private const val MAX_SAVED_LOOKS = 12

/** A slider that previews while dragged and saves when released. */
@Composable
private fun LiveSlider(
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

private fun dpText(value: Int) = "$value dp"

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
            subtitle = "Glass, address bar and motion",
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
    ThemePicker(settings.theme, settings.accent) { theme ->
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
    ChoiceRow("Interface size", UiDensity.entries, settings.density, { it.label() }) { value -> update { it.copy(density = value) } }
    SwitchRow("High contrast", settings.highContrast, { on -> update { it.copy(highContrast = on) } })
    // How web pages themselves are darkened belongs with the theme, not with page sizing.
    val darkening = app.container.engine.capabilities.algorithmicDarkening
    SwitchRow(
        "Darken light websites", settings.websiteDarkMode && darkening, { on -> update { it.copy(websiteDarkMode = on, theme = if (on) ThemeId.OBSIDIAN else ThemeId.LIGHT) } },
        subtitle = if (darkening) "Applies in dark themes; sites with their own dark style use it" else "Not supported by this WebView version",
        enabled = darkening,
    )
}

/** A section header that folds its rows away; the section starts folded. */
@Composable
private fun CollapsibleHeader(title: String, open: Boolean, onToggle: () -> Unit) {
    val rotation by animateFloatAsState(if (open) 180f else 0f, spring(stiffness = 300f), label = "sectionChevron")
    Row(
        Modifier.fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = title) { onToggle() }
            .padding(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 9.dp)
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = Evo.type.overline, color = Evo.colors.textMuted, modifier = Modifier.weight(1f))
        EvoIcon(Glyphs.Down, null, tint = Evo.colors.textMuted, size = 16.dp, modifier = Modifier.graphicsLayer(rotationZ = rotation))
    }
}

@Composable
private fun GlassSection(settings: BrowserSettings, update: Update, preview: Preview) {
    var open by remember { mutableStateOf(false) }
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

@Composable
private fun ToolbarSection(settings: BrowserSettings, update: Update, preview: Preview) {
    var open by remember { mutableStateOf(false) }
    val look = settings.addressBar
    fun set(change: AddressBarSettings.() -> AddressBarSettings) = update { it.withAddressBar { t -> t.change() } }
    fun addressBarOf(change: AddressBarSettings.(Int) -> AddressBarSettings): BrowserSettings.(Int) -> BrowserSettings =
        { value -> withAddressBar { it.change(value) } }
    val pill = look.style != AddressBarStyle.BAR

    CollapsibleHeader("Address bar", open) { open = !open }
    if (open) {
    ChoiceRow("Style", AddressBarStyle.entries, look.style, { it.label() }) { chosen -> set { copy(style = chosen) } }
    if (look.style != AddressBarStyle.SPLIT) {
        PositionRow(look) { chosen -> set { copy(position = chosen) } }
    }
    SwitchRow(
        "Bookmark star", look.showBookmarkStar, { on -> set { copy(showBookmarkStar = on) } },
        subtitle = "Beside the address; on narrow address bars it takes the place of Reload",
    )
    if (look.style == AddressBarStyle.ISLANDS) {
        SwitchRow(
            "Privacy shield", look.showPrivacyShield, { on -> set { copy(showPrivacyShield = on) } },
            subtitle = "The shield with the app emblem opens the privacy dashboard; off shows Back instead",
        )
    }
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
            subtitle = "Instead of shrinking to the site name",
        )
        SwitchRow("Show again on scrolling up", look.expandOnScrollUp, { on -> set { copy(expandOnScrollUp = on) } })
    }
    if (pill) {
        SwitchRow(
            "Float over page bars", look.floatOverPageBars, { on -> set { copy(floatOverPageBars = on) } },
            subtitle = "Otherwise the addressBar sits beside a page's own fixed bars",
        )
    }
    SwitchRow(
        "Page panel", look.dragToExpand, { on -> set { copy(dragToExpand = on) } },
        subtitle = "Drag the addressBar away from its edge for page actions and open tabs",
    )
    ListRow("Reset address bar", titleColor = Evo.colors.accent, onClick = { update { it.copy(savedAddressBar = AddressBarSettings()) } })
    if (look.isMovable) Note("Hold the address and drag to move the addressBar anywhere. Dropped at the top or bottom, it docks there.")
}

@Composable
private fun MotionSection(settings: BrowserSettings, update: Update, preview: Preview) {
    val motion = settings.motion
    fun motionOf(change: MotionSettings.(Int) -> MotionSettings): BrowserSettings.(Int) -> BrowserSettings =
        { value -> withMotion { it.change(value) } }

    SectionHeader("Motion")
    ChoiceRow("Animation", AnimationIntensity.entries, settings.animationIntensity, { it.label() }) { value -> update { it.copy(animationIntensity = value) } }
    LiveSlider("Spring stiffness", motion.stiffness, MotionRanges.stiffness, { "$it" }, preview, update, motionOf { copy(stiffness = it) })
    LiveSlider("Spring damping", motion.damping, MotionRanges.damping, ::percentText, preview, update, motionOf { copy(damping = it) })
    LiveSlider("Gesture sensitivity", motion.gestureSensitivity, MotionRanges.gestureSensitivity, ::percentText, preview, update, motionOf { copy(gestureSensitivity = it) })
    SwitchRow("Haptic feedback", settings.haptics, { on -> update { it.copy(haptics = on) } })
    ListRow("Reset motion", titleColor = Evo.colors.accent, onClick = { update { it.copy(savedMotion = MotionSettings()) } })
    Note("Lower damping bounces more. Android's \"Remove animations\" setting is always respected.")
}

@Composable
private fun OtherSections(settings: BrowserSettings, update: Update) {
    val scope = app
    SectionHeader("Type and icons")
    ChoiceRow("Typography", TypographyStyle.entries, settings.typography, { it.label() }) { style -> update { it.copy(typography = style) } }
    ChoiceRow("Icon weight", IconStyle.entries, settings.iconStyle, { it.label() }) { style -> update { it.copy(iconStyle = style) } }

    SectionHeader("Tabs")
    ChoiceRow("Tab overview", TabOverviewStyle.entries, settings.tabOverviewStyle, { it.label() }) { style -> update { it.copy(tabOverviewStyle = style) } }

    SectionHeader("Web pages")
    SliderRow("Text size", settings.textZoomPercent.toFloat(), 50f..200f, { "${(it / 10).roundToInt() * 10}%" }) { value ->
        update { it.copy(textZoomPercent = (value / 10).roundToInt() * 10) }
    }
    SwitchRow("Always allow zoom", settings.forceEnableZoom, { on -> update { it.copy(forceEnableZoom = on) } }, subtitle = "Even on pages that disable it")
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
}

/** The tab bar's own card, apart from the addressBar above: it comes and goes without touching the address pill. */
@Composable
private fun TabBarSection(settings: BrowserSettings, update: Update, preview: Preview) {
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

private val previewActions = AddressBarActions(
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
private fun MockPage(modifier: Modifier) {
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
private fun ThemeThumbnail(theme: ThemeId, accent: AccentColor, systemDark: Boolean) {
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
private fun BackdropPicker(selected: HomeBackdrop, photo: Boolean, onSelect: (HomeBackdrop) -> Unit) {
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
    val options = PillPosition.entries.filter { it != PillPosition.FREE || look.isMovable }
    ChoiceRow("Position", options, look.position.takeIf { it in options } ?: PillPosition.BOTTOM, { it.label() }, onSelect)
}

@Composable
private fun AccentRow(selected: AccentColor, custom: Long?, onSelect: (AccentColor) -> Unit, onCustom: (Long) -> Unit) {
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
private fun AccentDialog(current: Long?, onDismiss: () -> Unit, onSelect: (Long) -> Unit) {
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
private fun storeWallpaper(context: Context, uri: Uri): String? = try {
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
    if (settings.addressBar.isFree) Note("A addressBar away from the edges moves when you drag it, so swiping up and down waits until it docks.")
    else if (settings.addressBar.position == PillPosition.TOP) Note("With the addressBar at the top, swipe the other way.")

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

private fun idleText(minutes: Int) = when (minutes) {
    0 -> "Never"
    60 -> "1 hour"
    else -> "$minutes min"
}
