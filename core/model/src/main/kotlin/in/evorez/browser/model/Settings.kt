package `in`.evorez.browser.model

import kotlin.math.roundToInt
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable enum class ThemeId { LIQUID_GLASS, OBSIDIAN, PORCELAIN, MIDNIGHT, SYSTEM }

@Serializable enum class AccentColor { SAPPHIRE, AMETHYST, CRIMSON, EMERALD, GOLDEN }

/** A browsing profile: its display [name]; the [id] is also its engine store name (empty for the built-in one). */
@Serializable
data class ProfileInfo(
    val id: String,
    val name: String,
)

@Serializable enum class ToolbarLayout { COMPACT_PILL, EXPANDED, TOP_BAR, BOTTOM_BAR, IMMERSIVE, SPLIT }

@Serializable enum class BlurQuality { OFF, BALANCED, HIGH }

@Serializable enum class IconStyle { FINE, REGULAR, BOLD }

@Serializable enum class TypographyStyle { MODERN, EDITORIAL, SYSTEM, MONOSPACE }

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
enum class HomeSection { GREETING, SEARCH, SHORTCUTS, FAVORITES, FREQUENT, RECENTLY_CLOSED, PRIVACY_STATS }

@Serializable enum class ClearableData { HISTORY, COOKIES, CACHE, SITE_STORAGE, PERMISSIONS, DOWNLOAD_RECORDS }

@Serializable
data class PrivacyToggles(
    val blockAds: Boolean = true,
    val blockTrackers: Boolean = true,
    val cosmeticFiltering: Boolean = true,
    val blockPopups: Boolean = true,
    val blockThirdPartyCookies: Boolean = true,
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
    val density: UiDensity = UiDensity.COMPACT,
    val toolbarLayout: ToolbarLayout = ToolbarLayout.COMPACT_PILL,
    /** Null until changed; read through [glass]. */
    @SerialName("glass") val savedGlass: GlassSettings? = null,
    @SerialName("toolbar") val savedToolbar: ToolbarSettings? = null,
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
    val collapseToolbarOnScroll: Boolean = true,
    // Tabs
    val maxTabs: Int = MAX_TABS,
    /** Background tabs untouched for this many minutes give up their memory; 0 never does. */
    val suspendAfterMinutes: Int = 5,
    val restoreTabs: Boolean = true,
    val openLinksInBackground: Boolean = false,
    // Home
    val homeSections: List<HomeSection> = listOf(HomeSection.SHORTCUTS, HomeSection.RECENTLY_CLOSED, HomeSection.PRIVACY_STATS),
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
    val enabledFilterLists: Set<String> = setOf("evo-baseline", "easylist", "easyprivacy"),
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
    // Profiles: separate tabs, history, bookmarks, site settings and web data per profile.
    // The built-in profile (empty id) keeps the original storage, so upgrades lose nothing.
    val profiles: List<ProfileInfo> = listOf(ProfileInfo(id = "", name = "Personal")),
    val activeProfileId: String = "",
    /** Engine profiles that could not be deleted yet; retried at start. */
    val pendingProfileDeletes: List<String> = emptyList(),
) {
    val glass: GlassSettings get() = savedGlass ?: previewOneGlass()

    /** Until changed, follows the layout chosen in 0.1.0-preview.1. */
    val toolbar: ToolbarSettings
        get() = savedToolbar ?: ToolbarSettings(
            style = when (toolbarLayout) {
                ToolbarLayout.EXPANDED -> ToolbarStyle.EXPANDED
                ToolbarLayout.TOP_BAR, ToolbarLayout.BOTTOM_BAR -> ToolbarStyle.BAR
                ToolbarLayout.SPLIT -> ToolbarStyle.SPLIT
                ToolbarLayout.COMPACT_PILL, ToolbarLayout.IMMERSIVE -> ToolbarStyle.ISLANDS
            },
            position = if (toolbarLayout == ToolbarLayout.TOP_BAR) PillPosition.TOP else PillPosition.BOTTOM,
            hideWhenScrolling = toolbarLayout == ToolbarLayout.IMMERSIVE,
        )

    /** The tab bar, apart from the toolbar: off until asked for. */
    val tabBar: TabBarSettings get() = savedTabBar ?: TabBarSettings()

    /** The profile being browsed; the built-in one when the stored id is unknown. */
    val activeProfile: ProfileInfo
        get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull { it.id.isEmpty() } ?: ProfileInfo("", "Personal")

    val motion: MotionSettings get() = savedMotion ?: MotionSettings()

    fun withGlass(transform: (GlassSettings) -> GlassSettings) = copy(savedGlass = transform(glass).sanitized())

    fun withToolbar(transform: (ToolbarSettings) -> ToolbarSettings) = copy(savedToolbar = transform(toolbar).sanitized())

    fun withTabBar(transform: (TabBarSettings) -> TabBarSettings) = copy(savedTabBar = transform(tabBar).sanitized())

    fun withMotion(transform: (MotionSettings) -> MotionSettings) = copy(savedMotion = transform(motion).sanitized())

    fun withPreset(preset: LookPreset) = copy(
        savedGlass = preset.glass.sanitized(),
        savedToolbar = preset.toolbar.sanitized(),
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
