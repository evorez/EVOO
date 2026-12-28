package `in`.evorez.browser.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.evorez.browser.blocker.FilterListCatalog
import `in`.evorez.browser.blocker.isSupportedFilterRule
import `in`.evorez.browser.blocking.BlockerManager
import `in`.evorez.browser.blocking.ListStatus
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.design.ButtonEmphasis
import `in`.evorez.browser.design.CARD_MARGIN
import `in`.evorez.browser.design.CheckRow
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoButton
import `in`.evorez.browser.design.EvoDialog
import `in`.evorez.browser.design.EvoIconButton
import `in`.evorez.browser.design.EvoPalette.Tiles
import `in`.evorez.browser.design.EvoSheet
import `in`.evorez.browser.design.EvoSwitch
import `in`.evorez.browser.design.EvoTextField
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.design.GroupBreak
import `in`.evorez.browser.design.ListRow
import `in`.evorez.browser.design.MenuRow
import `in`.evorez.browser.ui.Screen
import `in`.evorez.browser.ui.formatRelative
import `in`.evorez.browser.design.SectionHeader
import `in`.evorez.browser.design.cell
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
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
internal fun SearchSettings(settings: BrowserSettings, update: Update) {
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SearchEngine?>(null) }
    val selected = SearchEngines.selected(settings)

    SectionHeader("Search engine")
    SearchEngines.all(settings).forEach { engine ->
        CheckRow(
            engine.name,
            subtitle = engine.keyword?.let { "Type \"$it\" before a search to use it once" } ?: hostOf(engine.searchUrl),
            selected = engine.id == selected.id,
            onSelect = { update { it.copy(searchEngineId = engine.id) } },
            actions = {
                if (!engine.builtIn) {
                    EvoIconButton(Glyphs.Edit, "Edit ${engine.name}", { editing = engine }, iconSize = 16.dp)
                    EvoIconButton(Glyphs.Trash, "Delete ${engine.name}", {
                        update { it.copy(customSearchEngines = it.customSearchEngines.filterNot { e -> e.id == engine.id }) }
                    }, iconSize = 16.dp)
                }
            },
        )
    }
    ListRow("Add a search engine", titleColor = Evo.colors.accent, onClick = { adding = true })

    SectionHeader("Suggestions")
    SwitchRow(
        "History, bookmarks and open tabs", settings.localSuggestions, { on -> update { it.copy(localSuggestions = on) } },
        subtitle = "Stays on this device",
    )
    SwitchRow(
        "Search suggestions", settings.remoteSuggestions, { on -> update { it.copy(remoteSuggestions = on) } },
        subtitle = "Sends what you type to ${selected.name}. Never used in private tabs.",
    )

    SectionHeader("Results")
    SwitchRow(
        "Open searches in a new tab", settings.searchInNewTab, { on -> update { it.copy(searchInNewTab = on) } },
        subtitle = "Searches open beside the current tab",
    )

    if (adding || editing != null) {
        key(editing?.id ?: "new") {
            AddSearchEngine(onDismiss = { adding = false; editing = null }, onAdd = { engine ->
                update {
                    it.copy(
                        customSearchEngines = if (it.customSearchEngines.any { e -> e.id == engine.id }) {
                            it.customSearchEngines.map { e -> if (e.id == engine.id) engine else e }
                        } else {
                            it.customSearchEngines + engine
                        },
                        searchEngineId = engine.id,
                    )
                }
                adding = false
                editing = null
            }, existing = editing)
        }
    }
}

