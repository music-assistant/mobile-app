package io.music_assistant.client.connection

import co.touchlab.kermit.Logger
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.auth.AuthenticationManager
import io.music_assistant.client.settings.ConnectionHistoryEntry
import io.music_assistant.client.settings.ConnectionType
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.utils.AuthProcessState
import io.music_assistant.client.utils.DataConnectionState
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.currentTimeMillis
import io.music_assistant.client.webrtc.model.RemoteId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private val log = Logger.withTag("Session.Switcher")

/**
 * Connects to a known server and signs in as one of its users, from any session state.
 *
 * The switch ends the current session first, because the session machine ignores a connect
 * while it is connected. It fills the connection settings with the route, so the Connect
 * screen shows the right address with an error. Then it connects, and the saved sign-in of
 * the most recent user runs as on every connection. [switching] is true until the session
 * is signed in, shows the login form, or fails, and the app shows a progress dialog for that
 * time. The switch runs in an app scope, so a screen that closes does not end it. On the
 * Connect screen, the switch is the same as a tap on Connect with the fields of the route.
 */
class ServerSwitcher(
    private val client: ServiceClient,
    private val settings: SettingsRepository,
    private val auth: AuthenticationManager,
    private val scope: CoroutineScope,
) {
    private val _switching = MutableStateFlow<String?>(null)

    /** The name of the server that a switch connects to, or null while no switch runs. */
    val switching: StateFlow<String?> = _switching.asStateFlow()

    private var job: Job? = null

    /**
     * Connects over [route] and signs in as [userId], or as the most recent user of the server.
     * A user without a token gets the login form: the saved sign-in of another user of the
     * server must not run in their place.
     */
    fun switchTo(route: ConnectionHistoryEntry, userId: String?) = launchSwitch(route) { serverId ->
        val autoLogin = userId == null || settings.getToken(serverId, userId) != null
        userId?.let { settings.touchUser(serverId, it, currentTimeMillis()) }
        if (autoLogin) auth.allowAutoLogin() else auth.blockAutoLogin()
        autoLogin
    }

    /**
     * Connects over another [route] of the server of a session that nobody is signed in to. The
     * logout block stays as it is, so a user that logged out gets the login form again.
     */
    fun switchRoute(route: ConnectionHistoryEntry) = launchSwitch(route) { !settings.autoLoginBlocked }

    /** [signIn] prepares the sign-in for the server id of [route], and is true if it runs on its own. */
    private fun launchSwitch(route: ConnectionHistoryEntry, signIn: (serverId: String) -> Boolean) {
        val serverId = route.serverId ?: return
        job?.cancel()
        job = scope.launch {
            _switching.value = route.serverName ?: route.displayAddress
            try {
                val autoLogin = signIn(serverId)
                if (client.sessionState.value !is SessionState.Disconnected) {
                    client.disconnectByUser()
                    client.sessionState.first { it is SessionState.Disconnected }
                }
                log.i { "Switching to ${route.displayAddress}" }
                connect(route)
                withTimeoutOrNull(SWITCH_TIMEOUT_MS) { client.sessionState.first { it.isSettled(autoLogin) } }
            } finally {
                _switching.value = null
            }
        }
    }

    /** Ends the switch and the connection it started. */
    fun cancel() {
        job?.cancel()
        client.disconnectByUser()
    }

    private fun connect(route: ConnectionHistoryEntry) {
        when (route.type) {
            ConnectionType.DIRECT -> route.connectionInfo?.let { info ->
                settings.updateConnectionInfo(info)
                settings.setPreferredConnectionMethod("direct")
                client.connect(info)
            } ?: client.noServer()

            ConnectionType.WEBRTC -> route.remoteId?.let { RemoteId.parse(it) }?.let { remoteId ->
                settings.setWebrtcRemoteId(remoteId.rawId)
                settings.setPreferredConnectionMethod("webrtc")
                client.connectWebRTC(remoteId)
            } ?: client.noServer()
        }
    }

    /**
     * The switch is over: the session is signed in, the login form shows, or the connection
     * failed. With [autoLogin], a session that waits for its first sign-in is not over yet.
     */
    private fun SessionState.isSettled(autoLogin: Boolean): Boolean = when (this) {
        is SessionState.Disconnected -> true
        is SessionState.Connected -> when (val data = dataConnectionState) {
            is DataConnectionState.Authenticated -> true
            DataConnectionState.AwaitingServerInfo -> false
            is DataConnectionState.AwaitingAuth -> when (data.authProcessState) {
                AuthProcessState.InProgress -> false
                AuthProcessState.NotStarted -> !autoLogin || settings.savedLogin(data.serverInfo.serverId) == null
                is AuthProcessState.Failed, AuthProcessState.LoggedOut -> true
            }
        }

        SessionState.Connecting, is SessionState.Reconnecting -> false
    }

    private companion object {
        /** Long enough for a connect and its auth round-trip; the dialog can always be cancelled. */
        const val SWITCH_TIMEOUT_MS = 30_000L
    }
}
