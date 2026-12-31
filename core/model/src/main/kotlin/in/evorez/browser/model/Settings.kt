package `in`.evorez.browser.model

import androidx.compose.runtime.Immutable
import kotlin.math.roundToInt
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** The three looks: follow the system, always dark (Obsidian), always light. */
@Serializable(with = ThemeIdSerializer::class)
enum class ThemeId { SYSTEM, OBSIDIAN, LIGHT }

/**
 * Reads themes saved by older versions too: Liquid Glass followed the system,
 * Midnight was a dark theme and Porcelain was the light one.
 */
private object ThemeIdSerializer : KSerializer<ThemeId> {
    override val descriptor = PrimitiveSerialDescriptor("in.evorez.browser.model.ThemeId", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: ThemeId) = encoder.encodeString(value.name)

    override fun deserialize(decoder: Decoder): ThemeId = when (val name = decoder.decodeString()) {
        "SYSTEM", "LIQUID_GLASS" -> ThemeId.SYSTEM
        "OBSIDIAN", "MIDNIGHT" -> ThemeId.OBSIDIAN
        "LIGHT", "PORCELAIN" -> ThemeId.LIGHT
        else -> throw SerializationException("Unknown theme: $name")
    }
}

@Serializable enum class AccentColor { SAPPHIRE, AMETHYST, CRIMSON, EMERALD, GOLDEN }

/** A browsing profile: its display [name]; the [id] is also its engine store name (empty for the built-in one). */
@Serializable
data class ProfileInfo(
    val id: String,
    val name: String,
)

@Serializable enum class AddressBarLayout { COMPACT_PILL, EXPANDED, TOP_BAR, BOTTOM_BAR, IMMERSIVE, SPLIT }

@Serializable enum class BlurQuality { OFF, BALANCED, HIGH }

@Serializable enum class IconStyle { FINE, REGULAR, BOLD }

@Serializable enum class TypographyStyle { MODERN, EDITORIAL, SYSTEM, MONOSPACE, EVO }

/** App-level fullscreen: IMMERSIVE also hides the system bars. In both modes the address bar rests collapsed until tapped open. */
@Serializable enum class FullscreenMode { OFF, FULLSCREEN, IMMERSIVE }

@Serializable enum class TabOverviewStyle { GRID, LIST, CAROUSEL }

@Serializable enum class AnimationIntensity { FULL, SUBTLE, NONE }

@Serializable enum class HandMode { RIGHT, LEFT }

@Serializable enum class DoubleTapAction { NONE, MINIMIZE, SCROLL_TOP, RELOAD, NEW_TAB, TAB_OVERVIEW, READER, SHARE }

/** Which of the display's refresh rates EVO asks for. */
@Serializable
enum class RefreshRate(val hertz: Int?) { SYSTEM(null), HZ_60(60), HZ_90(90), HZ_120(120), HIGHEST(Int.MAX_VALUE) }

@Serializable enum class UiDensity(val scale: Float) { COMPACT(0.92f), COMFORTABLE(1f), LARGE(1.1f) }

@Serializable enum class PerformancePreset { BATTERY_SAVER, BALANCED, HIGH }

@Serializable enum class ProtectionLevel { STANDARD, BALANCED, STRICT, CUSTOM }

@Serializable enum class HttpsMode { OFF, HTTPS_FIRST, HTTPS_ONLY }

@Serializable enum class PermissionDecision { ASK, ALLOW, BLOCK }

@Serializable enum class UserAgentProfile { DEFAULT, DESKTOP_LINUX, DESKTOP_MAC, IPHONE, CUSTOM }

@Serializable
enum class HomeSection { GREETING, SEARCH, SHORTCUTS, FAVORITES, FREQUENT, RECENTLY_CLOSED, PRIVACY_STATS, YOUTUBE_SEARCH }

@Serializable enum class ClearableData { HISTORY, COOKIES, CACHE, SITE_STORAGE, PERMISSIONS, DOWNLOAD_RECORDS }

