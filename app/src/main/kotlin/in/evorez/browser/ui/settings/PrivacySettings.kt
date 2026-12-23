package `in`.evorez.browser.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.blocker.FilterListCatalog
import `in`.evorez.browser.blocker.FilterListInfo
import `in`.evorez.browser.blocking.BlockerManager
import `in`.evorez.browser.blocking.ListStatus
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.ButtonEmphasis
import `in`.evorez.browser.design.Chip
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoButton
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.EvoSwitch
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.ClearableData
import `in`.evorez.browser.model.CustomFilterList
import `in`.evorez.browser.model.HttpsMode
import `in`.evorez.browser.model.PermissionDecision
import `in`.evorez.browser.model.PrivacyToggles
import `in`.evorez.browser.model.ProtectionLevel
import `in`.evorez.browser.model.SearchEngine
import `in`.evorez.browser.model.SiteSettings
import `in`.evorez.browser.model.hostOf
import `in`.evorez.browser.navigation.SearchEngines
import `in`.evorez.browser.privacy.ProtectionPolicy
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.app
import `in`.evorez.browser.ui.authenticate
import `in`.evorez.browser.ui.canAuthenticate
import `in`.evorez.browser.ui.formatRelative
import java.util.UUID
import kotlinx.coroutines.launch

@Suppress("UnusedReceiverParameter")
@Composable
internal fun ColumnScope.SearchSettings(settings: BrowserSettings, update: Update) {
    var adding by remember { mutableStateOf(false) }
    val selected = SearchEngines.selected(settings)

    SectionHeader("Search engine")
    SearchEngines.all(settings).forEach { engine ->
        ListRow(
            engine.name,
            modifier = Modifier.semantics {
                this.selected = engine.id == selected.id
                role = Role.RadioButton
            },
            subtitle = engine.keyword?.let { "Type \"$it\" before a search to use it once" },
            glyph = if (engine.id == selected.id) Glyphs.Check else Glyphs.Search,
            glyphTint = if (engine.id == selected.id) Evo.colors.accent else Evo.colors.textMuted,
            onClick = { update { it.copy(searchEngineId = engine.id) } },
            trailing = {
                if (!engine.builtIn) {
                    EvoIconButton(Glyphs.Trash, "Delete ${engine.name}", {
                        update { it.copy(customSearchEngines = it.customSearchEngines.filterNot { e -> e.id == engine.id }) }
                    }, iconSize = 16.dp)
                }
            },
        )
    }
    ListRow("Add a search engine", glyph = Glyphs.Plus, onClick = { adding = true })

    SectionHeader("Suggestions")
    SwitchRow(
        "History, bookmarks and open tabs", settings.localSuggestions, { on -> update { it.copy(localSuggestions = on) } },
        subtitle = "Stays on this device",
    )
    SwitchRow(
        "Search suggestions", settings.remoteSuggestions, { on -> update { it.copy(remoteSuggestions = on) } },
        subtitle = "Sends what you type to ${selected.name}. Never used in private tabs.",
    )

    if (adding) AddSearchEngine(onDismiss = { adding = false }) { engine ->
        update { it.copy(customSearchEngines = it.customSearchEngines + engine, searchEngineId = engine.id) }
        adding = false
    }
}

@Composable
private fun AddSearchEngine(onDismiss: () -> Unit, onAdd: (SearchEngine) -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var suggest by remember { mutableStateOf("") }
    var keyword by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    EvoDialog("Add search engine", onDismiss, confirmText = "Add", onConfirm = {
        error = when {
            name.isBlank() -> "Give it a name"
            !SearchEngines.isValidTemplate(url.trim()) -> "The address needs https:// and %s where the search goes"
            suggest.isNotBlank() && !SearchEngines.isValidTemplate(suggest.trim()) -> "The suggestion address also needs %s"
            keyword.any { it.isWhitespace() } -> "Keywords can't contain spaces"
            else -> null
        }
        if (error == null) {
            onAdd(
                SearchEngine(
                    id = "custom-" + UUID.randomUUID(),
                    name = name.trim(),
                    searchUrl = url.trim(),
                    suggestUrl = suggest.trim().ifEmpty { null },
                    keyword = keyword.trim().ifEmpty { null },
                ),
            )
        }
    }) {
        val uri = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false)
        EvoTextField(name, { name = it }, "Name")
        Spacer(Modifier.height(8.dp))
        EvoTextField(url, { url = it }, "https://example.com/search?q=%s", keyboardOptions = uri)
        Spacer(Modifier.height(8.dp))
        EvoTextField(suggest, { suggest = it }, "Suggestions URL (optional)", keyboardOptions = uri)
        Spacer(Modifier.height(8.dp))
        EvoTextField(keyword, { keyword = it }, "Keyword, e.g. !w (optional)", keyboardOptions = uri)
        error?.let { Text(it, style = Evo.type.caption, color = Evo.colors.danger) }
    }
}

