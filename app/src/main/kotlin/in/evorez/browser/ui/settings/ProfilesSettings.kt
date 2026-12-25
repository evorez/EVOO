package `in`.evorez.browser.ui.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import `in`.evorez.browser.design.CheckRow
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.ProfileInfo
import `in`.evorez.browser.ui.app

/**
 * Browsing profiles: each keeps its own tabs, history, bookmarks, site settings,
 * cookies and site data. Settings themselves are shared. Without the engine's
 * multi-profile support the feature is hidden behind an explanation instead —
 * sessions are never silently shared under a profile's name.
 */
@Composable
internal fun ProfilesSettings(settings: BrowserSettings, update: Update) {
    val vm = app.vm
    if (!vm.profilesSupported) {
        SectionHeader("Profiles")
        Note(
            "Profiles need a newer Android System WebView than this device has. " +
                "Update Android System WebView (or Chrome) in the Play Store, then EVO can keep profiles fully separate here.",
        )
        return
    }
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<ProfileInfo?>(null) }
    var deleting by remember { mutableStateOf<ProfileInfo?>(null) }
    var name by remember { mutableStateOf("") }

    SectionHeader("Profiles")
    Note("Each profile keeps its own tabs, history, bookmarks and sign-ins. Settings are shared.")
    settings.profiles.forEach { profile ->
        val active = profile.id == settings.activeProfileId
        CheckRow(
            profile.name,
            subtitle = if (active) "Active" else "Tap to switch",
            selected = active,
            onSelect = { vm.switchProfile(profile.id) },
            actions = {
                if (profile.id.isNotEmpty()) {
                    EvoIconButton(Glyphs.Edit, "Rename ${profile.name}", {
                        name = profile.name
                        renaming = profile
                    })
                    EvoIconButton(Glyphs.Trash, "Delete ${profile.name}", { deleting = profile })
                }
            },
        )
    }
    ListRow("New profile", glyph = Glyphs.Plus, onClick = {
        name = ""
        creating = true
    })

    if (creating) {
        EvoDialog(
            "New profile", { creating = false },
            confirmText = "Create",
            onConfirm = {
                vm.createProfile(name)?.let { id -> vm.switchProfile(id) }
                creating = false
            },
        ) {
            EvoTextField(name, { name = it }, "Profile name")
            Text(
                "It starts empty, with its own tabs, history and sign-ins.",
                style = Evo.type.caption, color = Evo.colors.textMuted,
            )
        }
    }
    renaming?.let { profile ->
        EvoDialog(
            "Rename profile", { renaming = null },
            confirmText = "Save",
            onConfirm = {
                vm.renameProfile(profile.id, name)
                renaming = null
            },
        ) {
            EvoTextField(name, { name = it }, "Profile name")
        }
    }
    deleting?.let { profile ->
        EvoDialog(
            "Delete ${profile.name}?", { deleting = null },
            confirmText = "Delete", danger = true,
            onConfirm = {
                vm.deleteProfile(profile.id)
                deleting = null
            },
        ) {
            Text(
                "Its tabs, history, bookmarks and sign-ins are deleted for good.",
                style = Evo.type.body, color = Evo.colors.text,
            )
        }
    }
}
