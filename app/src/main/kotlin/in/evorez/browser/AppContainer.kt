package `in`.evorez.browser

import dagger.Lazy
import `in`.evorez.browser.blocking.BlockerManager
import `in`.evorez.browser.data.ArticleRepository
import `in`.evorez.browser.data.BookmarkRepository
import `in`.evorez.browser.data.DownloadRepository
import `in`.evorez.browser.data.HistoryRepository
import `in`.evorez.browser.data.ProfileDatabases
import `in`.evorez.browser.data.SettingsStore
import `in`.evorez.browser.data.SiteSettingsRepository
import `in`.evorez.browser.data.StatsRepository
import `in`.evorez.browser.di.AppSettings
import `in`.evorez.browser.di.ApplicationScope
import `in`.evorez.browser.dns.EncryptedDns
import `in`.evorez.browser.downloads.DownloadController
import `in`.evorez.browser.engine.webview.WebViewEngine
import `in`.evorez.browser.media.MediaCenter
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.SiteSettings
import `in`.evorez.browser.reader.OfflineArticles
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The process-wide services the browser and its screens share, assembled by Hilt from
 * `di/Modules.kt`. The engine and whatever starts work of its own is created on first
 * use, so a process started only to finish a download doesn't load WebView.
 */
@Singleton
class AppContainer @Inject constructor(
    @ApplicationScope val scope: CoroutineScope,
    val settingsStore: SettingsStore,
    private val appSettings: AppSettings,
    val bookmarks: BookmarkRepository,
    val history: HistoryRepository,
    val siteSettings: SiteSettingsRepository,
    val profileDatabases: ProfileDatabases,
    /** The profile being browsed; repositories keep their own data apart by it. */
    val activeProfile: StateFlow<String>,
    val downloadRecords: DownloadRepository,
    val articles: ArticleRepository,
    val offlineArticles: OfflineArticles,
    val stats: StatsRepository,
    val dns: EncryptedDns,
    private val lazyEngine: Lazy<WebViewEngine>,
    private val lazyBlocker: Lazy<BlockerManager>,
    private val lazyDownloads: Lazy<DownloadController>,
    private val lazyMedia: Lazy<MediaCenter>,
) {
    /** Null until the stored settings have been read. */
    val settingsOrNull: StateFlow<BrowserSettings?> get() = appSettings.orNull
    val settings: BrowserSettings get() = appSettings.value

    /** Per-site overrides by host, kept in memory so request filtering can read them on any thread. */
    val siteMap: StateFlow<Map<String, SiteSettings>> by lazy {
        siteSettings.all.map { list -> list.associateBy { it.host } }.stateIn(scope, SharingStarted.Eagerly, emptyMap())
    }

    val engine: WebViewEngine get() = lazyEngine.get()
    val blocker: BlockerManager get() = lazyBlocker.get()
    val downloads: DownloadController get() = lazyDownloads.get()
    val media: MediaCenter get() = lazyMedia.get()

    init {
        scope.launch { settingsOrNull.filterNotNull().collect(dns::apply) }
    }

    fun updateSettings(transform: (BrowserSettings) -> BrowserSettings) = appSettings.update(transform)
}