@Suppress("UnusedReceiverParameter")
@Composable
internal fun ColumnScope.PrivacySettings(settings: BrowserSettings, update: Update) {
    val scope = app
    var clearing by remember { mutableStateOf(false) }

    SectionHeader("Protection")
    ChoiceRow(null, ProtectionLevel.entries, settings.protection, { it.label() }) { level -> update { it.copy(protection = level) } }
    Note(
        when (settings.protection) {
            ProtectionLevel.STANDARD -> "Blocks ads and known trackers with good compatibility."
            ProtectionLevel.BALANCED -> "Also blocks third-party cookies and strips tracking parameters. Recommended."
            ProtectionLevel.STRICT -> "Also blocks third-party scripts and frames and requires HTTPS. Some sites will break."
            ProtectionLevel.CUSTOM -> "Choose each protection below."
        },
    )
    if (settings.protection == ProtectionLevel.CUSTOM) {
        CustomToggles(settings.customProtection) { toggles -> update { it.copy(customProtection = toggles) } }
    } else {
        ListRow(
            "HTTPS",
            subtitle = describeHttps(ProtectionPolicy.toggles(settings.protection, settings.customProtection).httpsMode),
            glyph = Glyphs.Lock,
        )
    }
    ListRow("Privacy dashboard", glyph = Glyphs.ShieldCheck, subtitle = "What has been blocked, and what your device supports", onClick = {
        scope.nav.open(Screen.Privacy)
    })

    SectionHeader("Signals")
    SwitchRow(
        "Ask sites not to track", settings.doNotTrack, { on -> update { it.copy(doNotTrack = on) } },
        subtitle = "Sends Do Not Track and Global Privacy Control with pages you open. Sites decide whether to honour them",
    )

    SectionHeader("Locks")
    val lockAvailable = remember { canAuthenticate(scope.activity) }
    fun toggleLock(on: Boolean, title: String, apply: BrowserSettings.(Boolean) -> BrowserSettings) {
        authenticate(scope.activity, title) {
            scope.activity.appUnlocked = true
            scope.activity.privateUnlocked = true
            update { it.apply(on) }
        }
    }
    // Without a screen lock there is nothing to ask for, so a lock left on doesn't hold.
    fun lockSubtitle(on: Boolean, normal: String) = when {
        lockAvailable -> normal
        on -> "Not protecting anything until you set up a screen lock in Android"
        else -> "Set up a screen lock in Android first"
    }
    SwitchRow(
        "Lock EVO", settings.appLock,
        { on -> toggleLock(on, if (on) "Turn on app lock" else "Turn off app lock") { value -> copy(appLock = value) } },
        subtitle = lockSubtitle(settings.appLock, "Require your fingerprint, face or screen lock"),
        enabled = lockAvailable || settings.appLock,
    )
    SwitchRow(
        "Lock private tabs", settings.privateTabLock,
        { on -> toggleLock(on, "Private tabs") { value -> copy(privateTabLock = value) } },
        subtitle = lockSubtitle(settings.privateTabLock, "Ask to unlock when returning to private tabs"),
        enabled = lockAvailable || settings.privateTabLock,
    )
    SwitchRow(
        "Block screenshots of private tabs", settings.privateScreenshotProtection,
        { on -> update { it.copy(privateScreenshotProtection = on) } },
        subtitle = "Also hides them in the recent apps screen",
    )
    SwitchRow(
        "Hide private copies from clipboard previews", settings.markPrivateClipboardSensitive,
        { on -> update { it.copy(markPrivateClipboardSensitive = on) } },
        subtitle = "Android 13 and newer",
    )

    SectionHeader("Data")
    ListRow("Clear browsing data", glyph = Glyphs.Trash, onClick = { clearing = true })
    Text(
        "Clear when EVO starts fresh", style = Evo.type.body, color = Evo.colors.text,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
    ClearableData.entries.forEach { item ->
        SwitchRow(item.describe(), item in settings.clearOnExit, { on ->
            update { it.copy(clearOnExit = if (on) it.clearOnExit + item else it.clearOnExit - item) }
        })
    }
    Note("Cleared when EVO is opened after being closed, because Android doesn't reliably tell apps when they are being killed.")

    if (clearing) ClearDataSheet { clearing = false }
}

private fun describeHttps(mode: HttpsMode) = when (mode) {
    HttpsMode.OFF -> "Pages load as linked"
    HttpsMode.HTTPS_FIRST -> "Tries HTTPS first and falls back to HTTP if the site has none"
    HttpsMode.HTTPS_ONLY -> "HTTPS only: asks before loading anything over HTTP"
}

@Composable
private fun CustomToggles(toggles: PrivacyToggles, onChange: (PrivacyToggles) -> Unit) {
    SwitchRow("Block ads", toggles.blockAds, { onChange(toggles.copy(blockAds = it)) })
    SwitchRow("Block trackers", toggles.blockTrackers, { onChange(toggles.copy(blockTrackers = it)) })
    SwitchRow("Hide empty ad spaces", toggles.cosmeticFiltering, { onChange(toggles.copy(cosmeticFiltering = it)) }, subtitle = "Cosmetic filtering")
    SwitchRow("Block pop-ups", toggles.blockPopups, { onChange(toggles.copy(blockPopups = it)) })
    SwitchRow("Block third-party cookies", toggles.blockThirdPartyCookies, { onChange(toggles.copy(blockThirdPartyCookies = it)) })
    SwitchRow("Block third-party scripts", toggles.blockThirdPartyScripts, { onChange(toggles.copy(blockThirdPartyScripts = it)) }, subtitle = "Breaks many sites")
    SwitchRow("Block third-party frames", toggles.blockThirdPartyFrames, { onChange(toggles.copy(blockThirdPartyFrames = it)) }, subtitle = "Breaks embedded content")
    SwitchRow("Remove tracking parameters from links", toggles.stripTrackingParams, { onChange(toggles.copy(stripTrackingParams = it)) })
    SwitchRow("Safe Browsing", toggles.safeBrowsing, { onChange(toggles.copy(safeBrowsing = it)) }, subtitle = "Warns about dangerous sites using Google Safe Browsing in WebView")
    ChoiceRow("HTTPS", HttpsMode.entries, toggles.httpsMode, { it.label().replace("Https", "HTTPS") }) { onChange(toggles.copy(httpsMode = it)) }
}

internal fun ClearableData.describe() = when (this) {
    ClearableData.HISTORY -> "Browsing history"
    ClearableData.COOKIES -> "Cookies (signs you out)"
    ClearableData.CACHE -> "Cached files"
    ClearableData.SITE_STORAGE -> "Site storage"
    ClearableData.PERMISSIONS -> "Site permissions"
    ClearableData.DOWNLOAD_RECORDS -> "Download list (files are kept)"
}

@Composable
private fun ClearDataSheet(onDismiss: () -> Unit) {
    val scope = app
    var selected by remember { mutableStateOf(setOf(ClearableData.HISTORY, ClearableData.COOKIES, ClearableData.CACHE)) }
    var hours by remember { mutableIntStateOf(0) }
    EvoSheet("Clear browsing data", onDismiss) { dismiss ->
        SectionHeader("Clear browsing data")
        ChoiceRow("History from", listOf(1, 24, 24 * 7, 0), hours, { if (it == 0) "All time" else if (it == 1) "Last hour" else if (it == 24) "Last day" else "Last week" }) {
            hours = it
        }
        ClearableData.entries.forEach { item ->
            ListRow(item.describe(), onClick = { selected = if (item in selected) selected - item else selected + item }, trailing = {
                EvoSwitch(item in selected, null, label = item.describe())
            })
        }
        Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EvoButton("Clear", {
                val since = if (hours == 0) 0L else System.currentTimeMillis() - hours * 3_600_000L
                val what = selected
                scope.container.scope.launch {
                    scope.vm.clearData(what, since)
                    scope.vm.message = UiMessage("Browsing data cleared")
                }
                dismiss()
            }, emphasis = ButtonEmphasis.DANGER, enabled = selected.isNotEmpty(), glyph = Glyphs.Trash)
            EvoButton("Cancel", dismiss, emphasis = ButtonEmphasis.PLAIN)
        }
    }
}

