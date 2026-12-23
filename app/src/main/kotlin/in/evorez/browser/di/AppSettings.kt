package `in`.evorez.browser.di

import `in`.evorez.browser.data.SettingsStore
import `in`.evorez.browser.model.BrowserSettings
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The current settings, readable without suspending from any thread. */
@Singleton
class AppSettings @Inject constructor(
    private val store: SettingsStore,
    @ApplicationScope private val scope: CoroutineScope,
) {
    /** Null until the stored settings have been read. */
    val orNull: StateFlow<BrowserSettings?> = store.settings.stateIn(scope, SharingStarted.Eagerly, null)

    val value: BrowserSettings get() = orNull.value ?: BrowserSettings()

    fun update(transform: (BrowserSettings) -> BrowserSettings) {
        scope.launch { store.update(transform) }
    }
}