@Composable
private fun AddSearchEngine(onDismiss: () -> Unit, onAdd: (SearchEngine) -> Unit, existing: SearchEngine? = null) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var url by remember { mutableStateOf(existing?.searchUrl.orEmpty()) }
    var suggest by remember { mutableStateOf(existing?.suggestUrl.orEmpty()) }
    var keyword by remember { mutableStateOf(existing?.keyword.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    EvoDialog(if (existing == null) "Add search engine" else "Edit search engine", onDismiss, confirmText = if (existing == null) "Add" else "Save", onConfirm = {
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
                    id = existing?.id ?: ("custom-" + UUID.randomUUID()),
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

@Composable
internal fun PrivacySettings(settings: BrowserSettings, update: Update) {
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
        )
    }
    ListRow("Privacy dashboard", glyph = Glyphs.ShieldCheck, tile = Tiles.Blue, opensPage = true, onClick = {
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
    ListRow("Clear browsing data", titleColor = Evo.colors.danger, onClick = { clearing = true })
    SectionHeader("Clear when EVO starts fresh")
    ClearableData.entries.forEach { item ->
        SwitchRow(item.describe(), item in settings.clearOnExit, { on ->
            update { it.copy(clearOnExit = if (on) it.clearOnExit + item else it.clearOnExit - item) }
        })
    }
    Note("Cleared when EVO is opened after being closed, because Android doesn't reliably tell apps when they are being killed.")

    if (clearing) ClearDataSheet { clearing = false }

    // Secure DNS sits with the rest of privacy, under its own sections below.
    DnsSettings(settings, update)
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
        Row(Modifier.padding(start = 14.dp, end = 14.dp, top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            EvoButton("Cancel", dismiss, Modifier.weight(1f))
            EvoButton("Clear", {
                val since = if (hours == 0) 0L else System.currentTimeMillis() - hours * 3_600_000L
                val what = selected
                scope.container.scope.launch {
                    scope.vm.clearData(what, since)
                    scope.vm.message = UiMessage("Browsing data cleared")
                }
                dismiss()
            }, Modifier.weight(1f), emphasis = ButtonEmphasis.DANGER, enabled = selected.isNotEmpty())
        }
    }
}

@Composable
internal fun BlockingSettings(settings: BrowserSettings, update: Update) {
    val scope = app
    val blocker = scope.container.blocker
    val status by blocker.status.collectAsStateWithLifecycle()
    val updating by blocker.updating.collectAsStateWithLifecycle()
    val siteMap by scope.container.siteMap.collectAsStateWithLifecycle()
    val engine by blocker.engine.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var rules by remember(settings.userRules) { mutableStateOf(settings.userRules) }
    var allow by remember { mutableStateOf("") }
    // One list's detail at a time; the rows themselves stay one line each.
    var openSource by remember { mutableStateOf<String?>(null) }
    var showExceptions by remember { mutableStateOf(false) }
    var showLimits by remember { mutableStateOf(false) }

    fun setEnabled(id: String, on: Boolean) {
        scope.container.scope.launch {
            scope.container.settingsStore.update { it.copy(enabledFilterLists = if (on) it.enabledFilterLists + id else it.enabledFilterLists - id) }
            if (on) blocker.updateNow()
        }
    }

    // Unified summary (EVO-03): unique enforced rules, not downloaded lines —
    // a rule count is a coverage fact, never a protection score.
    val activeRules = engine.activeRuleCount
    val lastUpdated = status.values.filter { it.updatedAt > 0 }.maxOfOrNull { it.updatedAt } ?: 0L
    val builtInOn = FilterListCatalog.BASELINE in settings.enabledFilterLists
    val builtInStats = listOf(FilterListCatalog.BASELINE + "-ads", FilterListCatalog.BASELINE + "-trackers")
        .mapNotNull { engine.statsBySource[it] }
        .reduceOrNull { acc, stats -> acc + stats }
    val allowed = (settings.allowlist + siteMap.values.filter { it.blockingEnabled == false }.map { it.host }).sorted()

    fun sourceDetail(id: String, lines: Int, parsed: Int, skipped: Int) {
        Column(Modifier.cell().fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp)) {
            val state = status[id]
            when {
                state?.error != null -> DetailLine("Status", state.error, danger = true)
                state != null && state.updatedAt > 0 -> DetailLine("Status", "Up to date")
                id == FilterListCatalog.BASELINE -> DetailLine("Status", "Built into EVO")
                else -> DetailLine("Status", "Not downloaded yet")
            }
            if (lines > 0) DetailLine("Downloaded", "${"%,d".format(lines)} lines")
            if (parsed > 0) DetailLine("Rules parsed", "%,d".format(parsed))
            if (skipped > 0) DetailLine("Skipped (unsupported syntax)", "%,d".format(skipped))
            if (state != null && state.updatedAt > 0) DetailLine("Last updated", formatRelative(state.updatedAt))
            if (state?.error != null) {
                EvoButton(
                    "Try again", { blocker.updateList(id) }, Modifier.padding(top = 6.dp),
                    emphasis = ButtonEmphasis.PLAIN, glyph = Glyphs.Reload,
                )
            }
        }
    }

    ListRow(
        "Evo Adblocker",
        glyph = Glyphs.ShieldCheck,
        tile = Tiles.Red,
        value = if (activeRules > 0) "${"%,d".format(activeRules)} active rules" else "Preparing rules\u2026",
    )
    ListRow(
        "Protection level",
        glyph = Glyphs.ShieldCheck,
        value = settings.protection.label(),
        opensPage = true,
        onClick = { scope.nav.open(Screen.Settings("privacy")) },
    )
    ListRow(
        "Last successful update",
        glyph = Glyphs.Reload,
        value = if (lastUpdated > 0) formatRelative(lastUpdated) else "Not yet",
    )
    SwitchRow("Update automatically", settings.autoUpdateFilterLists, { on -> update { it.copy(autoUpdateFilterLists = on) } })
    ListRow(
        if (updating) "Updating\u2026" else "Update now", titleColor = Evo.colors.accent, enabled = !updating,
        onClick = { blocker.updateNow() },
    )
    ListRow(
        "Built-in rules",
        value = when {
            !builtInOn -> "Off"
            builtInStats != null -> "${"%,d".format(builtInStats.network + builtInStats.cosmetic)} rules"
            else -> "Preparing\u2026"
        },
        onClick = { openSource = if (openSource == FilterListCatalog.BASELINE) null else FilterListCatalog.BASELINE },
        trailing = { EvoSwitch(builtInOn, null, label = "Built-in rules") },
    )
    if (openSource == FilterListCatalog.BASELINE) {
        sourceDetail(
            FilterListCatalog.BASELINE, 0,
            (builtInStats?.network ?: 0) + (builtInStats?.cosmetic ?: 0),
            builtInStats?.unsupported ?: 0,
        )
    }
    ListRow(
        "How blocking works",
        glyph = Glyphs.Info,
        opensPage = true,
        onClick = { showLimits = true },
    )
    if (showLimits) {
        EvoDialog("How blocking works", onDismiss = { showLimits = false }, confirmText = "Done", onConfirm = { showLimits = false }) {
            Text(
                "EVO stops ad and tracker requests before they load, using the lists above plus " +
                    "rules that hide ad containers on the page.\n\n" +
                    "Limits worth knowing: matches are by pattern, so one useful request can " +
                    "occasionally be caught too — exceptions below fix that per site. Requests " +
                    "WebView cannot see (such as some live-stream segments) are not filtered, " +
                    "and WebSocket connections cannot be intercepted.\n\n" +
                    "Rule counts describe coverage, not a protection score.",
                style = Evo.type.body, color = Evo.colors.text,
            )
        }
    }

    SectionHeader("Filter lists")
    FilterListCatalog.lists.filter { it.url != null }.forEach { list ->
        val on = list.id in settings.enabledFilterLists
        val state = status[list.id]
        val stats = engine.statsBySource[list.id]
        ListRow(
            list.name,
            value = state?.error?.let { "Needs attention" }
                ?: if (on && state != null && state.updatedAt > 0) "${"%,d".format(state.ruleCount)} rules"
                else if (on) "Downloading\u2026" else null,
            onClick = { openSource = if (openSource == list.id) null else list.id },
            trailing = { EvoSwitch(on, null, label = list.name) },
        )
        if (openSource == list.id) {
            sourceDetail(
                list.id, state?.downloadedLines ?: 0,
                (stats?.network ?: 0) + (stats?.cosmetic ?: 0),
                stats?.unsupported ?: 0,
            )
        }
    }
    SectionHeader("Your lists")
    settings.customFilterLists.forEach { list ->
        val on = list.id in settings.enabledFilterLists
        val state = status[list.id]
        val stats = engine.statsBySource[list.id]
        ListRow(
            list.name,
            value = state?.error?.let { "Needs attention" }
                ?: if (on && state != null && state.updatedAt > 0) "${"%,d".format(state.ruleCount)} rules"
                else if (on) "Downloading\u2026" else null,
            onClick = { openSource = if (openSource == list.id) null else list.id },
            trailing = {
                EvoSwitch(on, null, label = list.name)
                EvoIconButton(Glyphs.Trash, "Remove ${list.name}", {
                    update { s -> s.copy(customFilterLists = s.customFilterLists - list, enabledFilterLists = s.enabledFilterLists - list.id) }
                    blocker.delete(list.id)
                }, iconSize = 16.dp)
            },
        )
        if (openSource == list.id) {
            sourceDetail(
                list.id, state?.downloadedLines ?: 0,
                (stats?.network ?: 0) + (stats?.cosmetic ?: 0),
                stats?.unsupported ?: 0,
            )
        }
    }
    ListRow("Add a list by address", titleColor = Evo.colors.accent, onClick = { adding = true })

    SectionHeader("Your rules")
    EvoTextField(rules, { rules = it.take(20_000) }, "Your filter rules", Modifier.cell(), singleLine = false, plain = true)
    Row(Modifier.padding(horizontal = CARD_MARGIN, vertical = 8.dp)) {
        EvoButton("Save rules", {
            val lines = rules.lines()
            val kept = lines.filter { line -> line.isBlank() || isSupportedFilterRule(line) }
            val cleaned = kept.joinToString("\n").trim()
            rules = cleaned
            update { it.copy(userRules = cleaned) }
            val removed = lines.size - kept.size
            scope.vm.message = UiMessage(if (removed > 0) "Rules saved \u00B7 $removed unsupported removed" else "Rules saved")
        }, Modifier.weight(1f), enabled = rules.trim() != settings.userRules)
    }

    ListRow(
        "Allowed sites",
        glyph = Glyphs.ShieldOff,
        value = if (allowed.isEmpty()) null else "${allowed.size}",
        opensPage = true,
        onClick = { showExceptions = !showExceptions },
    )
    if (showExceptions) {
        if (allowed.isEmpty()) {
            Column(Modifier.cell().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text("None yet. Use the lock or shield in the address bar to change settings for a site.", style = Evo.type.caption, color = Evo.colors.textMuted)
            }
        }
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
        Row(Modifier.cell().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            EvoTextField(
                allow, { allow = it }, "example.com", Modifier.weight(1f), plain = true,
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
            }, emphasis = ButtonEmphasis.PLAIN, enabled = allow.isNotBlank())
        }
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

/** One label/value line inside a list's expanded detail. */
@Composable
private fun DetailLine(label: String, value: String, danger: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Evo.type.caption, color = Evo.colors.textMuted, modifier = Modifier.weight(1f))
        Text(
            value,
            style = Evo.type.caption,
            color = if (danger) Evo.colors.danger else Evo.colors.text,
            maxLines = 2,
        )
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

@Composable
internal fun SitePermissionSettings(settings: BrowserSettings, update: Update) {
    val scope = app
    val siteMap by scope.container.siteMap.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<String?>(null) }

    SectionHeader("Defaults for new sites")
    DefaultRow("Camera", settings.cameraDefault) { value -> update { it.copy(cameraDefault = value) } }
    DefaultRow("Microphone", settings.microphoneDefault) { value -> update { it.copy(microphoneDefault = value) } }
    DefaultRow("Location", settings.locationDefault) { value -> update { it.copy(locationDefault = value) } }

    SectionHeader("Sites with their own settings")
    val sites = siteMap.values.filter { !it.isDefault }.sortedBy { it.host }
    if (sites.isEmpty()) Note("None yet. Use the lock or shield in the addressBar to change settings for a site.")
    sites.forEach { site ->
        ListRow(site.host, subtitle = summary(site), opensPage = true, onClick = { editing = site.host })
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
            GroupBreak()
            ListRow("Clear cookies and data", titleColor = Evo.colors.danger, onClick = {
                scope.container.engine.clearSiteData("https://$host/", scope.vm.profileKindForId(settings.activeProfileId))
                scope.vm.message = UiMessage("Cleared data for $host")
                dismiss()
            })
            ListRow("Forget all settings for this site", titleColor = Evo.colors.danger, onClick = {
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
    MenuRow(title, listOf(null, PermissionDecision.ALLOW, PermissionDecision.BLOCK), value, { it?.label() ?: "Default" }, onChange)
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