private fun ruleCounts(status: ListStatus): String = "${"%,d".format(status.ruleCount)} rules" +
    if (status.skippedCount > 0) " (${"%,d".format(status.skippedCount)} unsupported)" else ""

private fun describe(info: FilterListInfo, status: ListStatus?): String = buildString {
    append(info.description)
    when {
        info.url == null -> append(" · built in")
        status?.error != null -> append(" · ${status.error}")
        status != null && status.updatedAt > 0 -> append(" · ${ruleCounts(status)} · updated ${formatRelative(status.updatedAt)}")
        else -> append(" · not downloaded yet")
    }
    if (info.url != null) append("\nLicence: ${info.license}")
}

@Suppress("UnusedReceiverParameter")
@Composable
internal fun ColumnScope.BlockingSettings(settings: BrowserSettings, update: Update) {
    val scope = app
    val blocker = scope.container.blocker
    val status by blocker.status.collectAsStateWithLifecycle()
    val updating by blocker.updating.collectAsStateWithLifecycle()
    val siteMap by scope.container.siteMap.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var rules by remember(settings.userRules) { mutableStateOf(settings.userRules) }
    var allow by remember { mutableStateOf("") }

    fun setEnabled(id: String, on: Boolean) {
        scope.container.scope.launch {
            scope.container.settingsStore.update { it.copy(enabledFilterLists = if (on) it.enabledFilterLists + id else it.enabledFilterLists - id) }
            if (on) blocker.updateNow()
        }
    }

    SectionHeader("Filter lists")
    Note("Lists are downloaded from their publishers and checked for changes every few days.")
    SwitchRow("Update automatically", settings.autoUpdateFilterLists, { on -> update { it.copy(autoUpdateFilterLists = on) } })
    ListRow(
        if (updating) "Updating lists…" else "Update now", glyph = Glyphs.Reload, enabled = !updating,
        onClick = { blocker.updateNow() },
    )
    FilterListCatalog.lists.forEach { info ->
        val on = info.id in settings.enabledFilterLists
        ListRow(
            info.name, subtitle = describe(info, status[info.id]), onClick = { setEnabled(info.id, !on) },
            trailing = { EvoSwitch(on, null, label = info.name) },
        )
    }

    SectionHeader("Your lists")
    settings.customFilterLists.forEach { list ->
        val on = list.id in settings.enabledFilterLists
        val state = status[list.id]
        ListRow(
            list.name,
            subtitle = state?.error ?: state?.takeIf { it.updatedAt > 0 }?.let(::ruleCounts) ?: list.url,
            onClick = { setEnabled(list.id, !on) },
            trailing = {
                EvoSwitch(on, null, label = list.name)
                EvoIconButton(Glyphs.Trash, "Remove ${list.name}", {
                    update { s -> s.copy(customFilterLists = s.customFilterLists - list, enabledFilterLists = s.enabledFilterLists - list.id) }
                    blocker.delete(list.id)
                }, iconSize = 16.dp)
            },
        )
    }
    ListRow("Add a list by address", glyph = Glyphs.Plus, onClick = { adding = true })

    SectionHeader("Your rules")
    Note("One rule per line, in Adblock Plus syntax: ||ads.example.com^ blocks a host, example.com##.banner hides an element.")
    val engine by blocker.engine.collectAsStateWithLifecycle()
    val skipped = engine.statsBySource[BlockerManager.USER_RULES]?.unsupported ?: 0
    if (skipped > 0) {
        Note(
            if (skipped == 1) "One saved rule uses syntax EVO doesn't support, so it is ignored."
            else "$skipped saved rules use syntax EVO doesn't support, so they are ignored.",
        )
    }
    EvoTextField(rules, { rules = it.take(20_000) }, "Your filter rules", Modifier.padding(horizontal = 20.dp), singleLine = false)
    Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        EvoButton("Save rules", {
            update { it.copy(userRules = rules.trim()) }
            scope.vm.message = UiMessage("Rules saved")
        }, enabled = rules.trim() != settings.userRules)
    }

    SectionHeader("Allowed sites")
    Note("Blocking is turned off on these sites.")
    val allowed = (settings.allowlist + siteMap.values.filter { it.blockingEnabled == false }.map { it.host }).sorted()
    allowed.forEach { host ->
        ListRow(host, glyph = Glyphs.ShieldOff, trailing = {
            EvoIconButton(Glyphs.Close, "Block on $host again", {
                update { it.copy(allowlist = it.allowlist - host) }
                siteMap[host]?.let { site ->
                    scope.container.scope.launch { scope.container.siteSettings.save(site.copy(blockingEnabled = null)) }
                }
            }, iconSize = 16.dp)
        })
    }
    Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EvoTextField(
            allow, { allow = it }, "example.com", Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
        )
        EvoButton("Allow", {
            val text = allow.trim().lowercase()
            val host = hostOf(if ("://" in text) text else "https://$text")
            if (host == null || '.' !in host) {
                scope.vm.message = UiMessage("Enter a site like example.com")
            } else {
                update { it.copy(allowlist = it.allowlist + host.removePrefix("www.")) }
                allow = ""
            }
        }, enabled = allow.isNotBlank())
    }

    if (adding) AddFilterList(onDismiss = { adding = false }) { name, url ->
        adding = false
        val list = CustomFilterList("custom-" + UUID.randomUUID(), name, url)
        scope.container.scope.launch {
            scope.container.settingsStore.update {
                it.copy(customFilterLists = it.customFilterLists + list, enabledFilterLists = it.enabledFilterLists + list.id)
            }
            blocker.updateNow()
        }
    }
}

