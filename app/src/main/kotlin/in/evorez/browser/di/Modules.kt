package `in`.evorez.browser.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import `in`.evorez.browser.blocking.BlockerManager
import `in`.evorez.browser.data.ArticleRepository
import `in`.evorez.browser.data.BookmarkRepository
import `in`.evorez.browser.data.DownloadRepository
import `in`.evorez.browser.data.HistoryRepository
import `in`.evorez.browser.data.SettingsStore
import `in`.evorez.browser.data.SiteSettingsRepository
import `in`.evorez.browser.data.ProfileDatabases
import `in`.evorez.browser.data.StatsRepository
import `in`.evorez.browser.data.db.EvoDatabase
import `in`.evorez.browser.dns.EncryptedDns
import `in`.evorez.browser.engine.webview.WebViewEngine
import `in`.evorez.browser.media.MediaCenter
import `in`.evorez.browser.reader.OfflineArticles
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Work that outlives any screen; runs on the main thread unless it switches itself. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

/** Storage: the settings document and the Room database behind its repositories. */
@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides @Singleton @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Provides @Singleton
    fun settingsStore(@ApplicationContext context: Context) = SettingsStore(context)

    @Provides @Singleton
    fun profileDatabases(@ApplicationContext context: Context) = ProfileDatabases(context)

    /** The built-in profile's database, holding downloads, articles and stats. */
    @Provides @Singleton
    fun database(databases: ProfileDatabases): EvoDatabase = databases.dbFor("")

    /** The profile being browsed, following the saved settings. */
    @Provides @Singleton
    fun activeProfile(appSettings: AppSettings, @ApplicationScope scope: CoroutineScope): StateFlow<String> =
        appSettings.orNull.filterNotNull().map { it.activeProfileId }.distinctUntilChanged()
            .stateIn(scope, SharingStarted.Eagerly, "")

    @Provides @Singleton fun bookmarks(databases: ProfileDatabases, activeProfile: StateFlow<String>) = BookmarkRepository(databases, activeProfile)
    @Provides @Singleton fun history(databases: ProfileDatabases, activeProfile: StateFlow<String>) = HistoryRepository(databases, activeProfile)
    @Provides @Singleton fun siteSettings(databases: ProfileDatabases, activeProfile: StateFlow<String>) = SiteSettingsRepository(databases, activeProfile)
    @Provides @Singleton fun downloads(database: EvoDatabase) = DownloadRepository(database)
    @Provides @Singleton fun articles(database: EvoDatabase) = ArticleRepository(database)
    @Provides @Singleton fun stats(database: EvoDatabase) = StatsRepository(database)
}

/** The web engine and what sits between it and the network. */
@Module
@InstallIn(SingletonComponent::class)
object EngineModule {
    @Provides @Singleton
    fun dns() = EncryptedDns()

    @Provides @Singleton
    fun engine(@ApplicationContext context: Context, dns: EncryptedDns): WebViewEngine =
        WebViewEngine(context).also { it.proxyCredentials = dns::credentialsFor }

    @Provides @Singleton
    fun blocker(
        @ApplicationContext context: Context,
        store: SettingsStore,
        @ApplicationScope scope: CoroutineScope,
        dns: EncryptedDns,
    ) = BlockerManager(context, store, scope, dns::open)

    @Provides @Singleton
    fun offlineArticles(@ApplicationContext context: Context, articles: ArticleRepository, dns: EncryptedDns) =
        OfflineArticles(context, articles, dns::open)

    @Provides @Singleton
    fun media(@ApplicationContext context: Context) = MediaCenter(context)
}
