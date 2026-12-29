package `in`.evorez.browser.tabs

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Persisted session format. Private tabs, groups and history never reach disk. */
object SessionCodec {
    private const val VERSION = 1

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    private data class Envelope(val version: Int, val state: TabsState)

    fun sanitize(state: TabsState): TabsState = state.copy(
        tabs = state.normalTabs,
        selectedPrivateId = null,
        privateMode = false,
        groups = state.groups.filterNot { it.isPrivate },
        recentlyClosed = state.recentlyClosed.filterNot { it.tab.isPrivate },
        undoStack = emptyList(),
        // Pairs with undoStack: a restored process has nothing to undo into.
        closedGroups = emptyList(),
        // Split view is a live arrangement only; a restored process starts single-pane.
        split = null,
    )

    fun encode(state: TabsState): String = json.encodeToString(Envelope.serializer(), Envelope(VERSION, sanitize(state)))

    /** Returns null for unreadable or unsupported data rather than throwing. */
    fun decode(text: String): TabsState? = runCatching {
        val envelope = json.decodeFromString(Envelope.serializer(), text)
        if (envelope.version > VERSION) return null
        val state = sanitize(envelope.state)
        val selected = state.selectedNormalId?.takeIf { id -> state.tabs.any { it.id == id } }
            ?: state.tabs.maxByOrNull { it.lastActiveAt }?.id
        state.copy(selectedNormalId = selected)
    }.getOrNull()
}