@Composable
private fun AddFilterList(onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    EvoDialog("Add filter list", onDismiss, confirmText = "Add", onConfirm = {
        val address = url.trim()
        error = when {
            !address.startsWith("https://") -> "Use an https:// address"
            hostOf(address) == null -> "That address isn't valid"
            else -> null
        }
        if (error == null) onAdd(name.trim().ifEmpty { hostOf(address).orEmpty() }, address)
    }) {
        EvoTextField(name, { name = it }, "Name (optional)")
        Spacer(Modifier.height(8.dp))
        EvoTextField(url, { url = it }, "https://…/list.txt", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false))
        error?.let { Text(it, style = Evo.type.caption, color = Evo.colors.danger) }
    }
}

@Suppress("UnusedReceiverParameter")
@Composable
internal fun ColumnScope.SitePermissionSettings(settings: BrowserSettings, update: Update) {
    val scope = app
    val siteMap by scope.container.siteMap.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<String?>(null) }

    SectionHeader("Defaults for new sites")
    DefaultRow("Camera", settings.cameraDefault) { value -> update { it.copy(cameraDefault = value) } }
    DefaultRow("Microphone", settings.microphoneDefault) { value -> update { it.copy(microphoneDefault = value) } }
    DefaultRow("Location", settings.locationDefault) { value -> update { it.copy(locationDefault = value) } }

    SectionHeader("Sites with their own settings")
    val sites = siteMap.values.filter { !it.isDefault }.sortedBy { it.host }
    if (sites.isEmpty()) Note("None yet. Use the lock or shield in the toolbar to change settings for a site.")
    sites.forEach { site ->
        ListRow(site.host, subtitle = summary(site), glyph = Glyphs.Globe, onClick = { editing = site.host })
    }

    val host = editing
    val site = host?.let { siteMap[it] }
    if (host != null && site != null) {
        fun save(value: SiteSettings) {
            scope.container.scope.launch { scope.container.siteSettings.save(value) }
        }
        EvoSheet(host, onDismiss = { editing = null }) { dismiss ->
            SectionHeader(host)
            SiteChoice("Camera", site.camera) { save(site.copy(camera = it)) }
            SiteChoice("Microphone", site.microphone) { save(site.copy(microphone = it)) }
            SiteChoice("Location", site.location) { save(site.copy(location = it)) }
            SiteChoice("Protected media", site.protectedMedia) { save(site.copy(protectedMedia = it)) }
            ListRow("Clear cookies and data", glyph = Glyphs.Trash, onClick = {
                scope.container.engine.clearSiteData("https://$host/")
                scope.vm.message = UiMessage("Cleared data for $host")
                dismiss()
            })
            ListRow("Forget all settings for this site", glyph = Glyphs.Close, titleColor = Evo.colors.danger, onClick = {
                scope.container.scope.launch { scope.container.siteSettings.delete(host) }
                dismiss()
            })
        }
    }
}

