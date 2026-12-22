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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoPalette
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.model.AccentColor
import `in`.evorez.browser.model.AnimationIntensity
import `in`.evorez.browser.model.BlurQuality
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.DoubleTapAction
import `in`.evorez.browser.model.HandMode
import `in`.evorez.browser.model.HomeSection
import `in`.evorez.browser.model.IconStyle
import `in`.evorez.browser.model.TabOverviewStyle
import `in`.evorez.browser.model.ThemeId
import `in`.evorez.browser.model.ToolbarLayout
import `in`.evorez.browser.model.TypographyStyle
import `in`.evorez.browser.ui.app
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Suppress("UnusedReceiverParameter")
@Composable
internal fun ColumnScope.AppearanceSettings(settings: BrowserSettings, update: Update) {
    val scope = app
    SectionHeader("Theme")
    ChoiceRow(null, ThemeId.entries, settings.theme, { it.label() }) { theme -> update { it.copy(theme = theme) } }
    AccentRow(settings.accent) { accent -> update { it.copy(accent = accent) } }
    SwitchRow("High contrast", settings.highContrast, { on -> update { it.copy(highContrast = on) } })

    SectionHeader("Toolbar")
    ChoiceRow(null, ToolbarLayout.entries, settings.toolbarLayout, { it.label() }) { layout -> update { it.copy(toolbarLayout = layout) } }
    SwitchRow("Adapt colour to the page", settings.adaptiveTint, { on -> update { it.copy(adaptiveTint = on) } })
    SwitchRow("Collapse while scrolling", settings.collapseToolbarOnScroll, { on -> update { it.copy(collapseToolbarOnScroll = on) } })

    SectionHeader("Glass")
    SliderRow("Opacity", settings.glassOpacity, 0.3f..0.95f, { "${(it * 100).roundToInt()}%" }) { value -> update { it.copy(glassOpacity = value) } }
    SliderRow("Blur", settings.glassBlurDp, 0f..40f, { "${it.roundToInt()}" }) { value -> update { it.copy(glassBlurDp = value) } }
    SliderRow("Refraction", settings.glassRefraction, 0f..1f, { "${(it * 100).roundToInt()}%" }) { value -> update { it.copy(glassRefraction = value) } }
    ChoiceRow("Blur quality", BlurQuality.entries, settings.blurQuality, { it.label() }) { quality -> update { it.copy(blurQuality = quality) } }
    Note(
        when {
            Build.VERSION.SDK_INT < 31 -> "Blur needs Android 12 and refraction Android 13; on this device glass is drawn with a tint."
            Build.VERSION.SDK_INT < 33 -> "Menus and the floating toolbar (compact pill or immersive) blur what's behind them. Refraction needs Android 13."
            else -> "Menus and the floating toolbar (compact pill or immersive) blur what's behind them. The toolbar also refracts at High quality."
        },
    )
    SliderRow("Corner radius", settings.cornerRadiusDp, 8f..36f, { "${it.roundToInt()}" }) { value -> update { it.copy(cornerRadiusDp = value) } }

    SectionHeader("Type and icons")
    ChoiceRow("Typography", TypographyStyle.entries, settings.typography, { it.label() }) { style -> update { it.copy(typography = style) } }
    ChoiceRow("Icon weight", IconStyle.entries, settings.iconStyle, { it.label() }) { style -> update { it.copy(iconStyle = style) } }

    SectionHeader("Motion")
    ChoiceRow("Animation", AnimationIntensity.entries, settings.animationIntensity, { it.label() }) { value -> update { it.copy(animationIntensity = value) } }
    Note("Android's \"Remove animations\" setting is always respected.")
    SwitchRow("Haptic feedback", settings.haptics, { on -> update { it.copy(haptics = on) } })

    SectionHeader("Tabs")
    ChoiceRow("Tab overview", TabOverviewStyle.entries, settings.tabOverviewStyle, { it.label() }) { style -> update { it.copy(tabOverviewStyle = style) } }

    SectionHeader("Web pages")
    val darkening = scope.container.engine.capabilities.algorithmicDarkening
    SwitchRow(
        "Darken light websites", settings.websiteDarkMode && darkening, { on -> update { it.copy(websiteDarkMode = on) } },
        subtitle = if (darkening) "Applies in dark themes; sites with their own dark style use it" else "Not supported by this WebView version",
        enabled = darkening,
    )
    SliderRow("Text size", settings.textZoomPercent.toFloat(), 50f..200f, { "${(it / 10).roundToInt() * 10}%" }) { value ->
        update { it.copy(textZoomPercent = (value / 10).roundToInt() * 10) }
    }
    SwitchRow("Always allow zoom", settings.forceEnableZoom, { on -> update { it.copy(forceEnableZoom = on) } }, subtitle = "Even on pages that disable it")
}

@Composable
private fun AccentRow(selected: AccentColor, onSelect: (AccentColor) -> Unit) {
    Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        AccentColor.entries.forEach { accent ->
            val color = EvoPalette.accent(accent, Evo.colors.isDark)
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .border(2.dp, if (accent == selected) Evo.colors.text else androidx.compose.ui.graphics.Color.Transparent, CircleShape)
                    .padding(5.dp).clip(CircleShape).background(color)
                    .clickable(role = Role.RadioButton) { onSelect(accent) }
                    .semantics {
                        contentDescription = accent.label()
                        this.selected = accent == selected
                    },
            )
        }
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

@Suppress("UnusedReceiverParameter")
@Composable
internal fun ColumnScope.HomeSettings(settings: BrowserSettings, update: Update) {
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
        Modifier.padding(horizontal = 20.dp),
    )

    SectionHeader("Wallpaper")
    ListRow("Choose an image", glyph = Glyphs.Upload, onClick = {
        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    })
    if (settings.wallpaperFile != null) ListRow("Remove wallpaper", glyph = Glyphs.Trash, onClick = ::removeWallpaper)

    SectionHeader("Sections")
    Note("Choose what appears on a new tab, in order.")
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
                Text(if (visible) "Shown" else "Hidden", style = Evo.type.caption, color = if (visible) Evo.colors.accent else Evo.colors.textMuted)
            },
        )
    }
}

@Suppress("UnusedReceiverParameter")
@Composable
internal fun ColumnScope.GestureSettings(settings: BrowserSettings, update: Update) {
    SectionHeader("Toolbar gestures")
    SwitchRow("Swipe sideways to switch tabs", settings.swipeTabs, { on -> update { it.copy(swipeTabs = on) } })
    SwitchRow("Swipe up for all tabs", settings.swipeUpOverview, { on -> update { it.copy(swipeUpOverview = on) } })
    SwitchRow("Swipe down to hide the toolbar", settings.swipeDownCollapse, { on -> update { it.copy(swipeDownCollapse = on) } })
    ChoiceRow("Double tap", DoubleTapAction.entries, settings.doubleTapAction, { it.label() }) { action -> update { it.copy(doubleTapAction = action) } }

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
    SliderRow("Tab limit", settings.maxTabs.toFloat(), 10f..300f, { "${(it / 10).roundToInt() * 10}" }) { value ->
        update { it.copy(maxTabs = (value / 10).roundToInt() * 10) }
    }
    Note("Past the limit, the least recently used unpinned tabs move to Recently closed.")
}
