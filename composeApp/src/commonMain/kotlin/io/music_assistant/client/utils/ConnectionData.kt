package io.music_assistant.client.utils

import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.data.model.server.User
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.serialization.Serializable

/**
 * Shared data carried by both Connected and Reconnecting states.
 * Single source of truth for server info, user, and auth state.
 */
data class ConnectionData(
    val serverInfo: ServerInfo? = null,
    val user: User? = null,
    val authProcessState: AuthProcessState = AuthProcessState.NotStarted,
    val wasAutoLogin: Boolean = false,
    val token: String? = null,
    /**
     * True when the transport reconnected and the underlying server-side session
     * does NOT survive that reconnect (e.g. WebRTC: every new peer connection is a
     * brand-new session on the server). The `user` field is intentionally preserved
     * so the UI keeps showing the user as logged in, but [dataConnectionState]
     * reports `AwaitingAuth` until a fresh `authorize` round-trip completes.
     * Cleared automatically by `KtorServiceClient.authorize` on success.
     */
    val needsServerReauth: Boolean = false,
) {
    val dataConnectionState: DataConnectionState
        get() = when {
            serverInfo == null -> DataConnectionState.AwaitingServerInfo
            user == null || needsServerReauth || token == null -> {
                DataConnectionState.AwaitingAuth(
                    authProcessState,
                    serverInfo,
                )
            }

            else -> DataConnectionState.Authenticated(serverInfo, token)
        }
}

/**
 * Apply a live server-info refresh (a `core_state_updated` push). The payload is the full
 * `server/hello` shape, so it replaces the cached [ServerInfo] wholesale.
 *
 * Returns `this` unchanged unless a server info is already cached *for the same server*:
 *
 *  - it must never satisfy [DataConnectionState.AwaitingServerInfo] — WebRTC clears
 *    `serverInfo` on reconnect on purpose, to hold `authorize` until the fresh `server/hello`
 *    lands (see `KtorServiceClient.observeTransport`),
 *  - a payload for another server is not ours to trust.
 *
 * Auth fields are carried through by [copy], so no refresh can disturb the session.
 */
fun ConnectionData.withRefreshedServerInfo(incoming: ServerInfo): ConnectionData =
    takeIf { it.serverInfo?.serverId == incoming.serverId }
        ?.copy(serverInfo = incoming)
        ?: this

/**
 * Interface for SessionState variants that carry connection data.
 * Implemented by Connected and Reconnecting.
 */
sealed interface HasConnectionData {
    val connectionData: ConnectionData
    val serverInfo: ServerInfo?
        get() = dataConnectionState.let {
            when (it) {
                is DataConnectionState.Authenticated -> it.serverInfo
                is DataConnectionState.AwaitingAuth -> it.serverInfo
                DataConnectionState.AwaitingServerInfo -> null
            }
        }

    val user: User? get() = connectionData.user
    val authProcessState: AuthProcessState get() = connectionData.authProcessState
    val wasAutoLogin: Boolean get() = connectionData.wasAutoLogin
    val dataConnectionState: DataConnectionState get() = connectionData.dataConnectionState
}

/**
 * The proven auth token of the current session, or null when the session is not authenticated.
 *
 * Read this instead of `SettingsRepository.getTokenForServer`: the settings copy is written by a
 * separate `sessionState` collector on another dispatcher, so a reader that reacts to the same
 * emission can observe it empty.
 */
fun SessionState.authenticatedToken(): String? =
    ((this as? SessionState.Connected)?.dataConnectionState as? DataConnectionState.Authenticated)
        ?.token

/**
 * The server and the user that the data of a session belongs to. Two sessions with the same
 * origin are a re-connection, so the cached data of one is valid for the other. A different
 * origin is a switch of the server or of the user, and the cache of the old session must go.
 */
@Serializable
data class SessionOrigin(val serverId: String, val userId: String)

/** The origin of a signed-in session, or null while the session has no server or no user. */
fun SessionState.origin(): SessionOrigin? = (this as? HasConnectionData)?.let { state ->
    val serverId = state.serverInfo?.serverId ?: return null
    val userId = state.user?.userId ?: return null
    SessionOrigin(serverId, userId)
}

/**
 * Emits the origin of each signed-in session that differs from the last one: a switch of the
 * server or of the user. The caches of the old session are invalid then. A disconnection emits
 * nothing, so a cache survives a re-connection.
 */
fun Flow<SessionState>.originChanges(): Flow<SessionOrigin> =
    mapNotNull { it.origin() }.distinctUntilChanged().drop(1)
