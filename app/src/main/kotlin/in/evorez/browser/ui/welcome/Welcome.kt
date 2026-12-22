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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.design.ButtonEmphasis
import `in`.evorez.browser.design.Chip
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoButton
import `in`.evorez.browser.design.Glyph
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.GlassPreset
import `in`.evorez.browser.model.PillPosition
import `in`.evorez.browser.model.ThemeId
import `in`.evorez.browser.model.ToolbarStyle
import `in`.evorez.browser.navigation.SearchEngines
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.settings.ChoiceRow
import `in`.evorez.browser.ui.settings.DefaultBrowserRow
import `in`.evorez.browser.ui.settings.Note
import `in`.evorez.browser.ui.settings.ToolbarPreview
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
        Row(width.padding(start = 24.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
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
        Row(width.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) EvoButton("Back", { step-- }, emphasis = ButtonEmphasis.PLAIN)
            Spacer(Modifier.weight(1f))
            EvoButton(
                when (step) {
                    0 -> "Get started"
                    STEPS - 1 -> "Start browsing"
                    else -> "Next"
                },
                { if (step < STEPS - 1) step++ else finish() },
                emphasis = ButtonEmphasis.PRIMARY,
            )
        }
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
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp)) {
        Text("EVO", style = Evo.type.wordmark, color = Evo.colors.text, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(8.dp))
        Text("A calm, private browser.", style = Evo.type.title, color = Evo.colors.textMuted)
    }
    Feature(Glyphs.ShieldCheck, "Blocks ads and trackers", "Built-in filter lists, with a count for every page")
    Feature(Glyphs.Private, "Private tabs", "Pages you open in them are not kept in history")
    Feature(Glyphs.Server, "Encrypted DNS", "Look up addresses through a resolver you choose")
    Feature(Glyphs.Glass, "Yours to shape", "Glass, toolbar, gestures and motion are all adjustable")
}

@Composable
private fun Feature(glyph: Glyph, title: String, text: String) {
    ListRow(title, subtitle = text, glyph = glyph, glyphTint = Evo.colors.accent)
}

@Composable
private fun LookStep(settings: BrowserSettings, update: Update) {
    val look = settings.toolbar
    Heading("Choose your look")
    ToolbarPreview(settings)
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GlassPreset.entries.forEach { preset ->
            Chip(preset.title, settings.glass == preset.glass, { update { it.withGlass { preset.glass } } })
        }
    }
    ChoiceRow("Toolbar", ToolbarStyle.entries, look.style, { it.label() }) { chosen ->
        update { it.withToolbar { bar -> bar.copy(style = chosen) } }
    }
    if (look.style != ToolbarStyle.SPLIT) {
        ChoiceRow("Position", PillPosition.entries, look.position, { it.label() }) { chosen ->
            update { it.withToolbar { bar -> bar.copy(position = chosen) } }
        }
    }
    ChoiceRow("Theme", ThemeId.entries, settings.theme, { it.label() }) { chosen -> update { it.copy(theme = chosen) } }
}

@Composable
private fun SetupStep(settings: BrowserSettings, update: Update) {
    Heading("Almost done")
    ChoiceRow("Search with", SearchEngines.all(settings), SearchEngines.selected(settings), { it.name }) { engine ->
        update { it.copy(searchEngineId = engine.id) }
    }
    DefaultBrowserRow()
    Note("Everything here can be changed later in Settings.")
}
