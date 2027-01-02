package `in`.evorez.browser.browser

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Looper
import android.util.Base64
import android.view.View
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import `in`.evorez.browser.AppContainer
import `in`.evorez.browser.blocker.BlockCategory
import `in`.evorez.browser.blocking.Cosmetics
import `in`.evorez.browser.blocking.PageContext
import `in`.evorez.browser.blocking.RequestFilter
import `in`.evorez.browser.blocking.ShieldGuard
import `in`.evorez.browser.privacy.PublicSuffixList
import `in`.evorez.browser.dns.EncryptedDns
import `in`.evorez.browser.downloads.DangerousFiles
import `in`.evorez.browser.downloads.FileNames
import `in`.evorez.browser.engine.ContextTarget
import `in`.evorez.browser.engine.DownloadRequest
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.engine.FileChooserRequest
import `in`.evorez.browser.engine.HttpAuthRequest
import `in`.evorez.browser.engine.InterceptDecision
import `in`.evorez.browser.engine.JsDialogRequest
import `in`.evorez.browser.engine.JsDialogType
import `in`.evorez.browser.engine.MediaState
import `in`.evorez.browser.engine.PageError
import `in`.evorez.browser.engine.PageErrorKind
import `in`.evorez.browser.engine.PageState
import `in`.evorez.browser.engine.PermissionPrompt
import `in`.evorez.browser.engine.ProfileKind
import `in`.evorez.browser.model.ProfileInfo
import `in`.evorez.browser.engine.ResourceRequest
import `in`.evorez.browser.engine.SessionConfig
import `in`.evorez.browser.engine.SessionDelegate
import `in`.evorez.browser.engine.WebPermission
import `in`.evorez.browser.engine.webview.UserAgents
import `in`.evorez.browser.model.Bookmark
import `in`.evorez.browser.model.ClearableData
import `in`.evorez.browser.model.HttpsMode
import `in`.evorez.browser.model.MAX_TABS
import `in`.evorez.browser.model.PermissionDecision
import `in`.evorez.browser.model.SiteSettings
import `in`.evorez.browser.model.ThemeId
import `in`.evorez.browser.model.UserAgentProfile
import `in`.evorez.browser.model.hostOf
import `in`.evorez.browser.passwords.PasswordScripts
import `in`.evorez.browser.passwords.PasswordGate
import `in`.evorez.browser.passwords.PasswordVault
import `in`.evorez.browser.navigation.ExternalSchemes
import `in`.evorez.browser.navigation.NEW_TAB_URL
import `in`.evorez.browser.navigation.Omnibox
import `in`.evorez.browser.navigation.OmniboxResult
import `in`.evorez.browser.navigation.SchemeAction
import `in`.evorez.browser.navigation.SearchEngines
import `in`.evorez.browser.navigation.UrlDisplay
import `in`.evorez.browser.privacy.EffectivePolicy
import `in`.evorez.browser.privacy.HttpsPolicy
import `in`.evorez.browser.privacy.ProtectionPolicy
import `in`.evorez.browser.privacy.TrackingParams
import `in`.evorez.browser.privacy.UpgradeTracker
import `in`.evorez.browser.reader.ArticleExtractor
import `in`.evorez.browser.tabs.LiveSession
import `in`.evorez.browser.tabs.SplitOrientation
import `in`.evorez.browser.tabs.SplitPaneId
import `in`.evorez.browser.tabs.SplitPolicy
import `in`.evorez.browser.tabs.SplitState
import `in`.evorez.browser.tabs.SessionVisibility
import `in`.evorez.browser.tabs.visibleTabIds
import `in`.evorez.browser.tabs.SuspensionPolicy
import `in`.evorez.browser.tabs.Tab
import `in`.evorez.browser.tabs.TabGroup
import `in`.evorez.browser.tabs.TabReducer
import `in`.evorez.browser.tabs.ProfileTabs
import `in`.evorez.browser.tabs.TabsState
import `in`.evorez.browser.wallet.WalletManager
import `in`.evorez.browser.wallet.WalletProviderScript
import `in`.evorez.browser.wallet.walletSuffixForTab
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener

/** What only the activity can do for the browser. */
interface ActivityBridge {
    fun requestPermissions(permissions: List<String>, result: (Set<String>) -> Unit)
    fun chooseFiles(request: FileChooserRequest): Boolean
    fun launch(intent: Intent): Boolean
    fun ensureNotificationPermission()
}

class Fullscreen(val session: EngineSession, val view: View, val exit: () -> Unit)

