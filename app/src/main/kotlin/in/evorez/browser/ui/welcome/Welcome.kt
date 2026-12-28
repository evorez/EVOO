package `in`.evorez.browser.ui.welcome

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.design.BarButton
import `in`.evorez.browser.design.ButtonEmphasis
import `in`.evorez.browser.design.Chip
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoButton
import `in`.evorez.browser.design.EvoPalette
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.GroupedList
import `in`.evorez.browser.design.IconTile
import `in`.evorez.browser.design.LEADING_SIZE
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.GlassPreset
import `in`.evorez.browser.model.AddressBarStyle
import `in`.evorez.browser.navigation.SearchEngines
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import `in`.evorez.browser.R
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.settings.ChoiceRow
import `in`.evorez.browser.ui.settings.DefaultBrowserRow
import `in`.evorez.browser.ui.settings.Note
import `in`.evorez.browser.ui.settings.PositionRow
import `in`.evorez.browser.ui.settings.ThemePicker
import `in`.evorez.browser.ui.settings.AddressBarPreview
import `in`.evorez.browser.ui.settings.Update
import `in`.evorez.browser.ui.settings.label
import `in`.evorez.browser.ui.settingsState

private const val STEPS = 3

/**
 * The first-run welcome: what EVO does, then the look, then search and the default
 * browser. Choices apply as they are made, and any step can be skipped.
 */
@Composable
fun Welcome() {
    val scope = app
    val settings = settingsState()
    val update: Update = { transform -> scope.container.updateSettings(transform) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    fun finish() = update { it.copy(onboardingDone = true) }
    BackHandler(step > 0) { step-- }

    val width = Modifier.widthIn(max = 600.dp).fillMaxWidth()
    Column(
        Modifier.fillMaxSize().background(Evo.colors.background).statusBarsPadding().navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(width.padding(start = 20.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) {
                BarButton(Glyphs.Back, "Back", { step-- })
                Spacer(Modifier.width(14.dp))
            }
            Dots(step)
            Spacer(Modifier.weight(1f))
            EvoButton("Skip", ::finish, emphasis = ButtonEmphasis.PLAIN)
        }
        val motion = Evo.motion
        AnimatedContent(
            targetState = step,
            modifier = Modifier.weight(1f).then(width),
            transitionSpec = {
                val direction = if (targetState > initialState) 1 else -1
                (fadeIn(motion.effects()) + slideInHorizontally(motion.offset()) { direction * it / 5 }) togetherWith
                    fadeOut(motion.effects())
            },
            label = "welcome",
        ) { current ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                when (current) {
                    0 -> Introduction()
                    1 -> LookStep(settings, update)
                    else -> SetupStep(settings, update)
                }
            }
        }
        EvoButton(
            when (step) {
                0 -> "Get started"
                STEPS - 1 -> "Start browsing"
                else -> "Next"
            },
            { if (step < STEPS - 1) step++ else finish() },
            width.padding(horizontal = 24.dp, vertical = 14.dp),
            emphasis = ButtonEmphasis.PRIMARY,
        )
    }
}

@Composable
private fun Dots(step: Int) {
    Row(
        Modifier.semantics { contentDescription = "Step ${step + 1} of $STEPS" },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(STEPS) { index ->
            val active = index == step
            val width by animateDpAsState(if (active) 22.dp else 8.dp, Evo.motion.spatial(Dp.VisibilityThreshold), label = "dot")
            Box(
                Modifier.height(8.dp).width(width).clip(CircleShape)
                    .background(if (active) Evo.colors.accent else Evo.colors.text.copy(alpha = 0.15f)),
            )
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        style = Evo.type.display,
        color = Evo.colors.text,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp).semantics { heading() },
    )
}

@Composable
private fun Introduction() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // The latest red wing logo (full color; the bottom navigation uses
        // its monochrome cut). The foreground art carries its own padding,
        // so size the box wider than the mark should appear.
        Image(
            painterResource(R.mipmap.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(190.dp),
            contentScale = ContentScale.Fit,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Welcome to Project Evo", style = Evo.type.display, color = Evo.colors.text, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(22.dp))
    }
    GroupedList {
        Feature(Glyphs.ShieldCheck, EvoPalette.Tiles.Blue, "Blocks ads and trackers")
        Feature(Glyphs.Private, EvoPalette.Tiles.Purple, "Private tabs")
        Feature(Glyphs.Server, EvoPalette.Tiles.Green, "Encrypted DNS")
        Feature(Glyphs.Glass, EvoPalette.Tiles.Orange, "Yours to shape")
    }
}

@Composable
private fun Feature(glyph: Glyph, color: Color, title: String) {
    ListRow(title, leading = { IconTile(glyph, color, size = LEADING_SIZE) })
}

@Composable
private fun LookStep(settings: BrowserSettings, update: Update) {
    val look = settings.addressBar
    Heading("Choose your look")
    GroupedList {
        ThemePicker(settings.theme, settings.accent) { chosen -> update { it.copy(theme = chosen) } }
        GroupBreak(16.dp)
        AddressBarPreview(settings)
        ChoiceRow("Address bar", AddressBarStyle.entries, look.style, { it.label() }) { chosen ->
            update { it.withAddressBar { bar -> bar.copy(style = chosen) } }
        }
        if (look.style != AddressBarStyle.SPLIT) {
            PositionRow(look) { chosen ->
                update { it.withAddressBar { bar -> bar.copy(position = chosen) } }
            }
        }
    }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GlassPreset.entries.forEach { preset ->
            Chip(preset.title, settings.glass == preset.glass, { update { it.withGlass { preset.glass } } })
        }
    }
}

@Composable
private fun SetupStep(settings: BrowserSettings, update: Update) {
    Heading("Almost done")
    GroupedList {
        ChoiceRow("Search with", SearchEngines.all(settings), SearchEngines.selected(settings), { it.name }) { engine ->
            update { it.copy(searchEngineId = engine.id) }
        }
        DefaultBrowserRow()
        Note("Everything here can be changed later in Settings.")
    }
}