@Composable
private fun DefaultRow(title: String, value: PermissionDecision, onChange: (PermissionDecision) -> Unit) {
    ChoiceRow(title, listOf(PermissionDecision.ASK, PermissionDecision.BLOCK), value, { if (it == PermissionDecision.ASK) "Ask" else "Block" }, onChange)
}

@Composable
private fun SiteChoice(title: String, value: PermissionDecision?, onChange: (PermissionDecision?) -> Unit) {
    Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = Evo.type.body, color = Evo.colors.text, modifier = Modifier.weight(1f))
        Chip("Default", value == null, { onChange(null) })
        Chip("Allow", value == PermissionDecision.ALLOW, { onChange(PermissionDecision.ALLOW) })
        Chip("Block", value == PermissionDecision.BLOCK, { onChange(PermissionDecision.BLOCK) })
    }
}

private fun summary(site: SiteSettings): String = listOfNotNull(
    "Blocking off".takeIf { site.blockingEnabled == false },
    "JavaScript off".takeIf { site.javaScript == false },
    site.camera?.let { "Camera ${it.label().lowercase()}" },
    site.microphone?.let { "Microphone ${it.label().lowercase()}" },
    site.location?.let { "Location ${it.label().lowercase()}" },
    site.zoomPercent?.let { "Text $it%" },
    "Desktop site".takeIf { site.desktopMode == true },
).joinToString(" · ").ifEmpty { "Custom settings" }
