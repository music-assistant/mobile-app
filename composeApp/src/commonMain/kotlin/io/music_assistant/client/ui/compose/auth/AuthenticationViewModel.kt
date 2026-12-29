package io.music_assistant.client.ui.compose.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import io.music_assistant.client.auth.AuthCoordinator
import io.music_assistant.client.auth.OAuthCallback
import io.music_assistant.client.auth.PASSWORD_PROVIDER
import io.music_assistant.client.data.model.server.AuthProvider
import io.music_assistant.client.utils.AuthProcessState
import io.music_assistant.client.utils.DataConnectionState
import io.music_assistant.client.utils.SessionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Whether the sign-in methods are shown without the password form, so the user can ask for it. */
internal fun List<AuthProvider>.hidesPasswordForm(): Boolean =
    isNotEmpty() && none { it.type == PASSWORD_PROVIDER.type }

/** Drives the authentication UI. */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthenticationViewModel(
    private val auth: AuthCoordinator,
    sessionStateFlow: StateFlow<SessionState>,
) : ViewModel() {
    val authState = auth.authState

    val username = MutableStateFlow("")
    val password = MutableStateFlow("")
    val token = MutableStateFlow("")

    // Capacity = 1 so the UI's Retry tap always lands even if the upstream
    // is mid-emission. We don't replay — late subscribers don't get stale retries.
    private val retryTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val passwordFormRequested = MutableStateFlow(false)

    val providers: StateFlow<List<AuthProvider>> = merge(
        sessionStateFlow.withConnectionCount().map(::autoSource).filterNotNull().distinctUntilChanged(),
        retryTrigger.mapNotNull { retrySource(sessionStateFlow.value) },
    )
        .flatMapLatest(::loadFlow)
        .combine(passwordFormRequested) { loaded, requested ->
            if (requested && loaded.hidesPasswordForm()) listOf(PASSWORD_PROVIDER) + loaded else loaded
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Forces a fresh providers load. Used by the Retry button after a failed initial fetch. */
    fun loadProviders() {
        retryTrigger.tryEmit(Unit)
    }

    /** Adds a hidden password form to [providers]. It stays there when the sign-in methods load again. */
    fun showPasswordForm() {
        passwordFormRequested.value = true
    }

    fun login(provider: AuthProvider) {
        viewModelScope.launch {
            when (provider.type) {
                "builtin" -> auth.loginWithCredentials(provider.id, username.value, password.value)
                else -> auth.getOAuthUrl(provider, OAuthCallback.RETURN_URL)
                    .onSuccess { url -> auth.startOAuthFlow(url) }
            }
        }
    }

    fun loginWithToken() {
        viewModelScope.launch { auth.loginWithToken(token.value) }
    }

    fun logout() {
        viewModelScope.launch { auth.logout() }
    }

    /**
     * Pairs each state with the number of connections so far, so a new connection to the
     * same address loads the providers again. The server closes the socket on
     * `auth/logout`, so a load that the logout started dies with the old socket.
     */
    private fun Flow<SessionState>.withConnectionCount(): Flow<Pair<Int, SessionState>> =
        runningFold(Pair<Int, SessionState?>(0, null)) { (count, previous), state ->
            val opened = state is SessionState.Connected && previous !is SessionState.Connected
            Pair(if (opened) count + 1 else count, state)
        }.mapNotNull { (count, state) -> state?.let { Pair(count, it) } }

    /**
     * Projection for the auto path. Returns null to mean "keep the previous
     * emission" — used for transitional states (Connecting/Reconnecting) and
     * for AwaitingAuth(Failed) where we want to preserve the displayed error
     * rather than blow the provider list away.
     */
    private fun autoSource(input: Pair<Int, SessionState>): ProvidersSource? {
        val (connection, state) = input
        return when (state) {
            is SessionState.Disconnected -> ProvidersSource.Empty
            is SessionState.Connected -> when (val dcs = state.dataConnectionState) {
                !is DataConnectionState.AwaitingAuth -> null
                else -> when {
                    dcs.authProcessState is AuthProcessState.Failed -> null
                    else -> ProvidersSource.FromApi(state.connectionKey(), connection)
                }
            }
            else -> null
        }
    }

    /**
     * Projection for the retry path. Retry is an explicit user signal that we
     * should try again even when the auto-path would have suppressed.
     */
    private fun retrySource(state: SessionState): ProvidersSource? = when (state) {
        is SessionState.Connected -> ProvidersSource.Retry
        else -> null
    }

    private fun SessionState.Connected.connectionKey(): String = when (this) {
        is SessionState.Connected.Direct ->
            "direct:${connectionInfo.host}:${connectionInfo.port}:${connectionInfo.isTls}"
        is SessionState.Connected.WebRTC -> "webrtc:${remoteId.rawId}"
    }

    private fun loadFlow(source: ProvidersSource) = when (source) {
        ProvidersSource.Empty -> flowOf(emptyList())
        is ProvidersSource.FromApi, ProvidersSource.Retry -> flow {
            auth.getProviders()
                .onSuccess { emit(it) }
                .onFailure { log.e(it) { "Failed to load providers" } }
        }
    }

    private sealed interface ProvidersSource {
        data object Empty : ProvidersSource
        data class FromApi(val connectionKey: String, val connection: Int) : ProvidersSource
        data object Retry : ProvidersSource
    }

    private companion object {
        private val log = Logger.withTag("AuthVM")
    }
}
