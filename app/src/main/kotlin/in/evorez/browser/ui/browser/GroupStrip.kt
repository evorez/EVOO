package `in`.evorez.browser.ui.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.tabs.TabGroup
import `in`.evorez.browser.tabs.TabsState
import `in`.evorez.browser.ui.tabs.tabGroupColor

/** Height of one group chip in [TabGroupStrip]. */
internal val GROUP_STRIP_HEIGHT = 34.dp

/**
 * The direct-to-group bar: a swipeable row of the current mode's tab groups
 * floating above the toolbar. Tapping a group jumps straight to its most
 * recently used tab — sessions are kept per tab, so this is a selection
 * change only, never a reload. Nothing is drawn when there are no groups.
 */
@Composable
internal fun TabGroupStrip(
    state: TabsState,
    haptics: Boolean,
    onSelectGroup: (TabGroup) -> Unit,
) {
    val groups = state.groupsInMode(state.privateMode)
    if (groups.isEmpty()) return
    val colors = Evo.colors
    val feedback = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        groups.forEach { group ->
            val color = tabGroupColor(group.colorIndex)
            val count = state.tabsInGroup(group.id).count { it.isPrivate == state.privateMode }
            val active = state.selected?.groupId == group.id
            Row(
                Modifier.height(GROUP_STRIP_HEIGHT).clip(CircleShape)
                    .background(if (active) color else colors.surface.copy(alpha = 0.92f))
                    .border(1.dp, if (active) color else colors.outline.copy(alpha = 0.6f), CircleShape)
                    .clickable(role = Role.Tab) {
                        if (haptics) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectGroup(group)
                    }
                    .semantics {
                        selected = active
                        contentDescription = "${group.name}, " + if (count == 1) "1 tab" else "$count tabs"
                    }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(8.dp).clip(CircleShape)
                        .background(if (active) Color.White else color),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    group.name, style = Evo.type.label, color = if (active) Color.White else colors.text,
                    maxLines = 1, softWrap = false,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    count.toString(), style = Evo.type.caption,
                    color = if (active) Color.White.copy(alpha = 0.85f) else colors.textMuted,
                    maxLines = 1, softWrap = false, modifier = Modifier.semantics { },
                )
            }
        }
    }
}
