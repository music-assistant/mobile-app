package io.music_assistant.client.data.play

import co.touchlab.kermit.Logger
import io.music_assistant.client.api.DeepLinkBus
import io.music_assistant.client.api.DeepLinkDestination
import io.music_assistant.client.data.model.client.Player
import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.ui.compose.common.DataState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

// Deep-link player lookup, as the web frontend does it: selectable players only, case-insensitive.
// An id match wins over a name match because names are not unique.
internal fun List<Player>.findByIdOrName(query: String): Player? =
    filter { it.isSelectable }.let { candidates ->
        candidates.find { it.id.equals(query, ignoreCase = true) }
            ?: candidates.find { it.name.equals(query, ignoreCase = true) }
    }

// Deep-link target (play and players links): null = the selected player, `local` = this device's built-in player.
internal fun List<PlayerData>.findPlayTarget(query: String?, selectedId: String?): PlayerData? = when {
    query == null -> selectedId?.let { id -> find { it.playerId == id } }
    query.equals(DeepLinkBus.LOCAL_PLAYER, ignoreCase = true) -> find { it.isLocal }
    else -> map { it.player }.findByIdOrName(query)?.let { match -> find { it.playerId == match.id } }
}

/**
 * How a link names this player, the reverse of [findPlayTarget]: the built-in one as `local`,
 * because its id differs per install.
 */
val PlayerData.linkId: String get() = if (isLocal) DeepLinkBus.LOCAL_PLAYER else playerId

/**
 * Runs a play link ([DeepLinkDestination.Play]) on the player that it names. The in-app deep link
 * and the iOS App Intents both use it, so they find the player and play in the same way.
 */
class PlayLinkRunner(
    private val players: Flow<DataState<List<PlayerData>>>,
    private val selectedPlayerId: Flow<String?>,
    private val selectPlayer: (Player) -> Unit,
    private val play: (PlayRequest) -> Unit,
) {
    /**
     * The player that [query] names ([findPlayTarget]). Waits up to [timeout] for the player list,
     * because a cold launch has none yet. Null when no player matches in that time.
     */
    suspend fun awaitTarget(query: String?, timeout: Duration = PLAYER_TIMEOUT): PlayerData? =
        withTimeoutOrNull(timeout) {
            combine(players, selectedPlayerId) { state, selectedId ->
                state.dataOrNull?.findPlayTarget(query, selectedId)
            }.mapNotNull { it }.first()
        }

    /**
     * Selects the player of [link] and plays its uri there through [PlayDispatcher].
     * Returns that player, or null when no player matched: then nothing plays.
     */
    suspend fun play(link: DeepLinkDestination.Play): PlayerData? {
        val target = awaitTarget(link.playerIdOrName) ?: run {
            log.w { "Play link: no player for $link" }
            return null
        }
        selectPlayer(target.player)
        log.i { "Play link: uri=${link.uri} option=${link.option} queue=${target.queueOrPlayerId}" }
        play(PlayRequest(queueOrPlayerId = target.queueOrPlayerId, media = listOf(link.uri), option = link.option))
        return target
    }

    companion object {
        val PLAYER_TIMEOUT = 10.seconds
        private val log = Logger.withTag("Session.PlayDispatch")
    }
}