@Serializable
data class PrivacyToggles(
    val blockAds: Boolean = true,
    val blockTrackers: Boolean = true,
    val cosmeticFiltering: Boolean = true,
    val blockPopups: Boolean = true,
    val blockThirdPartyCookies: Boolean = false,
    val blockThirdPartyScripts: Boolean = false,
    val blockThirdPartyFrames: Boolean = false,
    val httpsMode: HttpsMode = HttpsMode.HTTPS_FIRST,
    val stripTrackingParams: Boolean = true,
    val safeBrowsing: Boolean = true,
)

@Serializable
data class QuickLink(val title: String, val url: String)

@Serializable
@Immutable
data class SearchEngine(
    val id: String,
    val name: String,
    /** Query template; `%s` is replaced with the URL-encoded query. */
    val searchUrl: String,
    /** OpenSearch-style suggestion endpoint returning `[query, [suggestions]]`. */
    val suggestUrl: String? = null,
    val keyword: String? = null,
    val builtIn: Boolean = false,
)

@Serializable
@Immutable
data class DnsProfile(
    val id: String,
    val name: String,
    val dohUrl: String? = null,
    val dotHost: String? = null,
    /** Addresses used to reach the resolver without recursing through itself. */
    val bootstrapIps: List<String> = emptyList(),
    val builtIn: Boolean = false,
)

@Serializable enum class ReaderTheme { PAPER, SEPIA, OBSIDIAN, SOFT_GREY, CUSTOM }

@Serializable
data class ReaderPreferences(
    val theme: ReaderTheme = ReaderTheme.PAPER,
    val serif: Boolean = true,
    val fontSizeSp: Int = 19,
    val lineHeightPercent: Int = 160,
    val paragraphSpacingPercent: Int = 100,
    val widthChars: Int = 68,
    val customBackground: Long = 0xFFF4F1EA,
    val customText: Long = 0xFF222222,
    val showImages: Boolean = true,
)

@Serializable
data class CustomFilterList(val id: String, val name: String, val url: String)

/** The most tabs of one kind EVO keeps open. */
const val MAX_TABS = 99

/** The shortcuts that can appear in the Toolbar (the 3-dots menu); every one of them can be hidden. */
@Serializable
enum class ToolbarShortcut(val title: String) {
    NEW_TAB("New tab"),
    NEW_INCOGNITO_TAB("New incognito tab"),
    BOOKMARKS("Bookmarks"),
    HISTORY("History"),
    DOWNLOADS("Downloads"),
    FIND_IN_PAGE("Find in page"),
    BOOKMARK_PAGE("Add to bookmarks"),
    SHARE_PAGE("Share page"),
    COPY_LINK("Copy link"),
    DESKTOP_SITE("Desktop site"),
    DARK_MODE("Dark mode"),
    HIGH_CONTRAST("High contrast"),
    LITE_MODE("Lite Mode"),
    PRIVATE_DNS("Private DNS"),
    ALL_TABS("All tabs"),
    READING_LIST("Reading list"),
    PIN_TAB("Pin tab"),
    DUPLICATE_TAB("Duplicate tab"),
    CLOSE_TAB("Close current tab"),
    CLOSE_OTHER_TABS("Close other tabs"),
    REOPEN_CLOSED_TAB("Reopen closed tab"),
    RELOAD("Reload"),
    STOP_LOADING("Stop loading"),
    BACK("Back"),
    FORWARD("Forward"),
    HOME("Home"),
    READER_VIEW("Reader view"),
    SITE_SETTINGS("Site settings"),
    SPLIT_VIEW("Split view"),
    FULLSCREEN("Fullscreen"),
    ADD_TO_HOME("Add to Home screen"),
    PRINT("Print or save as PDF"),
    SAVE_OFFLINE("Save page for offline"),
    QR_CODE("Show QR code"),
    PRIVACY_DASHBOARD("Privacy dashboard"),
    SETTINGS("Settings"),
    PROFILES("Profiles"),
    EXIT("Exit"),
}

/** Menu entries added in the fuller Toolbar menu; installs from before get them shown by default. */
val NEW_TOOLBAR_SHORTCUTS: Set<ToolbarShortcut> = setOf(
    ToolbarShortcut.COPY_LINK,
    ToolbarShortcut.PIN_TAB,
    ToolbarShortcut.DUPLICATE_TAB,
    ToolbarShortcut.CLOSE_TAB,
    ToolbarShortcut.CLOSE_OTHER_TABS,
    ToolbarShortcut.REOPEN_CLOSED_TAB,
    ToolbarShortcut.STOP_LOADING,
    ToolbarShortcut.BACK,
    ToolbarShortcut.HOME,
    ToolbarShortcut.SETTINGS,
    ToolbarShortcut.PROFILES,
    ToolbarShortcut.EXIT,
)