/**
 * Owns the tabs, their engine sessions and every navigation decision. Lives as long
 * as the activity's ViewModel store; all engine calls happen on the main thread.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class BrowserViewModel @Inject constructor(
    application: Application,
    private val container: AppContainer,
) : AndroidViewModel(application), SessionDelegate {
    val engine = container.engine
    private val walletContext: Application = application

    /** EVO2-18: saved logins, encrypted on-device; unlocked behind a system prompt. */
    val passwords: PasswordVault = PasswordVault(application)

    /** EVO4-18: the 4-digit PIN gate over the vault (never holds credentials). */
    val passwordGate: PasswordGate = PasswordGate(application)

    /** The session whose page showed a password field and may be offered a fill. */
    var passwordOffer by mutableStateOf<EngineSession?>(null)
        private set
    // ---- Per-profile wallets (Phase 13 isolation) ----
    // Each browser profile gets its own WalletManager and storage partition:
    // vault file, prefs (hosts, accounts, tokens, history, settings) and the
    // pending-request list are all partition-scoped. Normal keeps the legacy
    // partition (suffix ""), so pre-isolation wallets are preserved in place
    // and never assigned to a named profile. Private tabs get no wallet.
    private val walletsBySuffix = mutableMapOf<String, WalletManager>()

    private fun walletForSuffix(suffix: String): WalletManager =
        synchronized(walletsBySuffix) {
            walletsBySuffix.getOrPut(suffix) {
                WalletManager(walletContext, container.scope, suffix)
            }
        }

    fun walletForTab(tab: Tab): WalletManager? =
        walletSuffixForTab(tab.profileId, tab.isPrivate, profilesSupported)
            ?.let { walletForSuffix(it) }

    /**
     * The built-in EVM wallet (Brave-style) of the currently selected tab's
     * profile: keys stay on-device, sites only ever ask. Settings and the
     * approval sheet read this, so they always act on the profile the user
     * is browsing in. Null when that profile has no wallet — private tabs,
     * or named profiles on engines without profile stores (fail closed:
     * never another profile's vault).
     */
    val wallet: WalletManager?
        get() {
            val selected = mutableTabs.value.selected
            val suffix = if (selected != null) {
                walletSuffixForTab(selected.profileId, selected.isPrivate, profilesSupported)
            } else {
                walletSuffixForTab(activeProfileId(), isPrivate = false, profilesSupported)
            }
            return suffix?.let { walletForSuffix(it) }
        }

    /** Why the active profile has no wallet (Settings copy); null when it has one. */
    fun walletUnavailableMessage(): String? {
        val selected = mutableTabs.value.selected
        val profileId = selected?.profileId ?: activeProfileId()
        val isPrivate = selected?.isPrivate ?: false
        return when {
            walletSuffixForTab(profileId, isPrivate, profilesSupported) != null -> null
            isPrivate -> "Private tabs never get a wallet. " +
                "Switch to a regular tab to use Evo Wallet."
            else -> "This device's browser engine doesn't support separate profile " +
                "stores, so EVO won't share another profile's wallet here. " +
                "Switch to the main profile to use its wallet."
        }
    }

    private fun invalidateWalletSession(session: EngineSession) {
        val managers = synchronized(walletsBySuffix) { walletsBySuffix.values.toList() }
        managers.forEach { it.invalidateSession(session) }
    }
    private val files = SessionFiles(application)
    private val omnibox = Omnibox()
    private val filter = RequestFilter({ container.blocker.engine.value })

    init {
    }
    private val cosmetics = Cosmetics()
    private val upgrades = UpgradeTracker()

    private val mutableTabs = MutableStateFlow(TabsState())
    val tabs: StateFlow<TabsState> = mutableTabs.asStateFlow()

    private val sessions = LinkedHashMap<String, EngineSession>()
    private val tabIds = HashMap<EngineSession, String>()
    private val pages = ConcurrentHashMap<EngineSession, PageContext>()
    private val savedStates = HashMap<String, Pair<String, ByteArray>>()

    /** When each tab was last on screen, for giving up the memory of forgotten ones. */
    private val leftAt = HashMap<String, Long>()

    private val mutableSession = MutableStateFlow<EngineSession?>(null)
    val session: StateFlow<EngineSession?> = mutableSession.asStateFlow()

    /** The session of the split browser's inactive pane, hosted beside the active one. */
    private val mutableSecondarySession = MutableStateFlow<EngineSession?>(null)
    val secondarySession: StateFlow<EngineSession?> = mutableSecondarySession.asStateFlow()

    /**
     * Both split-pane sessions as ONE value. Publishing the primary and the
     * secondary through two flows let a recomposition run while both panes
     * still pointed at the same session (activate sets the primary first),
     * so one WebView was hosted by two panes at once — the split browser
     * could freeze or crash when a pane (e.g. its profile chip) was tapped.
     * The split UI reads only this pair, which is published complete.
     */
    private val mutableSplitSessions = MutableStateFlow<Pair<EngineSession?, EngineSession?>>(null to null)
    val splitSessions: StateFlow<Pair<EngineSession?, EngineSession?>> = mutableSplitSessions.asStateFlow()

    private fun publishSplitSessions() {
        mutableSplitSessions.value = mutableSession.value to mutableSecondarySession.value
    }

    /** The two split panes, or null while the browser is single-pane. */
    val split: StateFlow<SplitState?> = mutableTabs
        .map { it.split }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val page: StateFlow<PageState> = mutableSession.flatMapLatest { it?.state ?: flowOf(PageState()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PageState())

    /** Bumped whenever a request is blocked, so counters refresh. */
    val blockedTick = MutableStateFlow(0)

    val thumbnails = mutableStateMapOf<String, Bitmap>()
    private var lastThumbnailAt = 0L
    val prompts = mutableStateListOf<Prompt>()
    var message by mutableStateOf<UiMessage?>(null)

    var fullscreen by mutableStateOf<Fullscreen?>(null)
        private set

    /**
     * FIX-04: the destination of the selected tab's just-accepted navigation,
     * from tap time until the engine reports the page started. The address
     * bar shows progress while this is set, so a tap never sits on the old
     * page/homepage staring at a finished spinner during DNS/TLS/TTFB.
     */
    var navigatingTo by mutableStateOf<String?>(null)
        private set

    /** How far the addressBar has tucked away: 0 is fully shown, 1 the reading state. */
    var toolbarCollapse by mutableFloatStateOf(0f)
        private set

    /** Whether [toolbarCollapse] is following the finger, rather than a state to animate to. */
    var toolbarTracking by mutableStateOf(false)
        private set

    /**
     * Bumps on every reveal-direction scroll (the page scrolling back up),
     * even when the bar is already fully shown and [toolbarCollapse] cannot
     * move. Fullscreen mode watches this to lock a tapped-open bar open.
     */
    var toolbarRevealTick by mutableStateOf(0)
        private set
    private val collapsedState = derivedStateOf { GesturePolicy.settlesCollapsed(toolbarCollapse) }
    var toolbarCollapsed: Boolean
        get() = collapsedState.value
        set(value) = settleToolbar(value)
    private var settleJob: Job? = null

    /** The addressBar has shrunk to a dot, and stays one until it is opened again. */
    var toolbarMinimized by mutableStateOf(false)

    /** The home-screen widget asked for the search editor; consumed by the browser screen. */
    var searchFocusRequested by mutableStateOf(false)

    /** What pages are asked to draw at, set by the activity from the display it is on. */
    var frameRate: Float? = null
        set(value) {
            if (field == value) return
            field = value
            sessions.forEach { (id, session) ->
                val tab = mutableTabs.value.tab(id) ?: return@forEach
                pages[session]?.let { session.configure(configFor(tab, it.policy)) }
            }
        }

    var pullDistance by mutableFloatStateOf(0f)
        private set
    var contextTarget by mutableStateOf<Pair<EngineSession, ContextTarget>?>(null)
    var restored by mutableStateOf(false)
        private set
    val readerAvailable = mutableStateMapOf<String, Boolean>()

    /** Errors EVO shows itself (HTTPS-only, renderer crash), keyed by tab. */
    val ownErrors = mutableStateMapOf<String, PageError>()

    /** Tabs whose first page was entered from the new-tab page, so Back returns there. */
    val fromHome = mutableStateMapOf<String, Boolean>()

    private val httpsFallbacks = HashMap<String, String>()
    private val httpAllowedHosts = HashSet<String>()
    private val popupOpeners = HashMap<EngineSession, String>()

    private val navigationPolicy by lazy {
        NavigationPolicy<EngineSession>(
            pages = pages,
            ownErrors = ownErrors,
            httpAllowedHosts = httpAllowedHosts,
            popupOpeners = popupOpeners,
            tabIds = tabIds,
            tabFor = ::tabFor,
            prepare = ::prepare,
            policyFor = ::policyFor,
            configFor = ::configFor,
            load = ::load,
            stopSession = { it.stop() },
            configureSession = { session, config -> session.configure(config) },
            openExternal = ::askExternal,
            announce = { message = UiMessage(it) },
            matchPopup = { url, opener ->
                val matched = container.blocker.engine.value.matchPopup(url, opener)
                matched != null
            },
            countAdBlocked = { count(it, BlockCategory.ADS) },
            // FIX-04: reflect an accepted destination immediately — the tab's
            // URL (and title reset) flip at tap time, and the address bar
            // shows progress from that instant, not from first response.
            onNavigationAccepted = { session, tabId, url ->
                if (url != "about:blank") {
                    mutableTabs.update { TabReducer.update(it, tabId, url = url, title = "") }
                }
                if (session === mutableSession.value) navigatingTo = url
            },
            closeTabLater = { id ->
                viewModelScope.launch(Dispatchers.Main) {
                    closeTab(id, announce = false)
                    message = UiMessage("Popup blocked")
                }
            },
        )
    }
    private val uncommittedPopups = HashSet<EngineSession>()
    private val dialogCounts = HashMap<EngineSession, Int>()
    private val suppressedDialogs = HashSet<EngineSession>()

    private val pendingAds = AtomicLong()
    private val pendingTrackers = AtomicLong()
    private val pendingUpgrades = AtomicLong()

    // The activity while one is attached; detach() puts the application back.
    @SuppressLint("StaticFieldLeak")
    private var hostContext: Context = application
    private var bridge: ActivityBridge? = null
    private var started = false
    private var pendingIntent: Intent? = null

    private val settings get() = container.settings

    init {
        engine.serviceWorkerInterceptor = ::interceptServiceWorker
        viewModelScope.launch { container.settingsOrNull.filterNotNull().drop(1).collect { reconfigureAll() } }
        // A profile switch made anywhere (settings, reset) re-points the visible tabs.
        // While split is showing the panes own the selection, though: pane
        // switches update both stores themselves, and re-selecting the target
        // profile's latest tab here (it belongs to no pane) would make the
        // syncSplitWithSelection backstop tear the split down. The settings
        // flow can also deliver inline, mid-pane-switch, so this guard must
        // not depend on ordering.
        viewModelScope.launch {
            container.settingsOrNull.filterNotNull().map { it.activeProfileId }.distinctUntilChanged().drop(1).collect {
                val valid = activeProfileId()
                if (mutableTabs.value.activeProfileId != valid) {
                    mutableTabs.update { state ->
                        state.copy(
                            activeProfileId = valid,
                            selectedNormalId = if (splitState != null) {
                                state.selectedNormalId
                            } else {
                                state.tabsOf(false)
                                    .filter { tab -> tab.profileId == valid }.lastOrNull()?.id
                            },
                        )
                    }
                    activate()
                }
            }
        }
        viewModelScope.launch { container.siteMap.drop(1).collect { reconfigureAll() } }
        viewModelScope.launch { container.blocker.engine.drop(1).collect { sessions.values.forEach(::installCosmetics); sessions.values.forEach(::installShieldGuard) } }
        viewModelScope.launch { mutableTabs.debounce(700).collect(::saveSession) }
        // Turning tab restore off forgets the saved tabs straight away, not at the next start.
        viewModelScope.launch {
            container.settingsOrNull.filterNotNull().map { it.restoreTabs }.distinctUntilChanged().drop(1).collect { restore ->
                if (restore) saveSession(mutableTabs.value) else files.clear()
            }
        }
        // Opening a tab commits the closed ones, so an Undo offered before would do nothing.
        viewModelScope.launch { mutableTabs.collect { if (it.undoStack.isEmpty()) withdrawUndo() } }
        viewModelScope.launch {
            while (true) {
                delay(3_000)
                flushStats()
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(IDLE_CHECK_MILLIS)
                suspendIdle()
            }
        }
        viewModelScope.launch { container.downloads.messages.collect { message = UiMessage(it) } }
    }

    // ---- Lifecycle ----

    fun attach(context: Context, activityBridge: ActivityBridge) {
        hostContext = context
        bridge = activityBridge
        sessions.values.forEach { it.attachTo(context) }
    }

    fun detach(activityBridge: ActivityBridge) {
        if (bridge !== activityBridge) return
        bridge = null
        hostContext = getApplication()
        sessions.values.forEach { it.attachTo(hostContext) }
        fullscreen = null
    }

    /** Restores the previous session once. [freshTask] is false when recreated after process death. */
    fun start(freshTask: Boolean, intent: Intent?) {
        if (intent != null) pendingIntent = intent
        if (started) {
            pendingIntent?.let { pendingIntent = null; handleIntent(it) }
            return
        }
        started = true
        viewModelScope.launch {
            val current = container.settingsStore.current()
            // Profiles deleted last run, while the engine still held them, go now.
            if (current.pendingProfileDeletes.isNotEmpty()) {
                val cleared = current.pendingProfileDeletes.filter { engine.deleteProfileStore(it) }
                if (cleared.isNotEmpty()) {
                    container.updateSettings { it.copy(pendingProfileDeletes = it.pendingProfileDeletes - cleared.toSet()) }
                }
            }
            if (freshTask && current.clearOnExit.isNotEmpty()) clearData(current.clearOnExit)
            val saved = if (current.restoreTabs) withContext(Dispatchers.IO) { files.load() } else null
            if (!current.restoreTabs) files.clear()
            var state = saved ?: TabsState()
            val restoredProfile = current.activeProfileId.takeIf { id -> current.profiles.any { it.id == id } } ?: ""
            state = state.copy(activeProfileId = restoredProfile)
            if (state.tabsOf(false).none { it.id == state.selectedNormalId }) {
                state = state.copy(
                    selectedNormalId = state.tabsOf(false).filter { it.profileId == restoredProfile }.lastOrNull()?.id,
                )
            }
            if (ClearableData.HISTORY in current.clearOnExit && freshTask) state = TabReducer.clearRecentlyClosed(state)
            if (state.normalTabs.isEmpty()) state = TabReducer.open(state, newTabModel(NEW_TAB_URL, private = false))
            mutableTabs.value = state
            val ids = state.normalTabs.map { it.id }
            viewModelScope.launch {
                ids.forEach { id -> withContext(Dispatchers.IO) { files.loadThumbnail(id) }?.let { thumbnails[id] = it } }
            }
            // Give the filter engine a moment so the first restored page is protected too,
            // and let EVO's DNS routing apply so it can't go out another way.
            withTimeoutOrNull(3_000) { container.dns.awaitApplied(current) }
            withTimeoutOrNull(2_500) { container.blocker.ready.await() }
            (container.dns.state.value as? EncryptedDns.State.Failed)?.let {
                message = UiMessage("EVO's encrypted DNS couldn't start, so Android's DNS is used")
            }
            restored = true
            pendingIntent?.let { pendingIntent = null; handleIntent(it) }
            activate()
        }
    }

    fun handleIntent(intent: Intent) {
        if (!restored) {
            pendingIntent = intent
            return
        }
        // Recreation from recents re-delivers the original intent; do not open it twice.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val input = when (intent.action) {
            Intent.ACTION_VIEW -> IntentInputs.fromView(intent.data?.toString())
            Intent.ACTION_SEND -> IntentInputs.fromSend(intent.getStringExtra(Intent.EXTRA_TEXT))
            Intent.ACTION_WEB_SEARCH -> IntentInputs.fromSearch(intent.getStringExtra("query"))
            else -> null
        } ?: return
        val result = omnibox.classify(input, SearchEngines.all(settings), SearchEngines.selected(settings))
        when (result) {
            is OmniboxResult.Search -> openExternalUrl(result.url)
            is OmniboxResult.Navigate ->
                if (result.url.startsWith("http://", true) || result.url.startsWith("https://", true) || result.url == "about:blank") {
                    openExternalUrl(result.url)
                }
            else -> Unit
        }
    }

    private fun openExternalUrl(url: String) {
        val state = mutableTabs.value
        val selected = state.selected
        val id = if (selected != null && !selected.isPrivate && UrlDisplay.isNewTab(selected.url) && sessions[selected.id] == null) {
            load(url, selected.id)
            selected.id
        } else {
            newTab(url, private = false)
        }
        if (id != null) mutableTabs.update { TabReducer.setFromOutside(it, id, true) }
    }

    /** Saves the tab list once it has been restored, unless tabs aren't to be kept. */
    private fun saveSession(state: TabsState) {
        if (restored && settings.restoreTabs) files.save(state)
    }

    fun onStop(playingInBackground: Boolean) {
        captureThumbnail()
        saveSession(mutableTabs.value)
        sessions.forEach { (id, session) ->
            val tab = mutableTabs.value.tab(id) ?: return@forEach
            if (settings.restoreTabs && !tab.isPrivate && !UrlDisplay.isNewTab(tab.url)) {
                session.saveState()?.let { files.saveState(id, tab.url, it) }
            }
            val playing = session.state.value.media.playing
            if (playing && !playingInBackground) session.sendMediaCommand("pause")
            session.setActive(playing && playingInBackground)
        }
        viewModelScope.launch(Dispatchers.IO) { engine.flush() }
        viewModelScope.launch { flushStats() }
    }

    fun onStart() {
        // Resume everything on screen — the selection and, in split view,
        // the other pane too — not just the selected tab's session.
        applySessionVisibility()
    }

    fun onTrimMemory() {
        val protectedIds = splitTabIds()
        sessions.keys.filter { it != mutableTabs.value.selectedId && it !in protectedIds && it !in blobReadTabs }
            .filter { sessions[it]?.state?.value?.media?.playing != true }
            .forEach { release(it, keepState = true) }
    }

    override fun onCleared() {
        sessions.values.toList().forEach {
            invalidateWalletSession(it)
            it.destroy()
        }
        sessions.clear()
        engine.serviceWorkerInterceptor = null
    }

    // ---- Tabs ----

    private fun newId() = UUID.randomUUID().toString()

    private fun newTabModel(url: String, private: Boolean, openerId: String? = null): Tab {
        val now = System.currentTimeMillis()
        return Tab(
            newId(), url, isPrivate = private, openerId = openerId, createdAt = now, lastActiveAt = now,
            profileId = activeProfileId(),
        )
    }

    // ---- Profiles ----

    /** Profiles need the engine's multi-profile support; without it they stay hidden. */
    val profilesSupported: Boolean get() = engine.capabilities.privateProfiles

    /** The profile being browsed, or the built-in one when the stored id is unknown. */
    fun activeProfileId(): String {
        val current = settings
        return current.activeProfileId.takeIf { id -> current.profiles.any { it.id == id } } ?: ""
    }

    fun switchProfile(id: String) {
        if (!profilesSupported) return
        val target = settings.profiles.firstOrNull { it.id == id }?.id ?: return
        if (target == activeProfileId() && !mutableTabs.value.privateMode) return
        if (splitState != null) {
            // Profile switching is disabled while split view is on: each
            // pane keeps the profile it was opened with. Routing a global
            // switch into a pane crashed the split browser, so refuse here
            // as a backstop for every remaining caller.
            message = UiMessage("Close split view to switch profiles")
            return
        }
        captureThumbnail()
        container.updateSettings { it.copy(activeProfileId = target) }
        mutableTabs.update { ProfileTabs.switchTo(it, target) }
        activate()
    }

    /** Registers a fresh profile; its engine store is created on first use. */
    fun createProfile(name: String): String? {
        if (!profilesSupported) return null
        val clean = cleanProfileName(name)
        if (clean.isEmpty()) return null
        val id = "evo-" + newId()
        container.updateSettings { it.copy(profiles = it.profiles + ProfileInfo(id, clean)) }
        return id
    }

    fun renameProfile(id: String, name: String) {
        if (id.isEmpty()) return
        val clean = cleanProfileName(name)
        if (clean.isEmpty()) return
        container.updateSettings { current ->
            current.copy(profiles = current.profiles.map { if (it.id == id) it.copy(name = clean) else it })
        }
    }

    /**
     * Deletes a profile for good: its tabs and sessions go first (the engine refuses a
     * profile with living WebViews), then its database files, then the engine profile.
     * When the engine cannot delete yet (the profile was loaded this run), the store name
     * is remembered and retried on the next start.
     */
    fun deleteProfile(id: String) {
        if (id.isEmpty() || !profilesSupported) return
        if (settings.profiles.none { it.id == id }) return
        if (activeProfileId() == id) switchProfile("")
        captureThumbnail()
        mutableTabs.value.tabs.filter { it.profileId == id && !it.isPrivate }
            .forEach { release(it.id, keepState = false) }
        mutableTabs.update { ProfileTabs.removed(it, id) }
        container.profileDatabases.deleteFiles(id)
        val gone = engine.deleteProfileStore(id)
        container.updateSettings { current ->
            current.copy(
                profiles = current.profiles.filterNot { it.id == id },
                activeProfileId = if (current.activeProfileId == id) "" else current.activeProfileId,
                pendingProfileDeletes = if (gone) current.pendingProfileDeletes - id else (current.pendingProfileDeletes + id).distinct(),
            )
        }
        releaseOrphans()
        activate()
    }

    fun profileKindForId(profileId: String): ProfileKind =
        profileKindForTab(profileId, isPrivate = false, profilesSupported = profilesSupported)

    private fun profileKindFor(tab: Tab): ProfileKind =
        profileKindForTab(tab.profileId, tab.isPrivate, profilesSupported)

    /** The kind of the tab on screen, for engine calls scoped to its profile. */
    fun currentProfileKind(): ProfileKind =
        mutableTabs.value.selected?.let { profileKindFor(it) } ?: profileKindForId(activeProfileId())

    // ---- Split browser ----
    //
    // Two panes show two tabs at once. The active pane always mirrors into
    // TabsState.selected, so everything that drives the selected tab (address
    // bar, back/forward, site sheet, privacy, wallet) works unchanged; the
    // other pane is hosted in [secondarySession]. A pane's profile is its tab's
    // profile, so cookies and storage stay isolated by the engine's stores —
    // never by sharing one. Split needs MULTI_PROFILE for same-profile panes
    // too: two sessions from one store are fine, but profile panes are not
    // faked on devices without it.

    val splitState: SplitState? get() = mutableTabs.value.split

    /** Tabs shown in a pane: sessions the suspension policy must never take away. */
    private fun splitTabIds(): Set<String> =
        splitState?.let { setOf(it.firstTabId, it.secondTabId) } ?: emptySet()

    /**
     * Resumes the sessions of the tabs currently on screen and pauses the
     * rest (playing media keeps running, as tab switches have always
     * allowed). The one rule both panes live by: visible means running,
     * focused or not — so touching one pane can never freeze the other.
     */
    /** FIX-14: tabs whose page is being read for a blob download right now;
     *  their sessions are never suspended mid-read. */
    private val blobReadTabs = mutableSetOf<String>()

    private fun applySessionVisibility() {
        val visible = splitState?.visibleTabIds(mutableTabs.value.selectedId)
            ?: mutableTabs.value.selectedId?.let { setOf(it) } ?: emptySet()
        sessions.forEach { (id, session) ->
            session.setActive(SessionVisibility.shouldRun(id, visible, session.state.value.media.playing))
        }
    }

    /** Enters split with the current tab in the first pane and [secondTabId] in the second. */
    fun enterSplit(secondTabId: String, preferSideBySide: Boolean) {
        val state = mutableTabs.value
        val first = state.selected ?: return
        val second = state.tab(secondTabId) ?: return
        if (second.id == first.id) return
        // EVO4-14: split itself does not need separate WebView profiles —
        // two default-profile WebViews run side by side perfectly well
        // (shared cookies/storage between panes, as in every two-pane
        // browser on an older WebView). The blanket profilesSupported
        // refusal made split fail completely on such devices. Only panes
        // that would NEED a private or named-profile session are refused.
        if (!profilesSupported && (first.isPrivate || second.isPrivate || first.profileId.isNotEmpty() || second.profileId.isNotEmpty())) {
            message = UiMessage("Split view with profiles needs a newer Android System WebView")
            return
        }
        mutableTabs.update {
            it.copy(
                split = SplitState(
                    firstTabId = first.id,
                    secondTabId = second.id,
                    orientation = if (preferSideBySide) SplitOrientation.SIDE_BY_SIDE else SplitOrientation.STACKED,
                ),
            )
        }
        activate()
        ensureSecondarySession()
        // The tab picked from the overview becomes the active pane.
        if (mutableTabs.value.selectedId == first.id) activatePaneTab(second.id)
    }

    /** Side by side on a landscape window, stacked on a portrait one. */
    fun splitPrefersSideBySide(): Boolean =
        getApplication<Application>().resources.displayMetrics.let { it.widthPixels >= it.heightPixels }

    /** Opens [url] (or a fresh tab) in the second pane, beside whatever is showing. */
    fun openInSplit(url: String, preferSideBySide: Boolean) {
        val id = newSplitTab(url, mutableTabs.value.selected ?: return)
        enterSplit(id, preferSideBySide)
    }

    /** Creates a tab for a pane of [like], in that tab's profile and mode. */
    private fun newSplitTab(url: String, like: Tab): String {
        val target = if (UrlDisplay.isNewTab(url)) NEW_TAB_URL else prepare(url)
        val tab = newTabModel(target, like.isPrivate).copy(profileId = like.profileId)
        mutableTabs.update { TabReducer.open(it, tab, select = false) }
        return tab.id
    }

    /** Leaves split; [keepTabId] (the other pane's tab) becomes the selection. */
    fun exitSplit(keepTabId: String? = null) {
        val state = mutableTabs.value
        val split = state.split ?: return
        val keep = keepTabId?.let { state.tab(it) } ?: state.tab(split.activeTabId) ?: return
        captureThumbnail()
        mutableTabs.update { it.copy(split = null) }
        if (keep.isPrivate != mutableTabs.value.privateMode) {
            mutableTabs.update { TabReducer.setMode(it, keep.isPrivate) }
        }
        if (!keep.isPrivate && keep.profileId != activeProfileId()) {
            container.updateSettings { it.copy(activeProfileId = keep.profileId) }
            mutableTabs.update { it.copy(activeProfileId = keep.profileId) }
        }
        if (mutableTabs.value.selectedId != keep.id) select(keep.id) else activate()
    }

    /** Makes [pane] the active one: its tab becomes the selected one. */
    fun setActivePane(pane: SplitPaneId) {
        val split = splitState ?: return
        if (split.activePane == pane) return
        activatePaneTab(split.tabId(pane))
    }

    /** Shows [tabId] in [pane], switching the pane's profile and mode with it. */
    fun setSplitTab(pane: SplitPaneId, tabId: String) {
        val split = splitState ?: return
        val tab = mutableTabs.value.tab(tabId) ?: return
        if (tab.id == split.tabId(split.other(pane))) return
        if (split.activePane == pane) {
            if (tab.profileId != activeProfileId() && !tab.isPrivate) {
                container.updateSettings { it.copy(activeProfileId = tab.profileId) }
                mutableTabs.update { it.copy(activeProfileId = tab.profileId) }
            }
            if (tab.isPrivate != mutableTabs.value.privateMode) {
                mutableTabs.update { TabReducer.setMode(it, tab.isPrivate) }
            }
            // The pane must own the tab before it becomes the selection:
            // activate()'s backstop (syncSplitWithSelection) ends any split
            // whose selected tab sits in no pane, so selecting first would
            // tear the split down instead of just changing this pane.
            mutableTabs.update { it.copy(split = it.split?.withTab(pane, tab.id)) }
            select(tab.id)
        } else {
            mutableTabs.update { it.copy(split = it.split?.withTab(pane, tab.id)) }
            ensureSecondarySession()
        }
    }

    // FIX-05: panes have no profile switching. A pane's profile is its
    // tab's profileId; it changes only by choosing a different tab for the
    // pane (setSplitTab), which keeps engine stores isolated behind the
    // scenes. The old pane-profile picker crashed the split browser and
    // has been removed entirely, ViewModel API included.

    /** A fresh tab in [pane], in that pane's profile and mode. */
    fun newTabInPane(pane: SplitPaneId) {
        val split = splitState ?: return
        val like = mutableTabs.value.tab(split.tabId(pane)) ?: return
        setSplitTab(pane, newSplitTab(NEW_TAB_URL, like))
    }

    fun swapPanes() {
        val split = splitState ?: return
        mutableTabs.update { it.copy(split = it.split?.swapped()) }
        activate()
        ensureSecondarySession()
    }

    fun setSplitOrientation(orientation: SplitOrientation) {
        mutableTabs.update { it.copy(split = it.split?.copy(orientation = orientation)) }
    }

    fun setSplitRatio(ratio: Float) {
        val split = splitState ?: return
        val snapped = SplitPolicy.snapped(ratio)
        if (snapped == split.ratio) return
        mutableTabs.update { it.copy(split = it.split?.copy(ratio = snapped)) }
    }

    fun setPaneMaximized(pane: SplitPaneId?) {
        mutableTabs.update { it.copy(split = it.split?.copy(maximizedPane = pane)) }
        applySessionVisibility()
    }

    /** Points the selection machinery at [tabId]'s pane, then selects it. */
    private fun activatePaneTab(tabId: String) {
        val tab = mutableTabs.value.tab(tabId) ?: return
        if (!tab.isPrivate && tab.profileId != activeProfileId()) {
            container.updateSettings { it.copy(activeProfileId = tab.profileId) }
            mutableTabs.update { it.copy(activeProfileId = tab.profileId) }
        }
        if (tab.isPrivate != mutableTabs.value.privateMode) {
            mutableTabs.update { TabReducer.setMode(it, tab.isPrivate) }
        }
        select(tab.id)
    }

    private var syncingSplit = false

    /**
     * Keeps the split honest after a selection change. Normal flows update the
     * panes explicitly ([setSplitTab], [newTabInPane]); this is the backstop:
     * selecting the other pane's tab makes it active, selecting any other tab
     * (or a pane tab vanishing) ends the split rather than dragging a
     * background tab into a pane.
     */
    private fun syncSplitWithSelection() {
        if (syncingSplit) return
        val split = splitState ?: return
        val state = mutableTabs.value
        val selectedId = state.selectedId
        val pane = split.paneOf(selectedId ?: "")
        val panesAlive = state.tabs.any { it.id == split.firstTabId } &&
            state.tabs.any { it.id == split.secondTabId }
        if (pane == null || !panesAlive) {
            // End the split; the selection stays where the user put it.
            syncingSplit = true
            try {
                mutableTabs.update { if (it.split == split) it.copy(split = null) else it }
            } finally {
                syncingSplit = false
            }
            return
        }
        if (pane != split.activePane) {
            mutableTabs.update { if (it.split == split) it.copy(split = split.copy(activePane = pane)) else it }
        }
    }

    /** Creates (or finds) the inactive pane's session without selecting its tab. */
    private fun ensureSecondarySession() {
        val split = splitState
        if (split == null) {
            mutableSecondarySession.value = null
            publishSplitSessions()
            return
        }
        val tab = mutableTabs.value.tab(split.inactiveTabId)
        if (tab == null || (UrlDisplay.isNewTab(tab.url) && tab.id !in savedStates)) {
            mutableSecondarySession.value = sessions[tab?.id]
            applySessionVisibility()
            publishSplitSessions()
            return
        }
        val existing = sessions[tab.id]
        if (existing != null) {
            mutableSecondarySession.value = existing
            applySessionVisibility()
            publishSplitSessions()
            return
        }
        mutableSecondarySession.value = createSessionFor(tab)
        suspendExcess()
        // Publish after suspension so the pair never points at a released session.
        applySessionVisibility()
        publishSplitSessions()
    }

    /** Drops a pane whose tab vanished, keeping the other one selected. */
    private fun leaveSplitForClosed(closedId: String) {
        val split = splitState ?: return
        val pane = split.paneOf(closedId) ?: return
        exitSplit(keepTabId = split.tabId(split.other(pane)))
    }

    fun newTab(url: String = NEW_TAB_URL, private: Boolean = mutableTabs.value.privateMode, select: Boolean = true, openerId: String? = null): String? {
        if (private && !engine.capabilities.privateProfiles) {
            message = UiMessage("Private tabs need a newer Android System WebView")
            return null
        }
        if (select) captureThumbnail()
        val target = if (UrlDisplay.isNewTab(url)) NEW_TAB_URL else prepare(url)
        val tab = newTabModel(target, private, openerId)
        mutableTabs.update {
            TabReducer.enforceLimit(TabReducer.open(it, tab, select), private, settings.maxTabs.coerceAtMost(MAX_TABS), tab.createdAt)
        }
        releaseOrphans()
        if (select) {
            activate()
        } else if (!UrlDisplay.isNewTab(target)) {
            createSessionFor(tab)?.setActive(false)
        }
        return tab.id
    }

    fun select(id: String) {
        if (id != mutableTabs.value.selectedId) captureThumbnail()
        mutableTabs.update { TabReducer.select(it, id, System.currentTimeMillis()) }
        activate()
    }

    fun selectNeighbour(offset: Int): Boolean {
        val next = mutableTabs.value.neighbour(offset) ?: return false
        select(next.id)
        return true
    }

    fun setPrivateMode(private: Boolean) {
        captureThumbnail()
        mutableTabs.update { TabReducer.setMode(it, private) }
        activate()
    }

    fun closeTab(id: String, announce: Boolean = true) {
        val tab = mutableTabs.value.tab(id) ?: return
        // Closing a pane's tab ends split; the other pane stays open.
        leaveSplitForClosed(id)
        release(id, keepState = true)
        applyClose { TabReducer.close(it, id, System.currentTimeMillis()) }
        // Undo restores only the latest close, so an earlier offer no longer applies.
        if (announce && !UrlDisplay.isNewTab(tab.url)) offerUndo("Tab closed") else withdrawUndo()
    }

    fun closeOthers(id: String) {
        val keep = mutableTabs.value.tab(id) ?: return
        if (splitState?.contains(id) == true) {
            exitSplit(keepTabId = id)
        } else if (splitState != null) {
            mutableTabs.update { it.copy(split = null) }
        }
        val others = mutableTabs.value.tabsOf(keep.isPrivate)
            .filter { (keep.isPrivate || it.profileId == keep.profileId) && it.id != id && !it.pinned }
        if (others.isEmpty()) return
        others.forEach { release(it.id, keepState = true) }
        applyClose { TabReducer.closeOthers(it, id, System.currentTimeMillis()) }
        offerUndo("Other tabs closed")
    }

    fun closeAll(private: Boolean) {
        if (splitState != null) exitSplit()
        val closing = mutableTabs.value.tabsOf(private)
            .filter { (private || it.profileId == activeProfileId()) && (private || !it.pinned) }
        if (closing.isEmpty()) return
        closing.forEach { release(it.id, keepState = true) }
        applyClose { TabReducer.closeAll(it, private, System.currentTimeMillis()) }
        offerUndo(if (private) "Private tabs closed" else "All tabs closed")
    }

    /** Closes a whole group as one undoable batch (FIX-06). */
    fun closeGroup(groupId: String) {
        val members = mutableTabs.value.tabs.filter { it.groupId == groupId }
        if (members.isEmpty()) return
        if (splitState?.let { split -> members.any { split.contains(it.id) } } == true) exitSplit()
        members.forEach { release(it.id, keepState = true) }
        applyClose { TabReducer.closeGroup(it, groupId, System.currentTimeMillis()) }
        offerUndo("Group closed")
    }

    private fun offerUndo(text: String) {
        message = UiMessage(text, "Undo", undoesClose = true, action = ::undoClose)
    }

    private fun withdrawUndo() {
        if (message?.undoesClose == true) message = null
    }

    private fun applyClose(transform: (TabsState) -> TabsState) {
        val hadPrivate = mutableTabs.value.privateTabs.isNotEmpty()
        mutableTabs.update(transform)
        releaseOrphans()
        if (hadPrivate && mutableTabs.value.privateTabs.isEmpty()) {
            engine.endPrivateSession()
            container.downloads.endPrivateSession()
            prompts.removeAll { it.fromPrivateTab }
        }
        activate()
    }

    fun undoClose() {
        mutableTabs.update { TabReducer.undo(it, System.currentTimeMillis()) }
        activate()
    }

    fun reopenClosed(closedId: String) {
        mutableTabs.update { TabReducer.reopen(it, closedId, newId(), System.currentTimeMillis()) }
        activate()
    }

    fun duplicate(id: String) {
        captureThumbnail()
        mutableTabs.update { TabReducer.duplicate(it, id, newId(), System.currentTimeMillis()) }
        activate()
    }

    /**
     * EVO2-30: duplicates [id] into [profileId] without changing the global
     * active profile, selecting the copy, or touching the original. The copy
     * runs in the destination profile's own session (its own cookies and
     * storage); on any failure the copy is rolled back and the original is
     * exactly as it was. Private tabs never duplicate across profiles.
     */
    fun duplicateInProfile(id: String, profileId: String): Boolean {
        val tab = mutableTabs.value.tab(id) ?: return false
        if (tab.isPrivate) {
            message = UiMessage("Private tabs can't duplicate between profiles")
            return false
        }
        if (!profilesSupported) {
            message = UiMessage("Profiles need a newer Android System WebView")
            return false
        }
        val destination = settings.profiles.firstOrNull { it.id == profileId }
        if (destination == null) {
            message = UiMessage("Couldn't duplicate this tab")
            return false
        }
        if (tab.profileId == profileId) return false
        val copyId = newId()
        try {
            mutableTabs.update { TabReducer.duplicate(it, id, copyId, System.currentTimeMillis()) }
            mutableTabs.update { state ->
                state.copy(
                    tabs = state.tabs.map {
                        if (it.id == copyId) it.copy(profileId = profileId, groupId = null, openerId = null) else it
                    },
                )
            }
            val copy = mutableTabs.value.tab(copyId) ?: return false
            if (needsSession(copy)) {
                val created = createSessionFor(copy)
                if (created == null) {
                    release(copyId, keepState = false)
                    mutableTabs.update { TabReducer.close(it, copyId, System.currentTimeMillis()) }
                    message = UiMessage("Couldn't duplicate this tab in ${destination.name}")
                    return false
                }
                created.setActive(false)
            }
            message = UiMessage("Duplicated in ${destination.name}")
            return true
        } catch (t: Throwable) {
            release(copyId, keepState = false)
            mutableTabs.update { TabReducer.close(it, copyId, System.currentTimeMillis()) }
            message = UiMessage("Couldn't duplicate this tab in ${destination.name}")
            return false
        }
    }

    /** EVO2-29 bulk actions (Select Tabs): the same reducer operations as the
     *  single-tab actions, applied to many tabs with one activation at the end. */
    fun duplicateTabs(ids: List<String>) {
        if (ids.isEmpty()) return
        captureThumbnail()
        val now = System.currentTimeMillis()
        ids.forEach { id -> mutableTabs.update { state -> TabReducer.duplicate(state, id, newId(), now) } }
        activate()
        message = UiMessage(if (ids.size == 1) "Tab duplicated" else "${ids.size} tabs duplicated")
    }

    fun setPinnedTabs(ids: List<String>, pinned: Boolean) {
        mutableTabs.update { state -> ids.fold(state) { acc, id -> TabReducer.setPinned(acc, id, pinned) } }
    }

    fun setGroupTabs(ids: List<String>, groupId: String?) {
        mutableTabs.update { state -> ids.fold(state) { acc, id -> TabReducer.setGroup(acc, id, groupId) } }
    }

    /** Creates one group holding every selected tab of the first tab's mode. */
    fun createGroupForTabs(name: String, ids: List<String>) {
        val first = ids.firstOrNull()?.let { mutableTabs.value.tab(it) } ?: return
        val group = TabGroup(newId(), name, mutableTabs.value.groups.size % 5, first.isPrivate)
        val members = ids.filter { mutableTabs.value.tab(it)?.isPrivate == first.isPrivate }
        mutableTabs.update { TabReducer.createGroup(it, group, members) }
    }

    fun bookmarkTabs(ids: List<String>) {
        viewModelScope.launch {
            var added = 0
            ids.forEach { id ->
                val tab = mutableTabs.value.tab(id) ?: return@forEach
                if (!UrlDisplay.isNewTab(tab.url) && container.bookmarks.find(tab.url) == null) {
                    container.bookmarks.add(UrlDisplay.titleOr(tab.title, tab.url), tab.url)
                    added++
                }
            }
            message = UiMessage(if (added == 1) "Bookmarked" else "$added tabs bookmarked")
        }
    }

    /**
     * Moves a tab to another profile: a fresh copy opens there (its own cookies
     * and storage, so sign-ins start clean), and only once that copy's session
     * exists is the original closed. Private tabs never move — they have no
     * profile to move to, and their data must not cross into one. Returns false
     * (leaving everything as it was) when the destination cannot be created.
     */
    fun openInProfile(id: String, profileId: String): Boolean {
        val tab = mutableTabs.value.tab(id) ?: return false
        // Every refusal explains itself: a silent no-op reads as "broken".
        if (tab.isPrivate) {
            message = UiMessage("Private tabs can't move between profiles")
            return false
        }
        if (!profilesSupported) {
            message = UiMessage("Profiles need a newer Android System WebView")
            return false
        }
        val destination = settings.profiles.firstOrNull { it.id == profileId }
        if (destination == null) {
            message = UiMessage("Couldn't move this tab")
            return false
        }
        if (tab.profileId == profileId) return false
        captureThumbnail()
        val copyId = newId()
        val sourceProfileId = tab.profileId
        // The whole move is failure-proof (EVO-12): the destination session is
        // proven before the original is touched, and any failure after that
        // rolls the copy back — the original tab, its session and its profile
        // survive exactly as they were, and nothing here may crash browsing.
        try {
            mutableTabs.update { TabReducer.duplicate(it, id, copyId, System.currentTimeMillis()) }
            mutableTabs.update { state ->
                state.copy(
                    tabs = state.tabs.map {
                        if (it.id == copyId) it.copy(profileId = profileId, groupId = null, openerId = null) else it
                    },
                )
            }
            val copy = mutableTabs.value.tab(copyId) ?: return false
            if (needsSession(copy) && createSessionFor(copy) == null) {
                rollbackMove(id, copyId, sourceProfileId)
                message = UiMessage("Couldn't move this tab to ${destination.name}")
                return false
            }

            // If the original is showing in a pane, the copy takes its place there
            // so the split survives the move, now browsing in the destination profile.
            splitState?.paneOf(id)?.let { pane ->
                mutableTabs.update { it.copy(split = it.split?.withTab(pane, copyId)) }
            }

            // The copy is live in the destination profile; only now close the original.
            closeTab(id, announce = false)
            savedStates.remove(id)
            files.forgetTab(id)
            if (mutableTabs.value.activeProfileId != profileId) {
                container.updateSettings { it.copy(activeProfileId = profileId) }
                mutableTabs.update { it.copy(activeProfileId = profileId) }
            }
            select(copyId)
            message = UiMessage("Moved to ${destination.name}")
            return true
        } catch (t: Throwable) {
            val originalThere = mutableTabs.value.tab(id) != null
            val copyThere = mutableTabs.value.tab(copyId) != null
            if (originalThere && copyThere) {
                runCatching { rollbackMove(id, copyId, sourceProfileId) }
                message = UiMessage("Couldn't move this tab to ${destination.name}")
            } else if (copyThere) {
                // The original already closed; the proven copy is live — land on it.
                runCatching { select(copyId) }
                message = UiMessage("Moved to ${destination.name}")
                return true
            } else {
                message = UiMessage("Couldn't move this tab to ${destination.name}")
            }
            return false
        }
    }

    /** Undoes a failed move: drops the copy and puts selection and profile back on the original. */
    private fun rollbackMove(id: String, copyId: String, sourceProfileId: String) {
        release(copyId, keepState = false)
        mutableTabs.update { state ->
            state.copy(
                tabs = state.tabs.filter { it.id != copyId },
                selectedNormalId = if (state.selectedNormalId == copyId) id else state.selectedNormalId,
            )
        }
        if (mutableTabs.value.selectedId == copyId || mutableTabs.value.activeProfileId != sourceProfileId) {
            if (mutableTabs.value.activeProfileId != sourceProfileId) {
                container.updateSettings { it.copy(activeProfileId = sourceProfileId) }
                mutableTabs.update { it.copy(activeProfileId = sourceProfileId) }
            }
            select(id)
        } else {
            activate()
        }
    }

    /** Opens [url] in a new tab grouped together with its opener under a fresh group. */
    fun openInNewGroup(url: String, private: Boolean, openerId: String?) {
        val tabId = newTab(url, private = private, openerId = openerId) ?: return
        val opener = openerId ?: return
        createGroup(hostOf(url) ?: "New group", opener)
        val groupId = mutableTabs.value.tab(opener)?.groupId ?: return
        setGroup(tabId, groupId)
    }

    fun setPinned(id: String, pinned: Boolean) = mutableTabs.update { TabReducer.setPinned(it, id, pinned) }

    fun moveTab(id: String, toIndex: Int) = mutableTabs.update { TabReducer.move(it, id, toIndex) }

    fun createGroup(name: String, tabId: String) {
        val tab = mutableTabs.value.tab(tabId) ?: return
        val group = TabGroup(newId(), name, mutableTabs.value.groups.size % 5, tab.isPrivate)
        mutableTabs.update { TabReducer.createGroup(it, group, listOf(tabId)) }
    }

    fun setGroup(tabId: String, groupId: String?) = mutableTabs.update { TabReducer.setGroup(it, tabId, groupId) }
    fun setGroupCollapsed(groupId: String, collapsed: Boolean) =
        mutableTabs.update { TabReducer.setGroupCollapsed(it, groupId, collapsed) }
    fun moveGroup(groupId: String, toBlockIndex: Int) =
        mutableTabs.update { TabReducer.moveGroup(it, groupId, toBlockIndex) }
    /** One-shot drag commit: position + group assignment (FIX-06). */
    fun placeTab(tabId: String, beforeId: String?, groupId: String?) =
        mutableTabs.update { TabReducer.place(it, tabId, beforeId, groupId) }
    fun renameGroup(groupId: String, name: String) = mutableTabs.update { TabReducer.renameGroup(it, groupId, name) }
    fun recolorGroup(groupId: String, colorIndex: Int) = mutableTabs.update { TabReducer.recolorGroup(it, groupId, colorIndex) }
    fun ungroup(groupId: String) = mutableTabs.update { TabReducer.ungroup(it, groupId) }

    fun clearRecentlyClosed() {
        mutableTabs.update { TabReducer.clearRecentlyClosed(it) }
        releaseOrphans()
    }

    fun captureThumbnail() {
        val tab = mutableTabs.value.selected ?: return
        val session = sessions[tab.id] ?: return
        if (UrlDisplay.isNewTab(tab.url) || ownErrors.containsKey(tab.id)) {
            thumbnails.remove(tab.id)
            return
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastThumbnailAt < 300) return
        lastThumbnailAt = now
        val bitmap = session.captureThumbnail(360) ?: return
        thumbnails[tab.id] = bitmap
        // A thumbnail write must never crash browsing.
        if (!tab.isPrivate && settings.restoreTabs) runCatching { files.saveThumbnail(tab.id, bitmap) }
    }

    // ---- Sessions ----

    private fun activate() {
        if (!restored) return
        val tab = mutableTabs.value.selected
        val previous = mutableSession.value
        val next = tab?.let { sessions[it.id] ?: if (needsSession(it)) createSessionFor(it) else null }
        // A fullscreen video and a link menu end with their tab, so private ones can't stay up
        // over normal tabs.
        if (fullscreen != null && fullscreen?.session !== next) dismissFullscreen()
        if (contextTarget != null && contextTarget?.first !== next) contextTarget = null
        if (previous != null && previous !== next && previous in tabIds) {
            tabIds[previous]?.let { leftAt[it] = System.currentTimeMillis() }
        }
        mutableSession.value = next
        syncSplitWithSelection()
        ensureSecondarySession()
        // Visibility, not focus, decides what runs: in split view the pane
        // that just lost focus is still on screen and must keep running.
        applySessionVisibility()
        if (previous !== next) {
            toolbarCollapsed = false
            pullDistance = 0f
        }
        suspendExcess()
    }

    private fun needsSession(tab: Tab) =
        ownErrors[tab.id]?.kind != PageErrorKind.CRASHED &&
            (!UrlDisplay.isNewTab(tab.url) || tab.id in savedStates)

    private fun createSessionFor(tab: Tab): EngineSession? {
        if (tab.isPrivate && !engine.capabilities.privateProfiles) return null
        val policy = policyFor(tab.url)
        val profile = profileKindFor(tab)
        val created = runCatching { engine.createSession(hostContext, profile, configFor(tab, policy), this) }
            .onFailure { message = UiMessage("WebView isn't available on this device") }
            .getOrNull() ?: return null
        sessions[tab.id] = created
        tabIds[created] = tab.id
        pages[created] = PageContext(policy).also { it.pending = tab.url }
        installCosmetics(created); installShieldGuard(created)
        installWallet(created, tab)
        installPasswords(created, tab)
        val state = savedStates.remove(tab.id)?.takeIf { it.first == tab.url }?.second
            ?: if (tab.isPrivate) null else files.loadState(tab.id, tab.url)
        val restoredState = state != null && created.restoreState(state)
        if (!restoredState && tab.url.isNotEmpty() && tab.url != NEW_TAB_URL) created.load(tab.url)
        return created
    }

    private fun release(tabId: String, keepState: Boolean) {
        blobReadTabs.remove(tabId)
        val session = sessions.remove(tabId) ?: return
        if (keepState) {
            val tab = mutableTabs.value.tab(tabId)
            // A state save that fails loses only the saved scroll/form state,
            // never the tab operations (close, move) driving through here.
            if (tab != null) runCatching { session.saveState() }
                .getOrNull()?.let { saved ->
                    savedStates[tabId] = tab.url to saved
                    // Repair (Batch 2 device testing): the in-memory copy died
                    // with the process, so suspended tabs reopened with a
                    // full reload. Persist like onStop does — never for
                    // private tabs, whose state must not touch disk.
                    if (!tab.isPrivate) files.saveState(tabId, tab.url, saved)
                }
        }
        invalidateWalletSession(session)
        forget(session)
        runCatching { session.destroy() }
    }

    private fun forget(session: EngineSession) {
        tabIds.remove(session)
        pages.remove(session)
        popupOpeners.remove(session)
        uncommittedPopups.remove(session)
        dialogCounts.remove(session)
        suppressedDialogs.remove(session)
        prompts.filter { it.session === session }.forEach {
            it.dismiss()
            prompts.remove(it)
        }
        if (fullscreen?.session === session) fullscreen = null
        if (contextTarget?.first === session) contextTarget = null
        if (mutableSession.value === session) mutableSession.value = null
        container.media.release(session)
    }

    private fun releaseOrphans() {
        val state = mutableTabs.value
        val live = state.tabs.mapTo(HashSet()) { it.id }
        sessions.keys.filter { it !in live }.forEach { release(it, keepState = false) }
        leftAt.keys.retainAll(live)
        // Per-tab caches (saved page state, thumbnails, load markers, errors) live only
        // while their tab is open or still reopenable/undoable; the reducer trims the
        // history stacks over time, and whatever it drops is freed here.
        val kept = live +
            state.recentlyClosed.mapTo(HashSet()) { it.tab.id } +
            state.undoStack.mapTo(HashSet()) { it.tab.id }
        savedStates.keys.retainAll(kept)
        thumbnails.keys.retainAll(kept)
        fromHome.keys.retainAll(kept)
        ownErrors.keys.retainAll(kept)
    }

    private fun liveSessions(): List<LiveSession> =
        SuspensionPolicy.liveSessions(mutableTabs.value, sessions.keys, leftAt, { id ->
            sessions[id]?.state?.value?.media?.playing == true
        }, splitTabIds(), downloadingById = { id -> id in blobReadTabs })

    /** Per-process heap class in MB, asked once (EVO2-05 resource-aware retention). */
    private val memoryClassMb: Int by lazy {
        (getApplication<Application>().getSystemService(android.app.ActivityManager::class.java)?.memoryClass ?: 256)
    }

    private fun suspendExcess() {
        // EVO2-05: retention scales with the preset and this device's memory
        // class; pinned/recent tabs are kept longest (see SuspensionPolicy).
        // onTrimMemory still releases under real pressure, state saved.
        if (settings.suspendAfterMinutes == 0) return
        SuspensionPolicy.toSuspend(
            liveSessions(),
            SuspensionPolicy.maxLiveSessions(settings.performance, memoryClassMb),
            now = System.currentTimeMillis(),
        ).forEach { release(it, keepState = true) }
    }

    /** Background tabs nobody has looked at for a while free their memory; they reload when opened. */
    private fun suspendIdle() {
        SuspensionPolicy.idle(liveSessions(), System.currentTimeMillis(), settings.suspendAfterMinutes)
            .filter { sessions[it]?.state?.value?.loading == false }
            .forEach { release(it, keepState = true) }
    }

    /** Whether [tab] has given up its page until it is opened again. */
    fun isSuspended(tab: Tab): Boolean = tab.id !in sessions && !UrlDisplay.isNewTab(tab.url)

    // ---- Policy and configuration ----

    fun policyFor(url: String): EffectivePolicy {
        val host = hostOf(url)
        return ProtectionPolicy.resolve(settings, host?.let { container.siteMap.value[it] }, host)
    }

    private fun configFor(tab: Tab, policy: EffectivePolicy): SessionConfig {
        val desktop = tab.desktopMode || policy.desktopMode
        val base = engine.defaultUserAgent(getApplication())
        val userAgent = if (desktop) {
            UserAgents.desktop(base)
        } else {
            when (settings.userAgentProfile) {
                UserAgentProfile.DEFAULT -> null
                UserAgentProfile.DESKTOP_LINUX -> UserAgents.desktop(base)
                UserAgentProfile.DESKTOP_MAC -> UserAgents.desktop(base, UserAgents.MAC)
                UserAgentProfile.IPHONE -> UserAgents.IPHONE
                UserAgentProfile.CUSTOM -> settings.customUserAgent.trim().ifEmpty { null }
            }
        }
        return SessionConfig(
            javaScript = policy.javaScript,
            thirdPartyCookies = !policy.toggles.blockThirdPartyCookies,
            desktopMode = desktop,
            userAgentOverride = userAgent,
            textZoom = (settings.textZoomPercent * policy.zoomPercent / 100).coerceIn(50, 300),
            forceZoom = settings.forceEnableZoom,
            darken = settings.websiteDarkMode,
            safeBrowsing = policy.toggles.safeBrowsing,
            doNotTrack = settings.doNotTrack,
            frameRate = frameRate,
        )
    }

    private fun reconfigureAll() {
        sessions.forEach { (id, session) ->
            val tab = mutableTabs.value.tab(id) ?: return@forEach
            val page = pages[session] ?: return@forEach
            val url = page.committed ?: tab.url
            val before = page.policy
            page.policy = policyFor(url)
            session.configure(configFor(tab, page.policy))
            installCosmetics(session)
            installShieldGuard(session)
            if (session === mutableSession.value && before != page.policy && url.startsWith("http")) session.reload()
        }
        suspendExcess()
    }

    private fun installCosmetics(session: EngineSession) {
        val disabled = container.siteMap.value.values.filter { it.blockingEnabled == false }.mapTo(HashSet()) { it.host }
        disabled += settings.allowlist
        // EVO2-10 repair: the document-start sheet follows the same master
        // switch as network blocking (applyCosmetics already checked the
        // resolved policy; installing it while the shield is off only
        // flashed hidden content until commit removed it).
        val enabled = settings.shieldEnabled &&
            ProtectionPolicy.toggles(settings.protection, settings.customProtection).cosmeticFiltering
        val script = if (enabled) cosmetics.documentStartScript(container.blocker.engine.value, disabled) else null
        session.setDocumentStartScript("cosmetics", script)
    }

    /**
     * Shield 2.0: early JS-layer rejection (fetch/XHR/sendBeacon/WebSocket)
     * from a document-start guard carrying the bundled host set. Mirrors
     * [installCosmetics]' lifecycle: installed at session creation,
     * refreshed on settings and engine changes, removed when the shield
     * or the relevant toggles are off. The network layer stays the
     * authoritative backstop (see ShieldGuard).
     */
    private fun shieldGuardEnabled(): Boolean {
        val toggles = ProtectionPolicy.toggles(settings.protection, settings.customProtection)
        return settings.shieldEnabled && (toggles.blockAds || toggles.blockTrackers)
    }

    private fun shieldDisabledHosts(): Set<String> {
        val disabled = container.siteMap.value.values.filter { it.blockingEnabled == false }.mapTo(HashSet()) { it.host }
        disabled += settings.allowlist
        return disabled
    }

    private fun installShieldGuard(session: EngineSession) {
        val enabled = shieldGuardEnabled()
        val script = if (enabled && engine.capabilities.documentStartScripts) {
            ShieldGuard.build(shieldDisabledHosts())
        } else null
        session.setDocumentStartScript("shield", script)
        // Narrow fetch bridge (see ShieldGuard): answers only blocked/
        // allowed for one page-supplied URL under this tab's own policy.
        // No other capability; every failure path fails open to the
        // network layer, which re-decides with the true page context.
        session.setScriptBridge(SHIELD_BRIDGE) { raw ->
            if (enabled) shieldBridgeDecision(session, raw) else "0"
        }
    }

    /**
     * Full-engine fetch decision for the page-world guard. The page
     * supplies only an absolute URL; policy, page context and counting
     * all come from this tab's native state, never from the page.
     */
    private fun shieldBridgeDecision(session: EngineSession, raw: String): String {
        val target = raw.trim()
        if (target.isEmpty() || target.length > 8192) return "0"
        if (!target.startsWith("http://", true) && !target.startsWith("https://", true) &&
            !target.startsWith("ws://", true) && !target.startsWith("wss://", true)
        ) return "0"
        val page = pages[session] ?: return "0"
        val request = ResourceRequest(url = target, method = "GET", isMainFrame = false, headers = emptyMap())
        val category = filter.decide(page, request) ?: return "0"
        count(page, category)
        return "1"
    }

    /**
     * Puts the EVM provider (window.ethereum) into the page before its scripts run,
     * like Brave Wallet and the MetaMask extension do. Private tabs get no wallet.
     */
    private fun installWallet(session: EngineSession, tab: Tab) {
        // Fail closed: profiles without their own wallet partition (private
        // tabs; named profiles on engines without profile stores) never get
        // the bridge or provider script — never another profile's wallet.
        val manager = walletForTab(tab) ?: return
        session.setScriptBridge("EVO_WALLET") { raw -> manager.onBridgeRequest(session, raw) }
        session.setDocumentStartScript(
            "wallet",
            if (engine.capabilities.documentStartScripts) WalletProviderScript.script(walletContext) else null,
        )
    }

    /** Engines without document-start scripts get the provider as soon as the page commits. */
    private fun applyWalletScript(session: EngineSession) {
        if (session.profile is ProfileKind.Private) return
        if (!engine.capabilities.documentStartScripts) session.evaluate(WalletProviderScript.script(walletContext))
    }

    /**
     * EVO2-18: login capture for the built-in password manager. Private tabs
     * never get the bridge — nothing they submit is ever offered for saving.
     */
    private fun installPasswords(session: EngineSession, tab: Tab) {
        if (tab.isPrivate) return
        session.setScriptBridge("EVO_PASSWORDS") { raw -> onPasswordBridge(session, raw); "" }
        session.setDocumentStartScript(
            "passwords",
            if (engine.capabilities.documentStartScripts && settings.passwordManagerEnabled) PasswordScripts.capture else null,
        )
    }

    /** Engines without document-start scripts get the capture script at commit. */
    private fun applyPasswordScript(session: EngineSession) {
        if (session.profile is ProfileKind.Private) return
        if (!settings.passwordManagerEnabled) return
        if (!engine.capabilities.documentStartScripts) session.evaluate(PasswordScripts.capture)
    }

    /** EVO2-18: remembers whether this session's page offers a password field. */
    private fun probePasswordField(session: EngineSession, tab: Tab) {
        if (tab.isPrivate || !settings.passwordManagerEnabled) {
            if (passwordOffer === session) passwordOffer = null
            return
        }
        session.evaluate(PasswordScripts.probe) { result ->
            val found = result == "true"
            passwordOffer = when {
                found -> session
                passwordOffer === session -> null
                else -> passwordOffer
            }
        }
    }

    private fun onPasswordBridge(session: EngineSession, raw: String) {
        // Everything is re-read and re-checked here; the page script is untrusted.
        if (!settings.passwordManagerEnabled) return
        if (session.profile is ProfileKind.Private) return
        val tab = tabFor(session) ?: return
        if (tab.isPrivate) return
        val message = runCatching { JSONObject(raw) }.getOrNull() ?: return
        val password = message.optString("p")
        if (password.isEmpty()) return
        val username = message.optString("u")
        val url = session.state.value.url
        val host = hostOf(url) ?: return
        if (!url.startsWith("https://") && !url.startsWith("http://")) return
        if (passwords.neverAsksFor(host)) return
        if (prompts.any { it is Prompt.SavePassword && it.session === session && it.host == host }) return
        // Duplicates are recognised right away when the vault is unlocked; when
        // it is locked, savePassword() re-checks after the unlock prompt.
        if (passwords.unlocked && passwords.contains(host, username, password)) return
        prompts.add(Prompt.SavePassword(session, host, username, password))
    }

    /**
     * Answers a save-login prompt. Saving assumes the UI has already unlocked
     * the vault (the prompt's confirm action authenticates first); the
     * duplicate check runs again here so a double-save cannot stack entries.
     */
    fun answerSavePassword(prompt: Prompt.SavePassword, save: Boolean, neverForHost: Boolean) {
        prompts.remove(prompt)
        when {
            neverForHost -> passwords.neverAsk(prompt.host)
            save -> {
                // The prompt's confirm authenticates before calling this.
                // If the vault is somehow still locked (or the write fails),
                // say so — a silent drop reads exactly like "EVO lost my
                // password" (EVO4-18).
                if (!passwords.unlocked) {
                    message = UiMessage("Password not saved — passwords are locked")
                    return
                }
                if (passwords.contains(prompt.host, prompt.username, prompt.password)) return
                message = if (passwords.add(prompt.host, prompt.username, prompt.password)) {
                    UiMessage("Password saved for ${prompt.host}")
                } else {
                    UiMessage("Couldn't save the password for ${prompt.host}")
                }
            }
        }
    }


    /** Fills one saved login into the session's password field. Vault must be unlocked. */
    fun fillPassword(session: EngineSession, entry: `in`.evorez.browser.passwords.PasswordEntry) {
        if (!passwords.unlocked) {
            message = UiMessage("Unlock passwords to fill this login")
            return
        }
        session.evaluate(PasswordScripts.fill(entry.username, entry.password))
    }

    /** Re-locks the vault and drops any pending fill offer (app backgrounded). */
    fun lockPasswords() {
        passwords.lock()
        passwordOffer = null
    }

    private fun applyCosmetics(session: EngineSession, url: String) {
        val page = pages[session] ?: return
        // Committed and finished both call this for the same document;
        // the second identical evaluation only cost reload time (FIX-13).
        if (page.cosmeticsUrl == url) return
        val enabled = cosmeticEnabled(page.policy, url) ?: return
        page.cosmeticsUrl = url
        session.evaluate(
            cosmetics.pageScript(
                container.blocker.engine.value, url, enabled, engine.capabilities.documentStartScripts,
                videoAds = page.policy.blockingEnabled && page.policy.toggles.blockAds,
            ),
        )
    }

    // ---- Navigation ----

    /** Address-bar submission. */
    fun submit(input: String) {
        when (val result = omnibox.classify(input, SearchEngines.all(settings), SearchEngines.selected(settings))) {
            null -> Unit
            is OmniboxResult.External -> askExternal(result.url, mutableSession.value)
            is OmniboxResult.Internal -> if (UrlDisplay.isNewTab(result.url)) goHome()
            else -> if (result is OmniboxResult.Search && settings.searchInNewTab) newTab(result.url) else load(result.url)
        }
    }

    /** Applies tracking-parameter removal and HTTPS upgrading to a top-level URL. */
    private fun prepare(url: String): String {
        val toggles = policyFor(url).toggles
        var target = if (toggles.stripTrackingParams) TrackingParams.strip(url) else url
        if (HttpsPolicy.shouldUpgrade(target, toggles.httpsMode, httpAllowedHosts) && upgrades.recordUpgrade(target)) {
            val secure = HttpsPolicy.upgrade(target)
            httpsFallbacks[secure] = target
            if (httpsFallbacks.size > 64) httpsFallbacks.remove(httpsFallbacks.keys.first())
            pendingUpgrades.incrementAndGet()
            target = secure
        }
        return target
    }

    fun load(url: String, tabId: String? = mutableTabs.value.selectedId) {
        val tab = tabId?.let { mutableTabs.value.tab(it) }
        if (tab == null) {
            newTab(url)
            return
        }
        val target = prepare(url)
        ownErrors.remove(tab.id)
        if (UrlDisplay.isNewTab(tab.url) && !UrlDisplay.isNewTab(target) && sessions[tab.id]?.state?.value?.canGoBack != true) {
            fromHome[tab.id] = true
        }
        mutableTabs.update { TabReducer.update(it, tab.id, url = target, title = "") }
        val existing = sessions[tab.id]
        if (existing == null) {
            savedStates.remove(tab.id)
            if (tab.id == mutableTabs.value.selectedId) activate()
            else createSessionFor(tab.copy(url = target))?.setActive(false)
        } else {
            val page = pages[existing] ?: return
            page.policy = policyFor(target)
            page.pending = target
            if (tab.id == mutableTabs.value.selectedId) navigatingTo = target
            existing.configure(configFor(tab, page.policy))
            existing.load(target)
        }
    }

    fun goHome() {
        val tab = mutableTabs.value.selected ?: run {
            newTab()
            return
        }
        ownErrors.remove(tab.id)
        if (sessions[tab.id] != null && !UrlDisplay.isNewTab(tab.url)) load("about:blank")
    }

    val canGoBackInTab: Boolean
        get() {
            val tab = mutableTabs.value.selected ?: return false
            return BackPolicy.canGoBackInTab(
                pageCanGoBack = page.value.canGoBack,
                fromHome = fromHome[tab.id] == true,
                currentIsNewTab = UrlDisplay.isNewTab(tab.url),
            )
        }

    /** Handles Back inside the browser. Returns false to let Android leave the app. */
    fun goBack(): Boolean {
        val tab = mutableTabs.value.selected ?: return false
        val current = mutableSession.value
        // Revealing runs first: dismissing an error overlay is its side effect.
        val revealed = current != null && revealPreviousPage(tab, current)
        val opener = tab.openerId?.let { mutableTabs.value.tab(it) }
        return when (BackPolicy.decide(
            revealedPrevious = revealed,
            hasSession = current != null,
            sessionCanGoBack = current?.state?.value?.canGoBack == true,
            fromHome = fromHome[tab.id] == true,
            currentIsNewTab = UrlDisplay.isNewTab(tab.url),
            fromOutside = tab.fromOutside,
            hasOpener = opener != null,
        )) {
            BackAction.RevealPrevious -> true
            BackAction.SessionBack -> {
                ownErrors.remove(tab.id)
                current?.goBack()
                true
            }
            BackAction.GoHome -> {
                release(tab.id, keepState = false)
                fromHome.remove(tab.id)
                ownErrors.remove(tab.id)
                mutableTabs.update { TabReducer.update(it, tab.id, url = NEW_TAB_URL, title = "") }
                activate()
                true
            }
            BackAction.CloseAndLeave -> {
                closeTab(tab.id, announce = false)
                false
            }
            BackAction.CloseToOpener -> {
                closeTab(tab.id, announce = false)
                opener?.id?.let { select(it) }
                true
            }
            BackAction.FallThrough -> false
        }
    }

    /** An error shown over a page that is still loaded only needs to be dismissed. */
    private fun revealPreviousPage(tab: Tab, current: EngineSession): Boolean {
        val own = ownErrors[tab.id]
        val shown = current.state.value.url
        // HTTPS-only blocked a link before it loaded, so the page it was on is still there.
        val blockedLink = BackPolicy.isBlockedLink(
            kind = own?.kind,
            shownUrl = shown,
            blockedUrl = own?.url,
            shownHasError = current.state.value.error != null,
        )
        if (!blockedLink && !current.dismissError()) return false
        ownErrors.remove(tab.id)
        mutableTabs.update { TabReducer.update(it, tab.id, url = current.state.value.url) }
        return true
    }

    /** The error page's "Go back" button. */
    fun leaveErrorPage() {
        if (!goBack()) goHome()
    }

    fun goForward() {
        mutableSession.value?.goForward()
    }

    fun reload() {
        val tab = mutableTabs.value.selected ?: return
        val error = ownErrors.remove(tab.id)
        val current = mutableSession.value
        when {
            current == null -> activate()
            error != null && error.url.isNotEmpty() -> load(error.url)
            else -> current.reload()
        }
    }

    /**
     * FIX-13: long-press Reload. Bypasses HTTP caches for fresh copies;
     * cookies, authentication, saved passwords and site storage are
     * preserved, and normal cache behaviour resumes for later loads
     * (the cache simply refills). No engine recreation.
     */
    fun hardReload() {
        val tab = mutableTabs.value.selected ?: return
        val error = ownErrors.remove(tab.id)
        val current = mutableSession.value
        when {
            current == null -> activate()
            error != null && error.url.isNotEmpty() -> load(error.url)
            else -> current.hardReload()
        }
    }

    fun stop() {
        mutableSession.value?.stop()
    }

    /** Loads an HTTP page the user explicitly accepted while in HTTPS-only mode. */
    fun allowHttp(url: String) {
        val host = hostOf(url) ?: return
        httpAllowedHosts.add(host)
        load(url)
    }

    fun toggleDesktopMode() {
        val tab = mutableTabs.value.selected ?: return
        val enabled = !tab.desktopMode
        mutableTabs.update { TabReducer.setDesktopMode(it, tab.id, enabled) }
        val current = mutableSession.value ?: return
        val updated = tab.copy(desktopMode = enabled)
        current.configure(configFor(updated, pages[current]?.policy ?: policyFor(tab.url)))
        current.reload()
    }

    /**
     * Darkens web pages and the browser's own glass alike, and remembers it everywhere.
     * Where the WebView can darken algorithmically that does the work, reached through the
     * settings like the Darken-websites switch; older WebViews get inverted colours on the
     * current page instead, removed again when switched off.
     */
    fun setDarkMode(on: Boolean) = setTheme(if (on) ThemeId.OBSIDIAN else ThemeId.LIGHT, systemDark = false)

    /** Sets the look and the websites' darkening together; [systemDark] resolves the System theme. */
    fun setTheme(theme: ThemeId, systemDark: Boolean) {
        val dark = when (theme) {
            ThemeId.OBSIDIAN -> true
            ThemeId.LIGHT -> false
            ThemeId.SYSTEM -> systemDark
        }
        container.updateSettings { it.copy(theme = theme, websiteDarkMode = dark) }
        if (!engine.capabilities.algorithmicDarkening) {
            mutableSession.value?.evaluate(
                if (dark) {
                    "document.documentElement.style.filter = 'invert(1) hue-rotate(180deg)'"
                } else {
                    "document.documentElement.style.filter = ''"
                },
            )
        }
    }

    // ---- Page features ----

    fun blockedOnPage(): Int = mutableSession.value?.let { pages[it]?.blocked } ?: 0
    fun adsOnPage(): Int = mutableSession.value?.let { pages[it]?.ads?.get() } ?: 0
    fun trackersOnPage(): Int = mutableSession.value?.let { pages[it]?.trackers?.get() } ?: 0

    fun toggleBookmark() {
        val tab = mutableTabs.value.selected ?: return
        if (UrlDisplay.isNewTab(tab.url)) return
        viewModelScope.launch {
            val existing: Bookmark? = container.bookmarks.find(tab.url)
            if (existing != null) {
                container.bookmarks.delete(existing.id)
                message = UiMessage("Bookmark removed")
            } else {
                container.bookmarks.add(UrlDisplay.titleOr(tab.title, tab.url), tab.url, favorite = true)
                message = UiMessage("Added to Favourites")
            }
        }
    }

    fun updateSite(host: String, transform: (SiteSettings) -> SiteSettings) {
        val current = container.siteMap.value[host] ?: SiteSettings(host)
        viewModelScope.launch { container.siteSettings.save(transform(current)) }
    }

    fun setSiteBlocking(host: String, enabled: Boolean) {
        val allowlisted = ProtectionPolicy.isAllowlisted(host, settings.allowlist)
        if (enabled && allowlisted) {
            container.updateSettings { it.copy(allowlist = it.allowlist.filterNot { entry -> entry == host || host.endsWith(".$entry") }.toSet()) }
        }
        updateSite(host) { it.copy(blockingEnabled = if (enabled) null else false) }
    }

    suspend fun clearData(what: Set<ClearableData>, since: Long = 0) {
        if (ClearableData.HISTORY in what) {
            if (since <= 0) container.history.clear() else container.history.deleteSince(since)
            clearRecentlyClosed()
        }
        engine.clearBrowsingData(
            cookies = ClearableData.COOKIES in what,
            cache = ClearableData.CACHE in what,
            storage = ClearableData.SITE_STORAGE in what,
            context = hostContext,
            profile = profileKindForId(activeProfileId()),
        )
        if (ClearableData.PERMISSIONS in what) {
            container.siteMap.value.values.forEach { site ->
                container.siteSettings.save(site.copy(camera = null, microphone = null, location = null, protectedMedia = null))
            }
        }
        if (ClearableData.DOWNLOAD_RECORDS in what) container.downloadRecords.clearFinished()
        if (ClearableData.CACHE in what) thumbnails.keys.toList().forEach { thumbnails.remove(it) }
    }

    // ---- Downloads ----

    fun requestDownload(session: EngineSession?, request: DownloadRequest) {
        val fileName = FileNames.resolve(request.url, request.contentDisposition, request.mimeType)
        val dangerous = DangerousFiles.isDangerous(fileName, request.mimeType)
        val private = session?.profile == ProfileKind.Private
        // Only blob: files need their page to read them; other downloads must outlive the tab.
        val source = session.takeIf { request.url.startsWith("blob:") }
        source?.let { tabIds[it]?.let { id -> blobReadTabs += id } }
        if (!settings.confirmDownloads && !dangerous) {
            startDownload(source, request, fileName, private)
        } else {
            prompts.add(Prompt.Download(source, request, fileName, dangerous, private))
        }
    }

    fun answerDownload(prompt: Prompt.Download, fileName: String?) {
        prompts.remove(prompt)
        if (fileName == null) {
            prompt.session?.let { tabIds[it]?.let { id -> blobReadTabs.remove(id) } }
            return
        }
        if (fileName != null) {
            val safe = FileNames.sanitize(fileName).ifEmpty { prompt.fileName }
            startDownload(prompt.session, prompt.request, safe, prompt.private)
        }
    }

    private fun startDownload(session: EngineSession?, request: DownloadRequest, fileName: String, private: Boolean) {
        val permission = container.downloads.requiredPermission()
        val activity = bridge
        if (permission != null && activity != null) {
            activity.requestPermissions(listOf(permission)) { granted ->
                if (permission in granted) beginDownload(session, request, fileName, private)
                else message = UiMessage("Storage permission is needed to save downloads")
            }
        } else {
            beginDownload(session, request, fileName, private)
        }
    }

    private fun beginDownload(session: EngineSession?, request: DownloadRequest, fileName: String, private: Boolean) {
        if (request.url.startsWith("blob:")) {
            saveBlob(session, request, fileName, private)
            return
        }
        bridge?.ensureNotificationPermission()
        container.downloads.enqueue(request, fileName, private)
        // No toast: progress lives in the download island (DownloadIsland).
    }

    /** blob: URLs only exist inside the page, so the page reads them and hands the bytes back. */
    private fun saveBlob(session: EngineSession?, request: DownloadRequest, fileName: String, private: Boolean) {
        if (session == null || session !in tabIds) {
            message = UiMessage("The page that created this file is closed")
            return
        }
        val script = """
            (function(u){try{
              var x=new XMLHttpRequest();x.open('GET',u,false);x.overrideMimeType('text/plain; charset=x-user-defined');x.send();
              var t=x.responseText;if(t.length>$MAX_BLOB)return 'too-large';var b='';
              for(var i=0;i<t.length;i+=32768){var c=t.slice(i,i+32768),a=new Array(c.length);for(var j=0;j<c.length;j++)a[j]=c.charCodeAt(j)&255;b+=String.fromCharCode.apply(null,a);}
              return 'ok:'+btoa(b);
            }catch(e){return null;}})(${JSONObject.quote(request.url)})
        """.trimIndent()
        val sourceTabId = tabIds[session]
        session.evaluate(script) { raw ->
            if (sourceTabId != null) blobReadTabs.remove(sourceTabId)
            val value = raw?.let { runCatching { JSONTokener(it).nextValue() as? String }.getOrNull() }
            when {
                value == "too-large" -> message = UiMessage("This file is too large to save from the page")
                value == null || !value.startsWith("ok:") -> message = UiMessage("The page did not let EVO read this file")
                else -> {
                    val bytes = Base64.decode(value.substring(3), Base64.DEFAULT)
                    container.downloads.saveBytes(fileName, request.mimeType, bytes, request.url, private)
                    message = UiMessage("Saving $fileName")
                }
            }
        }
    }

    // ---- External apps ----

    fun askExternal(url: String, session: EngineSession?) {
        if (prompts.any { it is Prompt.External }) return
        val target = ExternalLinks.resolve(hostContext, url)
        if (target.intent == null) {
            val fallback = target.fallbackUrl
            if (fallback != null) load(fallback) else message = UiMessage("EVO can't open this link")
            return
        }
        prompts.add(Prompt.External(session, url, target.appName, target.intent, target.fallbackUrl))
    }

    fun answerExternal(prompt: Prompt.External, open: Boolean) {
        prompts.remove(prompt)
        if (!open) return
        val intent = prompt.intent ?: return
        if (bridge?.launch(intent) != true) {
            val fallback = prompt.fallbackUrl
            if (fallback != null) load(fallback) else message = UiMessage("No app can open this link")
        }
    }

    // ---- Permissions, dialogs ----

    fun answerPermission(prompt: Prompt.Permission, allow: Boolean, remember: Boolean) {
        prompts.remove(prompt)
        if (remember && prompt.session.profile != ProfileKind.Private) {
            val decision = if (allow) PermissionDecision.ALLOW else PermissionDecision.BLOCK
            updateSite(prompt.host) { site ->
                prompt.asking.fold(site) { current, permission -> current.withPermission(permission, decision) }
            }
        }
        val grant = answerGrant(prompt.request.permissions, prompt.asking, allow) { decisionFor(prompt.host, it) }
        if (grant.isEmpty()) prompt.request.deny() else grantWithSystem(prompt.request, grant)
    }

    private fun decisionFor(host: String, permission: WebPermission): PermissionDecision =
        permissionDecision(
            container.siteMap.value[host],
            permission,
            settings.cameraDefault,
            settings.microphoneDefault,
            settings.locationDefault,
        )

    private fun androidPermissions(permission: WebPermission): List<String> = when (permission) {
        WebPermission.CAMERA -> listOf(Manifest.permission.CAMERA)
        WebPermission.MICROPHONE -> listOf(Manifest.permission.RECORD_AUDIO)
        WebPermission.LOCATION -> listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        WebPermission.PROTECTED_MEDIA -> emptyList()
    }

    private fun grantWithSystem(request: PermissionPrompt, permissions: List<WebPermission>) {
        val needed = permissions.flatMap(::androidPermissions)
        val activity = bridge
        if (needed.isEmpty()) {
            request.grant(permissions)
        } else if (activity == null) {
            request.deny()
        } else {
            activity.requestPermissions(needed) { granted ->
                val usable = permissions.filter { p -> androidPermissions(p).let { it.isEmpty() || it.any(granted::contains) } }
                if (usable.isEmpty()) {
                    request.deny()
                    message = UiMessage("Android permission was not granted")
                } else {
                    request.grant(usable)
                }
            }
        }
    }

    fun answerJs(prompt: Prompt.Js, value: String?, accepted: Boolean, suppress: Boolean) {
        prompts.remove(prompt)
        if (suppress) suppressedDialogs.add(prompt.session)
        if (accepted) prompt.request.confirm(value) else prompt.request.cancel()
    }

    fun answerAuth(prompt: Prompt.Auth, user: String?, password: String) {
        prompts.remove(prompt)
        if (user != null) prompt.request.proceed(user, password) else prompt.request.cancel()
    }

    fun dismissFullscreen() {
        fullscreen?.exit?.invoke()
        fullscreen = null
    }

    // ---- Engine callbacks ----

    override fun intercept(session: EngineSession, request: ResourceRequest): InterceptDecision {
        val page = pages[session] ?: return InterceptDecision.Allow
        val category = filter.decide(page, request)
        if (category == null) return InterceptDecision.Allow
        count(page, category)
        return InterceptDecision.Block
    }

    private fun count(page: PageContext?, category: BlockCategory) {
        if (category == BlockCategory.TRACKERS) {
            page?.trackers?.incrementAndGet()
            pendingTrackers.incrementAndGet()
        } else {
            page?.ads?.incrementAndGet()
            pendingAds.incrementAndGet()
        }
        blockedTick.update { it + 1 }
    }

    private fun interceptServiceWorker(request: ResourceRequest): InterceptDecision {
        val referrer = request.headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value
        // Shield 2.0: a referer-less service-worker request still gets a
        // policy decision (its own URL as pseudo-page) instead of a free pass.
        val pageUrl = referrer ?: request.url
        val page = PageContext(policyFor(pageUrl)).apply { committed = pageUrl }
        val swRequest = request.copy(isMainFrame = false)
        val category = filter.decide(page, swRequest)
        if (category == null) return InterceptDecision.Allow
        count(null, category)
        return InterceptDecision.Block
    }

    private suspend fun flushStats() {
        val ads = pendingAds.getAndSet(0)
        val trackers = pendingTrackers.getAndSet(0)
        val secured = pendingUpgrades.getAndSet(0)
        container.stats.add(LocalDate.now().toEpochDay(), ads, trackers, secured)
    }

    private fun tabFor(session: EngineSession): Tab? = tabIds[session]?.let { mutableTabs.value.tab(it) }

    override fun onNavigationRequest(session: EngineSession, url: String, isMainFrame: Boolean, isRedirect: Boolean, hasGesture: Boolean): Boolean =
        navigationPolicy.onNavigationRequest(session, url, isMainFrame, isRedirect, hasGesture)

    private fun blockPopupNavigation(session: EngineSession, url: String) = navigationPolicy.blockPopup(session, url)

    override fun onPageStarted(session: EngineSession, url: String) {
        val tab = tabFor(session) ?: return
        val page = pages[session] ?: return
        // The previous page's media is gone, so its system controls go too.
        container.media.release(session)
        if (blockPopupNavigation(session, url)) {
            session.stop()
            return
        }
        page.committed = url
        page.pending = null
        if (session === mutableSession.value) navigatingTo = null
        page.loaded = false
        page.failed = false
        page.documentStarted()
        page.policy = policyFor(url)
        // Shield guard CSP fallback: the DOM-injected page-world copy
        // never executes under a strict Content-Security-Policy
        // (script-src), leaving page fetch/XHR unwrapped — the network
        // layer still blocks server contact, but fetch() resolves the
        // 403 instead of rejecting (device-measured: fetch-probe
        // benchmarks scoring ~4% while img/script probes block).
        // evaluateJavascript is host-side execution, not subject to
        // script-src; reinstall when the guard flag is absent. Also
        // covers WebViews without document-start script support.
        if (shieldGuardEnabled() && (url.startsWith("http://") || url.startsWith("https://"))) {
            session.evaluate("window.__evoShieldGuard===true?'y':'n'") { result ->
                if (result?.trim('"') != "y") {
                    session.evaluate(ShieldGuard.pageWorldScript(shieldDisabledHosts()))
                }
            }
        }
        session.configure(configFor(tab, page.policy))
        if (!(url == "about:blank" && tab.url.isEmpty())) mutableTabs.update { TabReducer.update(it, tab.id, url = url) }
        if (ownErrors[tab.id]?.url != url) ownErrors.remove(tab.id)
        readerAvailable.remove(tab.id)
        dialogCounts.remove(session)
        if (session === mutableSession.value) toolbarCollapsed = false
        blockedTick.update { it + 1 }
    }

    override fun onPageCommitted(session: EngineSession, url: String) {
        uncommittedPopups.remove(session)
        applyCosmetics(session, url)
        applyWalletScript(session)
        applyPasswordScript(session)
    }

    override fun onPageFinished(session: EngineSession, url: String) {
        val tab = tabFor(session) ?: return
        applyCosmetics(session, url)
        val state = session.state.value
        val page = pages[session]
        page?.documentFinished()
        if (!url.startsWith("http") || state.error != null || page?.failed == true || ownErrors.containsKey(tab.id)) return
        page?.loaded = true
        if (!tab.isPrivate) viewModelScope.launch { container.history.record(url, state.title) }
        if (pages[session]?.policy?.javaScript == true) {
            session.evaluate(ArticleExtractor.probeScript) { result -> readerAvailable[tab.id] = result == "true" }
            probePasswordField(session, tab)
        }
        if (session === mutableSession.value) {
            viewModelScope.launch { delay(900); if (session === mutableSession.value) captureThumbnail() }
        }
    }

    override fun onVisited(session: EngineSession, url: String, isReload: Boolean) {
        val tab = tabFor(session) ?: return
        if (!(url == "about:blank" && tab.url.isEmpty())) mutableTabs.update { TabReducer.update(it, tab.id, url = url) }
        val state = session.state.value
        // Single-page apps change the URL without loading a new document.
        val failed = state.error != null || pages[session]?.failed == true
        if (!state.loading && !isReload && !tab.isPrivate && url.startsWith("http") && !failed) {
            viewModelScope.launch { container.history.record(url, state.title) }
        }
    }

    override fun onTitle(session: EngineSession, url: String, title: String) {
        val tab = tabFor(session) ?: return
        mutableTabs.update { TabReducer.update(it, tab.id, title = title) }
        // Only a page that loaded may rename its visit: an error page, or a restored tab
        // showing the title it had when it failed, reports titles too.
        if (!tab.isPrivate && title.isNotEmpty() && pages[session]?.loaded == true) {
            viewModelScope.launch { container.history.updateTitle(url, title) }
        }
    }

    override fun onLoadFailed(session: EngineSession, error: PageError): Boolean {
        val tab = tabFor(session) ?: return false
        pages[session]?.apply {
            loaded = false
            failed = true
        }
        val original = httpsFallbacks.remove(error.url) ?: return false
        if (error.kind == PageErrorKind.OFFLINE || error.kind == PageErrorKind.DNS || error.kind == PageErrorKind.SAFE_BROWSING) return false
        // Through EVO's DNS an unknown name looks like a failed connection; HTTP won't help either.
        if (hostOf(error.url)?.let(container.dns::failureFor) != null) return false
        if (policyFor(original).toggles.httpsMode == HttpsMode.HTTPS_ONLY) {
            ownErrors[tab.id] = PageError(PageErrorKind.HTTPS_ONLY, original, error.description)
            viewModelScope.launch(Dispatchers.Main) { session.stop() }
        } else {
            hostOf(original)?.let(httpAllowedHosts::add)
            viewModelScope.launch(Dispatchers.Main) {
                mutableTabs.update { TabReducer.update(it, tab.id, url = original) }
                session.load(original)
                message = UiMessage("This site has no working HTTPS; loaded over HTTP")
            }
        }
        return true
    }

    override fun onNewWindow(session: EngineSession, userGesture: Boolean): EngineSession? {
        val opener = tabFor(session) ?: return null
        val policy = pages[session]?.policy ?: return null
        if (!userGesture && policy.toggles.blockPopups) {
            message = UiMessage("Popup blocked")
            return null
        }
        val select = !settings.openLinksInBackground && session === mutableSession.value
        if (select) captureThumbnail()
        val tab = newTabModel("", opener.isPrivate, opener.id)
        val profile = profileKindFor(opener)
        val created = runCatching { engine.createSession(hostContext, profile, configFor(tab, policy), this) }
            .onFailure { message = UiMessage("WebView isn't available on this device") }
            .getOrNull() ?: return null
        sessions[tab.id] = created
        tabIds[created] = tab.id
        pages[created] = PageContext(policy)
        popupOpeners[created] = pages[session]?.committed ?: opener.url
        uncommittedPopups.add(created)
        installCosmetics(created); installShieldGuard(created)
        installWallet(created, tab)
        installPasswords(created, tab)
        mutableTabs.update { TabReducer.open(it, tab, select) }
        if (select) activate() else message = UiMessage("Opened in a new tab", "Show") { select(tab.id) }
        return created
    }

    override fun onCloseWindow(session: EngineSession) {
        val tab = tabFor(session) ?: return
        viewModelScope.launch(Dispatchers.Main) { closeTab(tab.id, announce = false) }
    }

    override fun onFileChooser(session: EngineSession, request: FileChooserRequest): Boolean =
        session === mutableSession.value && bridge?.chooseFiles(request) == true

    override fun onPermissionRequest(session: EngineSession, prompt: PermissionPrompt) {
        val host = hostOf(prompt.origin) ?: prompt.origin
        val decisions = prompt.permissions.associateWith { decisionFor(host, it) }
        val asking = decisions.filterValues { it == PermissionDecision.ASK }.keys.toList()
        val allowed = decisions.filterValues { it == PermissionDecision.ALLOW }.keys.toList()
        when {
            asking.isNotEmpty() && session === mutableSession.value -> prompts.add(Prompt.Permission(session, prompt, host, asking))
            allowed.isNotEmpty() -> grantWithSystem(prompt, allowed)
            else -> prompt.deny()
        }
    }

    override fun onHttpAuth(session: EngineSession, request: HttpAuthRequest) {
        prompts.add(Prompt.Auth(session, request))
    }

    override fun onDownload(session: EngineSession, request: DownloadRequest) {
        requestDownload(session, request)
        val id = tabIds[session] ?: return
        // Posted because a session mustn't be destroyed inside its own callback.
        viewModelScope.launch(Dispatchers.Main) { leaveDownload(session, id, request.url) }
    }

    /** A link that turned out to be a download leaves the page it was on, or the new tab page. */
    private fun leaveDownload(session: EngineSession, tabId: String, downloadUrl: String) {
        if (sessions[tabId] !== session) return
        val tab = mutableTabs.value.tab(tabId) ?: return
        val page = session.state.value
        // A tab opened for this link alone has nothing of its own to show.
        val onlyFetched = session in uncommittedPopups ||
            (tab.openerId != null && UrlDisplay.isNewTab(page.url) && !page.canGoBack)
        when {
            !onlyFetched && page.url.isNotEmpty() -> {
                pages[session]?.let {
                    it.committed = page.url
                    it.pending = null
                }
                mutableTabs.update { TabReducer.update(it, tabId, url = page.url, title = page.title) }
            }
            // The page holds a blob: file until it has been read.
            downloadUrl.startsWith("blob:") -> Unit
            onlyFetched -> {
                // Blank, so it isn't kept under recently closed tabs.
                mutableTabs.update { TabReducer.update(it, tabId, url = "", title = "") }
                closeTab(tabId, announce = false)
            }
            else -> {
                release(tabId, keepState = false)
                fromHome.remove(tabId)
                mutableTabs.update { TabReducer.update(it, tabId, url = NEW_TAB_URL, title = "") }
                activate()
            }
        }
    }

    override fun onEnterFullscreen(session: EngineSession, view: View, exit: () -> Unit) {
        if (session !== mutableSession.value) {
            exit()
            return
        }
        fullscreen = Fullscreen(session, view, exit)
    }

    override fun onExitFullscreen(session: EngineSession) {
        if (fullscreen?.session === session) fullscreen = null
    }

    override fun onJsDialog(session: EngineSession, dialog: JsDialogRequest) {
        when {
            session in suppressedDialogs -> dialog.cancel()
            session !== mutableSession.value ->
                if (dialog.type == JsDialogType.BEFORE_UNLOAD) dialog.confirm(null) else dialog.cancel()
            else -> {
                val count = (dialogCounts[session] ?: 0) + 1
                dialogCounts[session] = count
                prompts.add(Prompt.Js(session, dialog, offerSuppress = count > 2))
            }
        }
    }

    override fun onContextMenu(session: EngineSession, target: ContextTarget) {
        contextTarget = session to target
    }

    override fun onRendererGone(session: EngineSession, crashed: Boolean) {
        val tabId = tabIds[session] ?: return
        val wasCurrent = session === mutableSession.value
        sessions.remove(tabId)
        forget(session)
        val tab = mutableTabs.value.tab(tabId) ?: return
        if (wasCurrent) {
            ownErrors[tabId] = PageError(PageErrorKind.CRASHED, tab.url)
        }
    }

    private fun settleToolbar(collapsed: Boolean) {
        settleJob?.cancel()
        toolbarTracking = false
        toolbarCollapse = if (collapsed) 1f else 0f
    }

    /**
     * The addressBar follows the scroll, then settles open or tucked once the page rests.
     */
    override fun onScroll(session: EngineSession, scrollY: Int, delta: Int) {
        if (session !== mutableSession.value) return
        if (!settings.collapseAddressBarOnScroll) return
        val density = getApplication<Application>().resources.displayMetrics.density
        if (GesturePolicy.isAtTop(scrollY, density)) {
            if (toolbarCollapse != 0f) settleToolbar(false)
            return
        }
        if (delta < 0) toolbarRevealTick++
        if (delta == 0 || (delta < 0 && !settings.addressBar.expandOnScrollUp)) return
        val distance = GesturePolicy.collapseDistancePx(density, settings.motion.gestureSensitivity)
        val next = (toolbarCollapse + delta / distance).coerceIn(0f, 1f)
        if (next != toolbarCollapse) {
            toolbarTracking = true
            toolbarCollapse = next
        }
        settleJob?.cancel()
        settleJob = viewModelScope.launch {
            delay(SETTLE_DELAY_MILLIS)
            settleToolbar(GesturePolicy.settlesCollapsed(toolbarCollapse))
        }
    }

    override fun onPull(session: EngineSession, distance: Float, released: Boolean) {
        if (session !== mutableSession.value || !settings.pullToRefresh) return
        val threshold = pullThreshold()
        if (released) {
            if (pullDistance >= threshold) session.reload()
            pullDistance = 0f
        } else {
            pullDistance = distance
        }
    }

    /** How far a page is pulled, in pixels, before letting go reloads it. */
    fun pullThreshold(): Float =
        GesturePolicy.pullThresholdPx(
            getApplication<Application>().resources.displayMetrics.density,
            settings.motion.gestureSensitivity,
        )

    override fun onMediaStateChanged(session: EngineSession, media: MediaState) {
        val tab = tabFor(session) ?: return
        container.media.update(session, media, UrlDisplay.titleOr(tab.title, tab.url), UrlDisplay.hostLabel(tab.url), tab.isPrivate)
    }

    companion object {
        /** Page-world fetch bridge name; keep in sync with ShieldGuard's JS. */
        private const val SHIELD_BRIDGE = "__evoShield"
        private const val IDLE_CHECK_MILLIS = 30_000L
        private const val SETTLE_DELAY_MILLIS = 180L
        private const val MAX_BLOB = 25 * 1024 * 1024
    }
}
