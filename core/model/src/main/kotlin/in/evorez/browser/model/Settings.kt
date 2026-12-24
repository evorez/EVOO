package `in`.evorez.browser.model

import kotlinx.serialization.Serializable

@Serializable enum class ThemeId { LIQUID_GLASS, OBSIDIAN, PORCELAIN, MIDNIGHT, SYSTEM }

@Serializable enum class AccentColor { SAPPHIRE, AMETHYST, CRIMSON, EMERALD, GOLDEN }

@Serializable enum class IconStyle { FINE, REGULAR, BOLD }

@Serializable enum class TypographyStyle { MODERN, EDITORIAL, SYSTEM, MONOSPACE }

@Serializable enum class TabOverviewStyle { GRID, LIST, CAROUSEL }

/**
 * The shape of the bottom toolbar. ISLAND is the latest design and the default; DOCK, FLOATING
 * and EXPANDED are the old styles from before it (an edge bar, a one-row glass pill, and a pill
 * with a navigation row under its address).
 */
@Serializable enum class ToolbarStyle { DOCK, FLOATING, EXPANDED, ISLAND }

/** Where the tab bar (the row of tab pills) sits; OFF hides it. */
@Serializable enum class TabBarPosition { OFF, TOP, BOTTOM, LEFT, RIGHT }

@Serializable enum class AnimationIntensity { FULL, SUBTLE, NONE }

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
enum class HomeSection { GREETING, SEARCH, SHORTCUTS, FAVORITES, FREQUENT, RECENTLY_CLOSED, PRIVACY_STATS }

@Serializable enum class ClearableData { HISTORY, COOKIES, CACHE, SITE_STORAGE, PERMISSIONS, DOWNLOAD_RECORDS }

@Serializable
data class PrivacyToggles(
    val blockAds: Boolean = true,
    val blockTrackers: Boolean = true,
    val cosmeticFiltering: Boolean = true,
    val blockPopups: Boolean = true,
    /** Pop-ups are allowed while a video is playing, even when [blockPopups] is on. */
    val allowPopupsDuringVideo: Boolean = true,
    val blockThirdPartyCookies: Boolean = true,
    /** Third-party cookies are allowed for sign-in providers (Google, Apple, …) even when blocked. */
    val allowSignInCookies: Boolean = true,
    /** Pop-ups to sign-in providers are allowed even when [blockPopups] is on. */
    val allowSignInPopups: Boolean = true,
    val blockThirdPartyScripts: Boolean = false,
    val blockThirdPartyFrames: Boolean = false,
    val httpsMode: HttpsMode = HttpsMode.HTTPS_FIRST,
    val stripTrackingParams: Boolean = true,
    val safeBrowsing: Boolean = true,
)

@Serializable
data class QuickLink(val title: String, val url: String)

@Serializable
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

@Serializable
data class BrowserSettings(
    // Appearance
    val theme: ThemeId = ThemeId.LIQUID_GLASS,
    val accent: AccentColor = AccentColor.SAPPHIRE,
    /** An ARGB colour chosen by the user, used instead of [accent]. */
    val customAccent: Long? = null,
    val density: UiDensity = UiDensity.COMFORTABLE,
    val glass: GlassSettings = GlassSettings(),
    val motion: MotionSettings = MotionSettings(),
    /** The toolbar shrinks to one small row while a page is scrolled down. */
    val minimizeToolbar: Boolean = true,
    /** Dock, floating, expanded or island shape of the bottom toolbar. */
    val toolbarStyle: ToolbarStyle = ToolbarStyle.ISLAND,
    /** The tab bar of glass tab pills: off, or along one edge of the screen. */
    val tabBarPosition: TabBarPosition = TabBarPosition.BOTTOM,
    val iconStyle: IconStyle = IconStyle.REGULAR,
    val typography: TypographyStyle = TypographyStyle.MODERN,
    val tabOverviewStyle: TabOverviewStyle = TabOverviewStyle.GRID,
    val animationIntensity: AnimationIntensity = AnimationIntensity.FULL,
    val haptics: Boolean = true,
    val websiteDarkMode: Boolean = false,
    val highContrast: Boolean = false,
    val textZoomPercent: Int = 100,
    val forceEnableZoom: Boolean = false,
    // Navigation and gestures
    val swipeTabs: Boolean = true,
    val swipeUpOverview: Boolean = true,
    val edgeHistorySwipe: Boolean = true,
    val pullToRefresh: Boolean = true,
    // Tabs
    val maxTabs: Int = MAX_TABS,
    /** Background tabs untouched for this many minutes give up their memory; 0 never does. */
    val suspendAfterMinutes: Int = 5,
    val restoreTabs: Boolean = true,
    val openLinksInBackground: Boolean = false,
    // Home
    val homeSections: List<HomeSection> = HomeSection.entries.toList(),
    /** The address bar is always at hand, so the page doesn't repeat it unless asked to. */
    val hiddenHomeSections: Set<HomeSection> = setOf(HomeSection.SEARCH),
    val greeting: String = "",
    val homeBackdrop: HomeBackdrop = HomeBackdrop.AURORA,
    val wallpaperFile: String? = null,
    val shortcuts: List<QuickLink> = emptyList(),
    // Search
    val searchEngineId: String = "duckduckgo",
    val customSearchEngines: List<SearchEngine> = emptyList(),
    val remoteSuggestions: Boolean = false,
    val localSuggestions: Boolean = true,
    // Privacy and security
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
    val enabledFilterLists: Set<String> = setOf("evo-baseline", "easylist", "easyprivacy", "hagezi-pro-mini", "adaway"),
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
    /** Several connections for one file; "2×" in the app. */
    val fastDownloads: Boolean = true,
    // Media
    val autoPictureInPicture: Boolean = true,
    val backgroundPlayback: Boolean = false,
    val landscapeFullscreenVideo: Boolean = true,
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
) {
    fun withGlass(transform: (GlassSettings) -> GlassSettings) = copy(glass = transform(glass).sanitized())

    fun withMotion(transform: (MotionSettings) -> MotionSettings) = copy(motion = transform(motion).sanitized())
}
