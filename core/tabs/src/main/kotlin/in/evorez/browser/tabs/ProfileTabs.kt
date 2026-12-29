package `in`.evorez.browser.tabs

/**
 * Pure tab-list transforms for browsing profiles, extracted from the ViewModel so the
 * rules (which tab becomes selected, what a deletion drops) are testable without a browser.
 */
object ProfileTabs {

    /** Switches the visible profile: selects its most recent normal tab, leaves private mode. */
    fun switchTo(state: TabsState, profileId: String): TabsState {
        val last = state.tabs.lastOrNull { tab -> !tab.isPrivate && tab.profileId == profileId }
        return state.copy(activeProfileId = profileId, privateMode = false, selectedNormalId = last?.id)
    }

    /**
     * Drops a deleted profile's tabs. Private tabs survive even if they carry the id
     * (private tabs ignore profiles); closed-tab history never survives with its profile.
     */
    fun removed(state: TabsState, profileId: String): TabsState = state.copy(
        tabs = state.tabs.filterNot { it.profileId == profileId && !it.isPrivate },
        recentlyClosed = state.recentlyClosed.filterNot { it.tab.profileId == profileId },
        undoStack = state.undoStack.filterNot { it.tab.profileId == profileId },
        // Closed-group definitions belong to the profile of their (now gone) tabs.
        closedGroups = state.closedGroups.filterNot { closed ->
            state.tabs.any { it.profileId == profileId && !it.isPrivate && it.groupId == closed.id }
        },
    )
}
