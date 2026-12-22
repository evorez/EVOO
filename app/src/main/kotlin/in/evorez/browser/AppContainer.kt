package `in`.evorez.browser

import android.content.Context
import `in`.evorez.browser.blocking.BlockerManager
import `in`.evorez.browser.data.ArticleRepository
import `in`.evorez.browser.data.BookmarkRepository
import `in`.evorez.browser.data.DownloadRepository
import `in`.evorez.browser.data.HistoryRepository
import `in`.evorez.browser.data.SettingsStore
import `in`.evorez.browser.data.SiteSettingsRepository
import `in`.evorez.browser.data.StatsRepository
import `in`.evorez.browser.data.db.EvoDatabase
import `in`.evorez.browser.dns.EncryptedDns
import `in`.evorez.browser.downloads.DownloadController
import `in`.evorez.browser.engine.webview.WebViewEngine
import `in`.evorez.browser.media.MediaCenter
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.SiteSettings
import `in`.evorez.browser.reader.OfflineArticles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Process-wide dependencies, created once by [EvoApplication]. */
class AppContainer(private val app: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val database by lazy { EvoDatabase.create(app) }
    val settingsStore = SettingsStore(app)

    /** Null until the stored settings have been read. */
    val settingsOrNull: StateFlow<BrowserSettings?> = settingsStore.settings.stateIn(scope, SharingStarted.Eagerly, null)
    val settings: BrowserSettings get() = settingsOrNull.value ?: BrowserSettings()

    val bookmarks by lazy { BookmarkRepository(database) }
    val history by lazy { HistoryRepository(database) }
    val siteSettings by lazy { SiteSettingsRepository(database) }
    val downloadRecords by lazy { DownloadRepository(database) }
    val articles by lazy { ArticleRepository(database) }
    val offlineArticles by lazy { OfflineArticles(app, articles, dns::open) }
    val stats by lazy { StatsRepository(database) }

    /** Per-site overrides by host, kept in memory so request filtering can read them on any thread. */
    val siteMap: StateFlow<Map<String, SiteSettings>> by lazy {
        siteSettings.all.map { list -> list.associateBy { it.host } }.stateIn(scope, SharingStarted.Eagerly, emptyMap())
    }

    val dns = EncryptedDns()
    val engine by lazy { WebViewEngine(app).also { it.proxyCredentials = dns::credentialsFor } }
    val blocker by lazy { BlockerManager(app, settingsStore, scope, dns::open) }
    val downloads by lazy { DownloadController(app, this) }
    val media by lazy { MediaCenter(app) }

    init {
        scope.launch { settingsOrNull.filterNotNull().collect(dns::apply) }
    }

    fun updateSettings(transform: (BrowserSettings) -> BrowserSettings) {
        scope.launch { settingsStore.update(transform) }
    }
}
