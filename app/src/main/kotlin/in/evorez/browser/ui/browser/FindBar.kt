package `in`.evorez.browser.ui.browser

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.design.Backdrop
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.GlassSurface
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.engine.EngineSession

@Composable
internal fun FindBar(session: EngineSession?, backdrop: Backdrop?, modifier: Modifier = Modifier, onClose: () -> Unit) {
    if (session == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    var query by rememberSaveable { mutableStateOf("") }
    val result by session.findResult.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(session) { focus.requestFocus() }
    DisposableEffect(session) { onDispose { session.clearFind() } }

    GlassSurface(
        modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = 560.dp).fillMaxWidth(),
        backdrop = backdrop,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EvoTextField(
                value = query,
                onValueChange = {
                    query = it
                    session.find(it)
                },
                placeholder = "Find in page",
                modifier = Modifier.weight(1f),
                plain = true,
                focusRequester = focus,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { session.findNext(true) }),
            )
            Text(
                if (query.isEmpty()) "" else "${result.active}/${result.total}",
                style = Evo.type.label,
                color = if (result.total == 0 && result.done && query.isNotEmpty()) Evo.colors.warning else Evo.colors.textMuted,
                modifier = Modifier.padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
            EvoIconButton(Glyphs.Up, "Previous match", { session.findNext(false) }, enabled = result.total > 0)
            EvoIconButton(Glyphs.Down, "Next match", { session.findNext(true) }, enabled = result.total > 0)
            EvoIconButton(Glyphs.Close, "Close find", onClose)
        }
    }
}
