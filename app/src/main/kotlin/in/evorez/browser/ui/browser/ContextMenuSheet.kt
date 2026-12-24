package `in`.evorez.browser.ui.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.engine.ContextTarget
import `in`.evorez.browser.engine.DownloadRequest
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.engine.ProfileKind
import `in`.evorez.browser.tabs.TabGroup
import `in`.evorez.browser.tabs.TabsState
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.copyText
import `in`.evorez.browser.ui.settingsState
import `in`.evorez.browser.ui.shareText
import `in`.evorez.browser.ui.tabs.TabGroupColorNames
import `in`.evorez.browser.ui.tabs.TabGroupColors
import `in`.evorez.browser.ui.tabs.tabGroupColor

/** Long-press menu for links and images, including where a link's tab belongs. */
@Composable
fun ContextMenuSheet(source: EngineSession, target: ContextTarget) {
    val scope = app
    val vm = scope.vm
    val context = LocalContext.current
    val settings = settingsState()
    val tabs by vm.tabs.collectAsStateWithLifecycle()
    val page by vm.page.collectAsStateWithLifecycle()
    val private = source.profile == ProfileKind.PRIVATE
    val link = target.linkUrl?.takeIf { it.isNotBlank() }
    val image = target.imageUrl?.takeIf { it.isNotBlank() }
    val main = link ?: image ?: return

    var naming by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    val opener = tabs.selectedId
    // A new group for this link, or an existing one picked from the list.
    if (link != null && naming) {
        NewGroupLinkDialog(link, private, opener, tabs.groups.size) { vm.contextTarget = null }
        return
    }
    if (link != null && picking) {
        PickGroupDialog(link, private, opener, tabs) { vm.contextTarget = null }
        return
    }

    fun web(url: String) = url.startsWith("http://") || url.startsWith("https://")

    fun download(url: String) {
        val userAgent = scope.container.engine.defaultUserAgent(context)
        vm.requestDownload(source, DownloadRequest(url, userAgent, null, null, -1, page.url.takeIf { web(it) }))
    }

    fun copy(label: String, url: String) {
        context.copyText(label, url, sensitive = private && settings.markPrivateClipboardSensitive)
        vm.message = UiMessage("$label copied")
    }

    EvoSheet("Link options", onDismiss = { vm.contextTarget = null }) { dismiss ->
        Text(
            main.take(300), style = Evo.type.caption, color = Evo.colors.textMuted, maxLines = 3, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 2.dp, bottom = 12.dp),
        )
        fun run(action: () -> Unit) {
            action()
            dismiss()
        }
        if (link != null && web(link)) {
            ListRow("Open in new tab", glyph = Glyphs.Plus, onClick = { run { vm.newTab(link, private, openerId = opener) } })
            ListRow("Open in background", glyph = Glyphs.TabSquare, onClick = {
                run {
                    if (vm.newTab(link, private, select = false, openerId = opener) != null) vm.message = UiMessage("Opened in a new tab")
                }
            })
            // Tabs opened from here join the opener's group by default; these say so, and offer the alternatives.
            val currentGroup = tabs.selected?.groupId?.let { id -> tabs.groups.firstOrNull { it.id == id } }
            if (currentGroup != null) {
                ListRow(
                    "Open in ${currentGroup.name}", glyph = Glyphs.Grid, subtitle = "The current group",
                    onClick = { run { vm.newTab(link, private, openerId = opener) } },
                )
            }
            if (tabs.groupsInMode(private).any { it.id != currentGroup?.id }) {
                ListRow("Open in group…", glyph = Glyphs.Grid, onClick = { picking = true })
            }
            ListRow("Open in new group…", glyph = Glyphs.Grid, onClick = { naming = true })
            if (!private) ListRow("Open in private tab", glyph = Glyphs.Private, onClick = { run { vm.newTab(link, private = true) } })
            ListRow("Download link", glyph = Glyphs.Download, onClick = { run { download(link) } })
        }
        if (link != null) {
            GroupBreak(12.dp)
            ListRow("Copy link address", glyph = Glyphs.Copy, onClick = { run { copy("Link", link) } })
            ListRow("Share link", glyph = Glyphs.Share, onClick = { run { context.shareText(link) } })
        }
        if (image != null) {
            GroupBreak(12.dp)
            if (web(image)) ListRow("Open image in new tab", glyph = Glyphs.Globe, onClick = { run { vm.newTab(image, private) } })
            ListRow("Download image", glyph = Glyphs.Download, onClick = { run { download(image) } })
            if (web(image)) ListRow("Copy image address", glyph = Glyphs.Copy, onClick = { run { copy("Image address", image) } })
        }
        target.text?.takeIf { it.isNotBlank() && it != main }?.let { text ->
            ListRow("Copy link text", glyph = Glyphs.Copy, onClick = { run { copy("Text", text) } })
        }
    }
}

/** Names and colours a brand-new group, then opens [link] in a tab inside it. */
@Composable
private fun NewGroupLinkDialog(link: String, private: Boolean, opener: String?, colorSeed: Int, onDismiss: () -> Unit) {
    val vm = app.vm
    var name by remember { mutableStateOf("") }
    var color by remember { mutableIntStateOf(colorSeed.mod(TabGroupColors.size)) }
    EvoDialog(
        title = "New group",
        onDismiss = onDismiss,
        confirmText = "Open in group",
        onConfirm = {
            if (name.isNotBlank()) {
                val id = vm.newTab(link, private, openerId = opener)
                if (id != null) vm.createGroup(name.trim(), id, color)
            }
            onDismiss()
        },
    ) {
        EvoTextField(name, { name = it }, "Group name")
        Spacer(Modifier.height(14.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TabGroupColors.forEachIndexed { index, shade ->
                Box(
                    Modifier.size(38.dp).clip(CircleShape)
                        .border(2.dp, if (index == color) Evo.colors.text else Color.Transparent, CircleShape)
                        .padding(5.dp).clip(CircleShape).background(shade)
                        .clickable(role = Role.RadioButton) { color = index }
                        .semantics {
                            contentDescription = "${TabGroupColorNames[index]} group"
                            selected = index == color
                        },
                )
            }
        }
    }
}

/** Picks an existing group of the link's mode to open [link] in. */
@Composable
private fun PickGroupDialog(link: String, private: Boolean, opener: String?, state: TabsState, onDismiss: () -> Unit) {
    val vm = app.vm
    EvoDialog(title = "Open in group", onDismiss = onDismiss, confirmText = null, onConfirm = onDismiss) {
        state.groupsInMode(private).forEach { group: TabGroup ->
            val count = state.tabsInGroup(group.id).count { it.isPrivate == private }
            ListRow(
                group.name,
                subtitle = if (count == 1) "1 tab" else "$count tabs",
                leading = {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(tabGroupColor(group.colorIndex)))
                },
                onClick = {
                    val id = vm.newTab(link, private, openerId = opener)
                    if (id != null) vm.setGroup(id, group.id)
                    onDismiss()
                },
            )
        }
    }
}