@Serializable
@Immutable
data class BrowserSettings(
    // Appearance
    val theme: ThemeId = ThemeId.SYSTEM,
    val accent: AccentColor = AccentColor.SAPPHIRE,
    /** An ARGB colour chosen by the user, used instead of [accent]. */
    val customAccent: Long? = null,
    val density: UiDensity = UiDensity.COMPACT,
    @SerialName("toolbarLayout") val addressBarLayout: AddressBarLayout = AddressBarLayout.COMPACT_PILL,
    /** Null until changed; read through [glass]. */
    @SerialName("glass") val savedGlass: GlassSettings? = null,
    @SerialName("toolbar") val savedAddressBar: AddressBarSettings? = null,
    @SerialName("tabBar") val savedTabBar: TabBarSettings? = null,
    @SerialName("motion") val savedMotion: MotionSettings? = null,
    val userPresets: List<LookPreset> = emptyList(),
    // Glass values saved by 0.1.0-preview.1, read only while [savedGlass] is null.
    val glassOpacity: Float = 0.62f,
    val glassBlurDp: Float = 22f,
    val glassRefraction: Float = 0.5f,
    val blurQuality: BlurQuality = BlurQuality.BALANCED,
    val cornerRadiusDp: Float = 28f,
    val adaptiveTint: Boolean = false,
    val iconStyle: IconStyle = IconStyle.BOLD,
    val typography: TypographyStyle = TypographyStyle.MODERN,
    val tabOverviewStyle: TabOverviewStyle = TabOverviewStyle.GRID,
    val animationIntensity: AnimationIntensity = AnimationIntensity.FULL,
    val haptics: Boolean = true,
    val websiteDarkMode: Boolean = false,
    val highContrast: Boolean = false,
    val textZoomPercent: Int = 100,
    val forceEnableZoom: Boolean = false,
    // Navigation and gestures
    val handMode: HandMode = HandMode.RIGHT,
    val swipeTabs: Boolean = true,
    val swipeUpOverview: Boolean = false,
    val swipeDownCollapse: Boolean = true,
    val edgeHistorySwipe: Boolean = true,
    val pullToRefresh: Boolean = true,
    val doubleTapAction: DoubleTapAction = DoubleTapAction.MINIMIZE,
    @SerialName("collapseToolbarOnScroll") val collapseAddressBarOnScroll: Boolean = true,
    // Tabs
    val maxTabs: Int = MAX_TABS,
    /** Background tabs untouched for this many minutes give up their memory; 0 never does. */
    /** Background-tab retention (FIX-14): 0 keeps sessions until memory pressure. */
    val suspendAfterMinutes: Int = 15,
    val restoreTabs: Boolean = true,
    val openLinksInBackground: Boolean = false,
    // Home
    val homeSections: List<HomeSection> = listOf(HomeSection.SHORTCUTS, HomeSection.FAVORITES, HomeSection.RECENTLY_CLOSED, HomeSection.PRIVACY_STATS),
    /** The address bar is always at hand, so the page doesn't repeat it unless asked to. */
    val hiddenHomeSections: Set<HomeSection> = setOf(HomeSection.SEARCH),
    val greeting: String = "",
    val homeBackdrop: HomeBackdrop = HomeBackdrop.AURORA,
    val wallpaperFile: String? = null,
    val shortcuts: List<QuickLink> = emptyList(),
    // Search
    val searchEngineId: String = "google",
    val customSearchEngines: List<SearchEngine> = emptyList(),
    val remoteSuggestions: Boolean = false,
    val localSuggestions: Boolean = true,
    /** Searches typed in the address bar open in a new tab instead of the current one. */
    val searchInNewTab: Boolean = false,
    // Privacy and security
    /** EVO2-10: Evo Shield master switch; off disables all rule blocking. */
    val shieldEnabled: Boolean = true,
    val protection: ProtectionLevel = ProtectionLevel.BALANCED,
    val customProtection: PrivacyToggles = PrivacyToggles(),
    /** Tell sites not to track, through headers and the matching page properties. */
    val doNotTrack: Boolean = true,
    val appLock: Boolean = false,
    val privateTabLock: Boolean = false,
    val privateScreenshotProtection: Boolean = true,
    val markPrivateClipboardSensitive: Boolean = true,
    val clearOnExit: Set<ClearableData> = emptySet(),
    // Content blocking
    val enabledFilterLists: Set<String> = setOf("evo-baseline", "easylist", "easyprivacy"),
    /** One-shot: installs saved before Evo Shield restored ads get EasyList added once. */
    val filterListsV2: Boolean = false,
    val customFilterLists: List<CustomFilterList> = emptyList(),
    val userRules: String = "",
    val allowlist: Set<String> = emptySet(),
    val autoUpdateFilterLists: Boolean = true,
    // DNS: null uses Android's resolver (and its Private DNS setting); a profile id makes
    // EVO resolve names for its pages with that resolver through a loopback proxy.
    val encryptedDnsProfileId: String? = null,
    val customDnsProfiles: List<DnsProfile> = emptyList(),
    // Reader
    val reader: ReaderPreferences = ReaderPreferences(),
    // Downloads
    val downloadTreeUri: String? = null,
    val confirmDownloads: Boolean = true,
    /** 2X mode: split downloads into parallel byte ranges (see DownloadController). */
    val fastDownloads: Boolean = false,
    /**
     * Parallel connections for segmented downloads (FIX-07): 0 = Auto.
     * Auto picks adaptively (4 on Wi-Fi, 2 on metered mobile data, only
     * above the minimum file size). Explicit values are capped at 32.
     */
    val downloadConnections: Int = 0,
    /** Max simultaneous downloads (FIX-07 queue). */
    val maxSimultaneousDownloads: Int = 3,
    val wifiOnlyDownloads: Boolean = false,
    /** Speed cap in KB/s for transfers (0 = no cap). */
    val downloadSpeedLimitKBps: Int = 0,
    /** Pause new transfers when the battery drops below this percent (0 = off). */
    val downloadMinBatteryPercent: Int = 0,
    /** Which shortcuts the Toolbar (3-dots) menu shows; all by default. */
    val toolbarShortcuts: Set<ToolbarShortcut> = ToolbarShortcut.entries.toSet(),
    /** True once [NEW_TOOLBAR_SHORTCUTS] were offered to this install; see SettingsStore. */
    val toolbarShortcutsV2: Boolean = false,
    /** True once the Fullscreen shortcut joined the Toolbar menu; see SettingsStore. */
    val toolbarShortcutsV3: Boolean = false,
    /** True once the Split view shortcut joined the Toolbar menu; see SettingsStore. */
    val toolbarShortcutsV4: Boolean = false,
    /** True once the High contrast shortcut joined the Toolbar menu; see SettingsStore. */
    val toolbarShortcutsV5: Boolean = false,
    /** True once the Lite Mode shortcut joined the Toolbar menu; see SettingsStore. */
    val toolbarShortcutsV6: Boolean = false,
    /** EVO2-15: menu destinations open as compact popups instead of full pages. */
    val evoPopup: Boolean = true,
    /**
     * Lite Mode (Batch 3 rework): independent of High Contrast. When on, no
     * backdrop processing, transparency, refraction, specular/highlight
     * lighting or shadows run anywhere; surfaces are opaque. Toggling it
     * never reads or writes [highContrast], and off restores the saved
     * glass configuration unchanged.
     */
    val liteMode: Boolean = false,
    /** EVO2-26: reuse the user's glass configuration on Settings surfaces. */
    val applyGlassToSettings: Boolean = false,
    /** EVO2-09: private-tab downloads may keep history entries — explicit opt-in only. */
    val keepPrivateDownloadHistory: Boolean = false,
    /** EVO2-20: serve Android Custom Tabs when other apps ask. */
    val customTabsEnabled: Boolean = true,
    /** EVO2-18: offer to save logins and fill them, after an unlock prompt. */
    val passwordManagerEnabled: Boolean = true,
    // Media
    val autoPictureInPicture: Boolean = true,
    val backgroundPlayback: Boolean = false,
    val landscapeFullscreenVideo: Boolean = true,
    /** Fullscreen browsing mode; IMMERSIVE also hides the system bars. */
    val fullscreenMode: FullscreenMode = FullscreenMode.OFF,
    // Website permission defaults
    val cameraDefault: PermissionDecision = PermissionDecision.ASK,
    val microphoneDefault: PermissionDecision = PermissionDecision.ASK,
    val locationDefault: PermissionDecision = PermissionDecision.ASK,
    // Performance and advanced
    val performance: PerformancePreset = PerformancePreset.BALANCED,
    val refreshRate: RefreshRate = RefreshRate.HIGHEST,
    val userAgentProfile: UserAgentProfile = UserAgentProfile.DEFAULT,
    val customUserAgent: String = "",
    val javaScriptEnabled: Boolean = true,
    /** The welcome screens were finished or skipped. */
    val onboardingDone: Boolean = false,
    // Profiles: separate tabs, history, bookmarks, site settings and web data per profile.
    // The built-in profile (empty id) keeps the original storage, so upgrades lose nothing.
    val profiles: List<ProfileInfo> = listOf(ProfileInfo(id = "", name = "Personal")),
    val activeProfileId: String = "",
    /** Engine profiles that could not be deleted yet; retried at start. */
    val pendingProfileDeletes: List<String> = emptyList(),
) {
    val glass: GlassSettings get() = savedGlass ?: previewOneGlass()

    /** Until changed, follows the layout chosen in 0.1.0-preview.1. */
    val addressBar: AddressBarSettings
        get() = savedAddressBar ?: AddressBarSettings(
            style = when (addressBarLayout) {
                AddressBarLayout.EXPANDED -> AddressBarStyle.EXPANDED
                AddressBarLayout.TOP_BAR, AddressBarLayout.BOTTOM_BAR -> AddressBarStyle.BAR
                AddressBarLayout.SPLIT -> AddressBarStyle.SPLIT
                AddressBarLayout.COMPACT_PILL, AddressBarLayout.IMMERSIVE -> AddressBarStyle.ISLANDS
            },
            position = if (addressBarLayout == AddressBarLayout.TOP_BAR) PillPosition.TOP else PillPosition.BOTTOM,
            hideWhenScrolling = addressBarLayout == AddressBarLayout.IMMERSIVE,
        )

    /** The tab bar, apart from the addressBar: off until asked for. */
    val tabBar: TabBarSettings get() = savedTabBar ?: TabBarSettings()

    /** The profile being browsed; the built-in one when the stored id is unknown. */
    val activeProfile: ProfileInfo
        get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull { it.id.isEmpty() } ?: ProfileInfo("", "Personal")

    val motion: MotionSettings get() = savedMotion ?: MotionSettings()

    fun withGlass(transform: (GlassSettings) -> GlassSettings) = copy(savedGlass = transform(glass).sanitized())

    fun withAddressBar(transform: (AddressBarSettings) -> AddressBarSettings) = copy(savedAddressBar = transform(addressBar).sanitized())

    fun withTabBar(transform: (TabBarSettings) -> TabBarSettings) = copy(savedTabBar = transform(tabBar).sanitized())

    fun withMotion(transform: (MotionSettings) -> MotionSettings) = copy(savedMotion = transform(motion).sanitized())

    fun withPreset(preset: LookPreset) = copy(
        savedGlass = preset.glass.sanitized(),
        savedAddressBar = preset.addressBar.sanitized(),
        savedMotion = preset.motion.sanitized(),
    )

    /** Glass set up in 0.1.0-preview.1 keeps its character; untouched values get the new defaults. */
    private fun previewOneGlass(): GlassSettings {
        var glass = GlassSettings()
        if (glassOpacity != 0.62f) glass = glass.copy(transparency = ((1 - glassOpacity) * 100).roundToInt())
        if (glassBlurDp != 22f) glass = glass.copy(blurRadius = glassBlurDp.roundToInt())
        if (glassRefraction != 0.5f) glass = glass.copy(refraction = (glassRefraction * 100).roundToInt())
        if (blurQuality == BlurQuality.OFF) glass = glass.copy(blur = false)
        if (cornerRadiusDp != 28f) glass = glass.copy(rounding = (cornerRadiusDp / 28f * 100).roundToInt())
        return glass.sanitized()
    }
}
