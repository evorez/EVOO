package `in`.evorez.browser.design

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
        ButtonEmphasis.TONAL -> colors.text.copy(alpha = 0.07f) to colors.text
        ButtonEmphasis.PLAIN -> Color.Transparent to colors.accent
        ButtonEmphasis.DANGER -> colors.danger.copy(alpha = 0.12f) to colors.danger
    }
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 44.dp)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (glyph != null) {
            EvoIcon(glyph, null, tint = content, size = 18.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = Evo.type.label, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = Evo.type.overline,
        color = Evo.colors.textMuted,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 8.dp).semantics { heading() },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    glyph: Glyph? = null,
    glyphTint: Color = Evo.colors.textMuted,
    enabled: Boolean = true,
    titleColor: Color = Evo.colors.text,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(
                if (onClick != null || onLongClick != null) {
                    Modifier.combinedClickable(enabled = enabled, onClick = onClick ?: {}, onLongClick = onLongClick)
                } else Modifier,
            )
            .alpha(if (enabled) 1f else 0.45f)
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) {
            EvoIcon(glyph, null, tint = glyphTint)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = Evo.type.body, color = titleColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) {
                Text(subtitle, style = Evo.type.caption, color = Evo.colors.textMuted, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
fun EvoSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, enabled: Boolean = true, label: String? = null) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = if (label != null) Modifier.semantics { contentDescription = label } else Modifier,
        colors = SwitchDefaults.colors(
            checkedTrackColor = Evo.colors.accent,
            checkedThumbColor = Evo.colors.onAccent,
            uncheckedTrackColor = Evo.colors.text.copy(alpha = 0.08f),
            uncheckedThumbColor = Evo.colors.textMuted,
            uncheckedBorderColor = Evo.colors.outline,
        ),
    )
}

@Composable
fun EvoSlider(value: Float, onValueChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, label: String, steps: Int = 0, onFinished: (() -> Unit)? = null) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onFinished,
        valueRange = range,
        steps = steps,
        modifier = Modifier.semantics { contentDescription = label },
        colors = SliderDefaults.colors(
            thumbColor = Evo.colors.accent,
            activeTrackColor = Evo.colors.accent,
            inactiveTrackColor = Evo.colors.text.copy(alpha = 0.1f),
        ),
    )
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, glyph: Glyph? = null) {
    val colors = Evo.colors
    Row(
        modifier
            .clip(CircleShape)
            .background(if (selected) colors.accent.copy(alpha = 0.16f) else colors.text.copy(alpha = 0.05f))
            .border(1.dp, if (selected) colors.accent.copy(alpha = 0.55f) else Color.Transparent, CircleShape)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics {
                role = Role.Tab
                this.selected = selected
            }
            .defaultMinSize(minHeight = 38.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) {
            EvoIcon(glyph, null, tint = if (selected) colors.accent else colors.textMuted, size = 16.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = Evo.type.label, color = if (selected) colors.accent else colors.text, maxLines = 1)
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
                    .clip(RoundedCornerShape(Evo.glass.corner(if (singleLine) 28.dp else 18.dp)))
                    .background(Evo.colors.text.copy(alpha = 0.06f))
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (glyph != null) {
                    EvoIcon(glyph, null, tint = Evo.colors.textMuted, size = 18.dp)
                    Spacer(Modifier.width(10.dp))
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

/** A full screen with an editorial title bar. */
@Composable
fun ScreenScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize().background(Evo.colors.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            EvoIconButton(Glyphs.Back, "Back", onBack)
            Text(
                title,
                style = Evo.type.title,
                color = Evo.colors.text,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            actions()
        }
        content()
    }
}

@Composable
fun EmptyState(glyph: Glyph, title: String, message: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        EvoIcon(glyph, null, tint = Evo.colors.textMuted, size = 36.dp)
        Spacer(Modifier.height(14.dp))
        Text(title, style = Evo.type.title, color = Evo.colors.text)
        Spacer(Modifier.height(6.dp))
        Text(message, style = Evo.type.caption, color = Evo.colors.textMuted)
    }
}

/** Confirmation dialog in EVO's surface style. */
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
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Evo.colors.surfaceRaised,
        titleContentColor = Evo.colors.text,
        textContentColor = Evo.colors.text,
        shape = RoundedCornerShape(Evo.glass.corner(28.dp)),
        title = { Text(title, style = Evo.type.title) },
        text = { ScaledDensity { Column(content = content) } },
        confirmButton = {
            if (confirmText != null) {
                EvoButton(confirmText, onConfirm, emphasis = if (danger) ButtonEmphasis.DANGER else ButtonEmphasis.PRIMARY)
            }
        },
        dismissButton = {
            if (dismissText != null) EvoButton(dismissText, onDismiss, emphasis = ButtonEmphasis.PLAIN)
        },
    )
}
