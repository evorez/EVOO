package `in`.evorez.browser.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import kotlinx.coroutines.launch

/** Rows and buttons turn grey under the finger and fade back, instead of rippling. */
internal object PressHighlight : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = HighlightNode(interactionSource)

    override fun equals(other: Any?) = other === this

    override fun hashCode() = System.identityHashCode(this)
}

private class HighlightNode(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private val strength = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            var pressed = 0
            var focused = 0
            var hovered = 0
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> pressed++
                    is PressInteraction.Release, is PressInteraction.Cancel -> pressed--
                    is FocusInteraction.Focus -> focused++
                    is FocusInteraction.Unfocus -> focused--
                    is HoverInteraction.Enter -> hovered++
                    is HoverInteraction.Exit -> hovered--
                }
                val target = if (pressed > 0) 1f else if (focused > 0) 0.7f else if (hovered > 0) 0.4f else 0f
                launch { strength.animateTo(target, tween(if (target > strength.value) 40 else 280)) }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (strength.value > 0f) drawRect(GREY.copy(alpha = 0.26f * strength.value))
    }

    private companion object {
        val GREY = Color(0xFF787880)
    }
}
