package io.music_assistant.client.ui.compose.roomcorrection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.server.GrantedScopes
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import io.music_assistant.client.data.model.server.supportsRoomCorrection
import io.music_assistant.client.data.roomcorrection.CommandError
import io.music_assistant.client.data.roomcorrection.RoomCorrectionLink
import io.music_assistant.client.data.roomcorrection.RoomCorrectionPlayer
import io.music_assistant.client.data.roomcorrection.commandError
import io.music_assistant.client.data.roomcorrection.measuring
import io.music_assistant.client.utils.HasConnectionData
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.connectionInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Finds what a room correction [link] opens, and why it cannot, before the user confirms it. */
internal class RoomCorrectionLinkViewModel(
    private val link: RoomCorrectionLink,
    private val apiClient: ServiceClient,
    private val players: StateFlow<List<RoomCorrectionPlayer>?>,
) : ViewModel() {
    /** [slow] tells that loading takes longer than usual. [server] and [address] name the server the link opens on. */
    data class State(
        val slow: Boolean = false,
        val error: CommandError? = null,
        val target: Target? = null,
        val server: String? = null,
        val address: String? = null,
    )

    /** Where the link leads. */
    data class Target(
        val playerId: String,
        val playerName: String,
        /** What the page opens on once the user confirms. Without it the page opens at once and starts nothing. */
        val opening: RoomCorrectionLink? = null,
        /** Another microphone records the measurement now. */
        val takingOver: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val slow = launch {
                delay(SLOW_MS)
                _state.update { it.copy(slow = true) }
            }
            load()
            slow.cancel()
        }
    }

    private suspend fun load() {
        apiClient.isReadyForCommands.first { it }
        val connection = apiClient.sessionState.value
        _state.update {
            it.copy(
                server = (connection as? HasConnectionData)?.serverInfo?.name?.takeIf(String::isNotBlank),
                address = (connection as? SessionState.Connected)?.connectionInfo?.host,
            )
        }
        val refusal = refusal(connection)
        val target = if (refusal == null) {
            when (link) {
                is RoomCorrectionLink.Player -> player(link)
                is RoomCorrectionLink.Session -> session(link)
            }
        } else {
            null
        }
        _state.update { it.copy(target = target, error = refusal ?: it.error, slow = false) }
    }

    private suspend fun refusal(connection: SessionState): CommandError? {
        val schemaVersion = (connection as? HasConnectionData)?.serverInfo?.schemaVersion
        if (!supportsRoomCorrection(schemaVersion)) return CommandError(CommandError.UNSUPPORTED)
        if (connection.remote == true) return CommandError(REMOTE_ERROR)
        val answer = apiClient.sendRequest(Request(APICommands.AUTH_SCOPES, showsOwnError = true)).getOrNull()
        commandError(answer)?.let { return it }
        val scopes = GrantedScopes.of(
            roleScopes = answer?.resultAs<Map<String, List<String>>>().orEmpty(),
            role = (connection as? HasConnectionData)?.user?.role,
        )
        return CommandError(NO_PERMISSION_ERROR).takeUnless { scopes.canConfigurePlayers }
    }

    private suspend fun player(link: RoomCorrectionLink.Player): Target? {
        val player = listedPlayer(link.playerId)
        val error = when {
            player == null -> PLAYER_NOT_LISTED_ERROR
            player.isGroup -> GROUP_ERROR
            else -> return Target(link.playerId, player.name, opening = link)
        }
        _state.update { it.copy(error = CommandError(error)) }
        return null
    }

    private suspend fun session(link: RoomCorrectionLink.Session): Target? {
        val answer = apiClient.sendRequest(Request.RoomCorrection.get(link.sessionId)).getOrNull()
        val error = commandError(answer)
        val session = answer?.takeIf { error == null }?.resultAs<RoomCorrectionSession>()
        if (session == null) {
            _state.update { it.copy(error = error ?: CommandError("")) }
            return null
        }
        val name = listedPlayer(session.playerId)?.name ?: run {
            _state.update { it.copy(error = CommandError(PLAYER_NOT_LISTED_ERROR)) }
            return null
        }
        // A result, or a measurement past its spots, needs no microphone and opens with the player's page.
        val records = session.measuring && session.state != RoomCorrectionState.COMPUTING
        return Target(
            session.playerId,
            name,
            opening = link.takeIf { records },
            takingOver = records && session.capture?.connected == true,
        )
    }

    private suspend fun listedPlayer(playerId: String): RoomCorrectionPlayer? {
        players.filterNotNull().first()
        // A reconnect shows the list from before first, so a player added or shown since only comes with the next one.
        return withTimeoutOrNull(PLAYER_WAIT_MS) {
            players.mapNotNull { listed -> listed?.firstOrNull { it.id == playerId } }.first()
        }
    }

    companion object {
        const val REMOTE_ERROR = "link_remote"
        const val NO_PERMISSION_ERROR = "link_no_permission"

        /** The player list leaves out a player hidden in the user interface, and one on another server. */
        const val PLAYER_NOT_LISTED_ERROR = "link_player_not_listed"
        const val GROUP_ERROR = "link_group"
        private const val SLOW_MS = 5_000L
        private const val PLAYER_WAIT_MS = 3_000L
    }
}
