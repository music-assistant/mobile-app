package io.music_assistant.client.data

import io.music_assistant.client.discovery.HomePresence
import io.music_assistant.client.utils.combineState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** What the player lists hold. */
enum class AwayPlayersMode {
    /** The user is at home, or the setting is off: the usual list. */
    INACTIVE,

    /** Away: the local player only. */
    LOCAL_ONLY,

    /** Away, and the user asked for every player. */
    SHOW_ALL,
}

/**
 * Joins the [presence] with the user's "Show all players". That choice is for one absence, so it
 * ends when the user comes home, and it is not stored.
 */
class AwayPlayers(private val presence: StateFlow<HomePresence>, scope: CoroutineScope) {
    private val showAll = MutableStateFlow(false)

    val mode: StateFlow<AwayPlayersMode> = presence.combineState(showAll) { presence, showAll ->
        when {
            presence != HomePresence.AWAY -> AwayPlayersMode.INACTIVE
            showAll -> AwayPlayersMode.SHOW_ALL
            else -> AwayPlayersMode.LOCAL_ONLY
        }
    }

    init {
        scope.launch { presence.collect { if (it != HomePresence.AWAY) showAll.value = false } }
    }

    fun setShowAll(show: Boolean) {
        showAll.value = show
    }
}
