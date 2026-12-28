package `in`.evorez.browser.di

import `in`.evorez.browser.data.SettingsStore
import `in`.evorez.browser.model.BrowserSettings
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The current settings, readable without suspending from any thread. */
@Singleton
class AppSettings @Inject constructor(
    private val store: SettingsStore,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val mutableOrNull = MutableStateFlow<BrowserSettings?>(null)

    /** Null until the stored settings have been read. */
    val orNull: StateFlow<BrowserSettings?> = mutableOrNull

    val value: BrowserSettings get() = mutableOrNull.value ?: BrowserSettings()

    init {
        scope.launch {
            store.settings.collect { mutableOrNull.value = it }
        }
    }

    fun update(transform: (BrowserSettings) -> BrowserSettings) {
        // Apply in memory first, synchronously: callers read value back
        // immediately (create a profile, then switch to it), and a DataStore
        // round-trip is far too slow to serialize that against. Persist after;
        // the stored flow re-emitting the same value is conflated away.
        mutableOrNull.value = transform(mutableOrNull.value ?: BrowserSettings())
        scope.launch { store.update(transform) }
    }
}
