package io.music_assistant.client.auth

import co.touchlab.kermit.Logger
import io.music_assistant.client.api.ConnectionLostException
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.server.AuthProvider
import io.music_assistant.client.data.model.server.LoginResponse
import io.music_assistant.client.data.model.server.OauthUrl
import io.music_assistant.client.data.model.server.SignInOptions
import io.music_assistant.client.data.model.server.User
import io.music_assistant.client.data.model.server.supportsAppSignIn
import io.music_assistant.client.data.model.server.supportsDirectAppSignIn
import io.music_assistant.client.data.model.server.supportsRemotePasskeySignIn
import io.music_assistant.client.data.model.server.supportsSignInPolicy
import io.music_assistant.client.settings.ConnectionHistoryEntry
import io.music_assistant.client.settings.KnownUser
import io.music_assistant.client.settings.PendingSignIn
import io.music_assistant.client.settings.SavedLogin
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.ui.utils.DisplayString
import io.music_assistant.client.ui.utils.toDisplayString
import io.music_assistant.client.utils.AuthProcessState
import io.music_assistant.client.utils.DataConnectionState
import io.music_assistant.client.utils.SavedToken
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.currentTimeMillis
import io.music_assistant.client.utils.mainDispatcher
import io.music_assistant.client.utils.resultAs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.auth_error_other_server
import musicassistantclient.composeapp.generated.resources.auth_error_sign_in_expired
import musicassistantclient.composeapp.generated.resources.auth_error_sign_in_failed

sealed class AuthState {
    data object Idle : AuthState()
    data object Loading : AuthState()
    data class ProvidersLoaded(val providers: List<AuthProvider>) : AuthState()
    data class Authenticated(val user: User) : AuthState()
    data class Error(val message: DisplayString) : AuthState() {
        constructor(message: String) : this(message.toDisplayString())
    }
}

/** The username and password form, as `auth/providers` lists it. */
internal val PASSWORD_PROVIDER = AuthProvider(id = "builtin", type = "builtin", requiresRedirect = false)

/** The id of the passkey method, as `auth/signin_methods` lists it. */
private const val PASSKEY_PROVIDER_ID = "passkey"

/** The page of the hosted web app that asks for the passkey, up to the values in the fragment. */
private const val PASSKEY_PAGE_PREFIX = "https://app.music-assistant.io/auth/passkey/#"

private val log = Logger.withTag("Session.AuthMgr")

class AuthenticationManager(
    private val serviceClient: ServiceClient,
    private val settings: SettingsRepository,
) : AuthCoordinator {
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)

    private val _authState = MutableStateFlow<AuthState>(AuthState.Idle)
    override val authState: StateFlow<AuthState> = _authState.asStateFlow()

    // OAuthHandler will be set by platform (e.g., MainActivity on Android)
    var oauthHandler: OAuthHandler? = null

    // True while an OAuth browser is open and we're awaiting its deep-link callback.
    private var awaitingOAuthCallback = false

    /**
     * Grant from an OAuth deep link, held until an auth attempt consumes it.
     *
     * The deep link foregrounds the app, and foregrounding tears the transport down for
     * a reconnect. Sending the grant straight away would write it into a socket that is
     * already dying, so the server never sees it and the user gets a connectivity error
     * on a login that actually succeeded. Instead we buffer the grant and let the
     * `AwaitingAuth(NotStarted)` branch below spend it once the transport settles — the
     * same state-driven path the saved-token auto-login already uses. The grant survives
     * an aborted attempt, so a reconnect mid-round-trip retries instead of dead-ending.
     */
    private var pendingOAuthGrant: OAuthGrant? = null

    /**
     * True once [pendingOAuthGrant] went into an attempt. A grant that arrives while another
     * attempt runs is not spent yet when that attempt ends, so the end spends it.
     */
    private var oauthGrantAttempted = false

    /** Guards against the two entry points spending [pendingOAuthGrant] twice. */
    private var spendingOAuthGrant = false

    /** Fails the flow if [pendingOAuthGrant] is never spent. */
    private var pendingOAuthWatchdog: Job? = null

    /**
     * Why the last browser sign-in was refused, until the user signs in or leaves the server. A
     * return to the app reconnects and loads the providers again, and that must not hide it.
     */
    private var signInRefusal: AuthState.Error? = null

    /**
     * Snapshot at construction: will the cold-launch auto-connect produce a silent auto-login?
     * True iff the most-recent saved server has a saved token and no logout blocks it.
     */
    val willAutoLoginOnLaunch: Boolean =
        !settings.autoLoginBlocked &&
            settings.connectionHistory.value.firstOrNull()
                ?.serverId?.let { settings.savedLogin(it) } != null

    /**
     * The saved sign-in of the automatic attempt in flight. A refusal clears this token only: a
     * wrong password typed for another user must not cost this one its token. Every settled
     * failure ends the attempt, and a sign-in that the user starts ends it too. The retry of an
     * attempt that got no reply goes through `NotStarted` again, which names the attempt again.
     */
    private var attemptedLogin: SavedLogin? = null

    init {
        // Monitor session state to update auth UI state
        scope.launch {
            serviceClient.sessionState.collect { state ->
                if (state is SessionState.Disconnected.ByUser) signInRefusal = null
                if (state is SessionState.Connected) {
                    when (val dataConnectionState = state.dataConnectionState) {
                        is DataConnectionState.AwaitingAuth -> {
                            when (val authProcessState = dataConnectionState.authProcessState) {
                                AuthProcessState.NotStarted -> {
                                    // A pending OAuth grant outranks the saved token: the user
                                    // just completed an interactive login. The grant is checked
                                    // against the server of its sign-in when it is spent.
                                    val pending = pendingOAuthGrant
                                    if (pending != null) {
                                        log.i { "AwaitingAuth(NotStarted) — spending pending OAuth grant" }
                                        spendOAuthGrant(pending)
                                    } else if (settings.autoLoginBlocked) {
                                        log.i { "AwaitingAuth(NotStarted) — skipping auto-login (logged out)" }
                                    } else {
                                        // Keyed by server id, so a different server at the
                                        // same address simply has no token here: the login
                                        // fields unblock instead of the flow dying.
                                        val serverId = dataConnectionState.serverInfo.serverId
                                        settings.savedLogin(serverId)?.let { login ->
                                            log.i { "AwaitingAuth(NotStarted) — auto-login with saved token" }
                                            attemptedLogin = login
                                            authorizeWithSavedToken(login.token)
                                        } ?: log.i { "AwaitingAuth(NotStarted) — no saved token for server" }
                                    }
                                }

                                AuthProcessState.InProgress -> {
                                    log.i { "AwaitingAuth(InProgress)" }
                                    _authState.value = AuthState.Loading
                                }

                                is AuthProcessState.Failed -> {
                                    when (authProcessState.savedToken) {
                                        SavedToken.CLEAR -> {
                                            attemptedLogin?.let { login ->
                                                clearSavedLogin(dataConnectionState.serverInfo.serverId, login)
                                                log.i { "Cleared the refused token of the saved sign-in" }
                                            }
                                        }

                                        SavedToken.KEEP_AND_RETRY ->
                                            log.i { "Kept token for server: the auth got no reply" }
                                    }
                                    attemptedLogin = null

                                    log.i {
                                        "AwaitingAuth(Failed): " +
                                            authProcessState.reason
                                    }
                                    unspentOAuthGrant()?.let {
                                        log.i { "Spending the OAuth grant that arrived during the failed attempt" }
                                        spendOAuthGrant(it)
                                    } ?: run {
                                        clearPendingOAuthGrant()
                                        _authState.value =
                                            AuthState.Error(authProcessState.reason)
                                    }
                                }

                                AuthProcessState.LoggedOut -> {
                                    // The token stays: the user is a known user of the server now.
                                    clearPendingOAuthGrant()
                                    log.i { "AwaitingAuth(LoggedOut)" }
                                    _authState.value = AuthState.Idle
                                }
                            }
                        }

                        is DataConnectionState.Authenticated -> {
                            unspentOAuthGrant()?.let {
                                // The user signed in again while the saved token was in flight.
                                log.i { "Spending the OAuth grant that arrived during the auto-login" }
                                spendOAuthGrant(it)
                                return@collect
                            }
                            state.user?.let { user ->
                                clearPendingOAuthGrant()
                                settings.pendingSignIn = null
                                // Only a completed sign-in lifts the logout block. After a refused
                                // one, the next connection must not sign the logged-out user in.
                                settings.autoLoginBlocked = false
                                signInRefusal = null
                                attemptedLogin = null
                                log.i { "Authenticated" }
                                _authState.value = AuthState.Authenticated(user)

                                // The one point where the connection is proven to work and
                                // the server has named itself, so the only place to save it.
                                val serverInfo = dataConnectionState.serverInfo
                                val now = currentTimeMillis()
                                saveLogin(serverInfo.serverId, user, dataConnectionState.token, now)
                                settings.addOrUpdateHistoryEntry(
                                    ConnectionHistoryEntry.from(state, serverInfo, now),
                                )
                            }
                        }

                        DataConnectionState.AwaitingServerInfo -> {
                            // Logged so a stuck reconnect (no `server/hello`) is observable.
                            log.i { "AwaitingServerInfo" }
                        }
                    }
                }
            }
        }

        // Recover from an abandoned OAuth flow: if the user backs out of the
        // external browser, no callback arrives and authState is stuck on
        // Loading. Only for handlers that cannot report the cancellation
        // themselves — an in-app session does, and it never backgrounds the app,
        // so for it this heuristic could only ever fire spuriously.
        scope.launch {
            serviceClient.foregroundEvents.collect {
                if (oauthHandler?.reportsCancellation == true) return@collect
                if (awaitingOAuthCallback) log.i { "OAuth flow abandoned (foregrounded without callback)" }
                cancelOAuthFlow(reason = null)
            }
        }
    }

    override suspend fun getProviders(): Result<List<AuthProvider>> {
        return try {
            _authState.value = signInRefusal ?: AuthState.Loading
            val session = serviceClient.sessionState.value as? SessionState.Connected
            val hasPolicy = supportsSignInPolicy(session?.serverInfo?.schemaVersion)
            val response = serviceClient.sendRequest(
                if (hasPolicy) Request.Auth.signInMethods() else Request.Auth.providers(),
            )

            response.exceptionOrNull()?.let { cause ->
                // The transport dropped the request, so a reconnect follows and the
                // viewmodel loads the providers again on the new socket. An error here
                // would sit on the login screen until that load.
                if (cause is ConnectionLostException) return Result.failure(cause)
                val error = "Failed to fetch auth providers"
                _authState.value = AuthState.Error(error)
                return Result.failure(Exception(error))
            }

            val loaded = if (hasPolicy) {
                response.resultAs<SignInOptions>()?.let(::providersToShow)
            } else {
                response.resultAs<List<AuthProvider>>()?.filter(::canSignIn)
            }
            loaded?.let { providers ->
                _authState.value = signInRefusal ?: AuthState.ProvidersLoaded(providers)
                Result.success(providers)
            } ?: run {
                val error = "Failed to parse providers"
                _authState.value = AuthState.Error(error)
                Result.failure(Exception(error))
            }
        } catch (e: CancellationException) {
            // Coroutine cancellation (e.g. AuthenticationViewModel's flatMapLatest
            // switching loads on a session-state change) must propagate, not be
            // swallowed by the broad catch below — otherwise it would spuriously
            // drive authState to Error on every disconnect/connection-type switch.
            throw e
        } catch (e: Exception) {
            val error = e.message ?: "Exception fetching providers"
            _authState.value = AuthState.Error(error)
            Result.failure(e)
        }
    }

    @Suppress("UnusedParameter") // providerId reserved — current server login API doesn't yet route per-provider
    override suspend fun loginWithCredentials(
        providerId: String,
        username: String,
        password: String,
    ): Result<Unit> = manualLogin { serviceClient.login(username, password) }

    /**
     * The server checks a long-lived token like a session token, so the same `auth`
     * command signs in. A pasted token often carries a line break, so it is trimmed.
     */
    override suspend fun loginWithToken(token: String): Result<Unit> =
        manualLogin { serviceClient.authorize(token.trim(), isAutoLogin = false) }

    /**
     * A sign-in that the user starts: it shows its failure. It runs in the manager scope, so a
     * login screen that closes does not drop a login that the server took.
     */
    private suspend fun manualLogin(send: suspend () -> Unit): Result<Unit> {
        return try {
            attemptedLogin = null
            signInRefusal = null
            _authState.value = AuthState.Loading
            scope.async { send() }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val error = e.message ?: "Login failed"
            _authState.value = AuthState.Error(error)
            Result.failure(e)
        }
    }

    /** A failure shows on the login screen, because the sign-in never reaches the browser. */
    override suspend fun getOAuthUrl(provider: AuthProvider, returnUrl: String): Result<String> {
        signInRefusal = null
        _authState.value = AuthState.Loading
        return requestOAuthUrl(provider, returnUrl).onFailure {
            log.w(it) { "OAuth URL not received" }
            _authState.value = AuthState.Error(
                (it as? SignInRefusedException)?.text
                    ?: Res.string.auth_error_sign_in_failed.toDisplayString(),
            )
        }
    }

    private suspend fun requestOAuthUrl(provider: AuthProvider, returnUrl: String): Result<String> {
        return try {
            val redirectTarget = appRedirectTarget(provider)
            val passkeyRemoteId = passkeyRemoteId(provider)
            val pkce = redirectTarget?.let { Pkce.create() }
            val serverId = connectedServerId()
            val startedAt = currentTimeMillis()
            val response = serviceClient.sendRequest(
                Request.Auth.authorizationUrl(provider.id, returnUrl, pkce?.challenge, redirectTarget),
            )

            if (response.isFailure) {
                return Result.failure(Exception("Failed to get OAuth URL"))
            }

            val oauthUrl = response.resultAs<OauthUrl>()
                ?: return Result.failure(Exception("Failed to parse OAuth URL"))
            val url = oauthUrl.url
                ?: return Result.failure(
                    signInErrorText(oauthUrl.translationKey, oauthUrl.error)
                        ?.let { SignInRefusedException(it) }
                        ?: Exception("No OAuth URL received"),
                )
            if (passkeyRemoteId != null && !url.startsWith(PASSKEY_PAGE_PREFIX)) {
                return Result.failure(Exception("Unexpected address of the passkey page"))
            }
            // Without a challenge, the callback has no `state`.
            val state = pkce?.let { oauthUrl.state }
            if (serverId == null || (pkce != null && state == null)) {
                return Result.failure(Exception("No sign-in state received"))
            }
            settings.pendingSignIn =
                PendingSignIn(serverId, provider.id, startedAt, state, pkce?.verifier, passkeyRemoteId)
            Result.success(url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * The `redirect_target` of a sign-in that the app completes with `auth/exchange`. Null when
     * the server's own callback page completes the sign-in and returns the access token. Over
     * Remote Access, the provider must be reachable from outside the home network, or it is a
     * passkey, which the hosted web app asks for.
     */
    private fun appRedirectTarget(provider: AuthProvider): String? =
        when (val session = serviceClient.sessionState.value) {
            is SessionState.Connected.WebRTC -> "app".takeIf {
                passkeyRemoteId(provider) != null ||
                    (provider.supportsRemoteApp && supportsAppSignIn(session.serverInfo?.schemaVersion))
            }

            is SessionState.Connected.Direct -> "server".takeIf {
                supportsDirectAppSignIn(session.serverInfo?.schemaVersion)
            }

            else -> null
        }

    /**
     * The Remote ID of this connection if [provider] is the passkey method and the server can
     * return a passkey sign-in to the app over Remote Access, otherwise null.
     */
    private fun passkeyRemoteId(provider: AuthProvider): String? =
        (serviceClient.sessionState.value as? SessionState.Connected.WebRTC)?.takeIf {
            provider.id == PASSKEY_PROVIDER_ID && supportsRemotePasskeySignIn(it.serverInfo?.schemaVersion)
        }?.remoteId?.rawId

    /**
     * Over Remote Access, a redirect provider works only when the browser can come back to the
     * app. Home Assistant can also come back to the server's External URL. Otherwise the server
     * sends the browser to its internal address. The web frontend hides the provider in the same
     * case.
     */
    private fun canSignIn(provider: AuthProvider): Boolean {
        val serverInfo = (serviceClient.sessionState.value as? SessionState.Connected.WebRTC)
            ?.serverInfo ?: return true
        return !provider.requiresRedirect ||
            appRedirectTarget(provider) != null ||
            (provider.type == "homeassistant" && !serverInfo.externalUrl.isNullOrBlank())
    }

    /** The methods that work on this connection, after the password form if the policy shows it. */
    private fun providersToShow(options: SignInOptions): List<AuthProvider> {
        val methods = options.methods
            // Over Remote Access, the server lists a passkey without the redirect that the app uses.
            .map { if (passkeyRemoteId(it) != null) it.copy(requiresRedirect = true) else it }
            .filter { it.available && canSignIn(it) }
        // Only a redirect method has a button. Without one, the form keeps the panel from being empty.
        val showsPasswordForm = options.passwordEnabled || methods.none { it.requiresRedirect }
        return if (showsPasswordForm) listOf(PASSWORD_PROVIDER) + methods else methods
    }

    override fun startOAuthFlow(oauthUrl: String): Result<Unit> {
        val handler = oauthHandler
        if (handler == null) {
            val error = "OAuth not supported on this platform"
            _authState.value = AuthState.Error(error)
            return Result.failure(Exception(error))
        }

        return try {
            _authState.value = AuthState.Loading
            // Set BEFORE the call, not after: a handler that fails synchronously
            // reports it through cancelOAuthFlow() from inside openOAuthUrl, and
            // setting the flag afterwards would resurrect a flow that already ended.
            awaitingOAuthCallback = true
            // The passkey page needs no cookies, and a private session has no consent alert on iOS.
            handler.openOAuthUrl(oauthUrl, sharesBrowserSession = !oauthUrl.startsWith(PASSKEY_PAGE_PREFIX))
            Result.success(Unit)
        } catch (e: Exception) {
            awaitingOAuthCallback = false
            val error = e.message ?: "OAuth flow failed"
            _authState.value = AuthState.Error(error)
            Result.failure(e)
        }
    }

    /**
     * End a pending OAuth flow that produced no token: the user dismissed the auth
     * session, or presenting it failed.
     *
     * Idempotent and a no-op when no flow is pending, so the handler may call it
     * without tracking whether anything else already settled the flow. [reason] is
     * shown to the user; a plain dismissal passes null and drops back to [AuthState.Idle]
     * silently.
     */
    fun cancelOAuthFlow(reason: String?) = endOAuthFlow(reason?.toDisplayString())

    private fun endOAuthFlow(reason: DisplayString?) {
        if (!awaitingOAuthCallback || _authState.value !is AuthState.Loading) return
        log.i { "OAuth flow cancelled${reason?.let { ": $it" } ?: ""}" }
        reason?.let { refuseSignIn(it) } ?: run {
            awaitingOAuthCallback = false
            _authState.value = AuthState.Idle
        }
    }

    private fun refuseSignIn(reason: DisplayString) {
        awaitingOAuthCallback = false
        AuthState.Error(reason).let {
            signInRefusal = it
            _authState.value = it
        }
    }

    /**
     * Route an incoming URL that may be an OAuth callback. The single entry point for
     * all three delivery paths: the iOS in-app auth session, the iOS deep-link handler
     * and Android's launch intent.
     *
     * @return true when the URL was an OAuth callback and has been dealt with, so a
     *   deep-link dispatcher knows not to forward it anywhere else.
     */
    fun handleOAuthCallbackUrl(urlString: String): Boolean =
        when (val result = OAuthCallback.parse(urlString)) {
            is OAuthCallbackResult.Token -> {
                handleAccessToken(result.token)
                true
            }

            is OAuthCallbackResult.AuthorizationCode -> {
                handleAuthorizationCode(result)
                true
            }

            is OAuthCallbackResult.Failed -> {
                handleRefusedSignIn(result)
                true
            }

            OAuthCallbackResult.NotOAuth -> false
        }

    /** A token completes only a sign-in that this app started. Any other token is ignored. */
    private fun handleAccessToken(token: String) {
        val signIn = takePendingSignIn(state = null) ?: run {
            log.w { "OAuth: access token ignored, no sign-in waits for it" }
            return
        }
        acceptOAuthGrant(OAuthGrant.Token(token, signIn))
    }

    /**
     * Only the app that started a sign-in can complete it, because only it holds the PKCE
     * verifier. A code for another sign-in can only fail.
     */
    private fun handleAuthorizationCode(callback: OAuthCallbackResult.AuthorizationCode) {
        val signIn = takePendingSignIn(callback.state)
        if (signIn?.codeVerifier == null) {
            log.w { "OAuth: authorization code for an unknown sign-in" }
            endOAuthFlow(Res.string.auth_error_sign_in_expired.toDisplayString())
            return
        }
        acceptOAuthGrant(
            OAuthGrant.Code(callback.code, callback.state, signIn.codeVerifier, callback.remoteId, signIn),
        )
    }

    /** The reason shows after a restart too, but only for a sign-in that this app started. */
    private fun handleRefusedSignIn(refusal: OAuthCallbackResult.Failed) {
        val reason = refusedSignInText(refusal)
        takePendingSignIn(refusal.state)?.let { refuseSignIn(reason) } ?: endOAuthFlow(reason)
    }

    /** A sign-in returns once, so the pending sign-in of [state] is gone after this call. */
    private fun takePendingSignIn(state: String?): PendingSignIn? =
        settings.pendingSignIn?.takeIf { it.state == state }?.also { settings.pendingSignIn = null }

    private fun acceptOAuthGrant(grant: OAuthGrant) {
        log.d { "OAuth callback received" }
        if (grant.signIn.isExpired(currentTimeMillis())) {
            log.w { "OAuth: callback for an expired sign-in" }
            refuseSignIn(Res.string.auth_error_sign_in_expired.toDisplayString())
            return
        }
        // Clear synchronously (before the launch) so the foreground collector,
        // which fires after this on the success path, sees no pending flow.
        awaitingOAuthCallback = false
        signInRefusal = null
        pendingOAuthGrant = grant
        oauthGrantAttempted = false
        _authState.value = AuthState.Loading

        pendingOAuthWatchdog?.cancel()
        pendingOAuthWatchdog = scope.launch {
            delay(OAUTH_TOKEN_WAIT_MS)
            if (pendingOAuthGrant == null) return@launch
            pendingOAuthGrant = null
            log.e { "OAuth: grant unspent after ${OAUTH_TOKEN_WAIT_MS}ms — cannot authorize" }
            _authState.value = AuthState.Error("Connection timeout. Please try again.")
        }

        // The session may already sit in a state that can spend the grant — including
        // `Failed` from an earlier attempt, which never emits again on its own. The
        // collector saw that state before the grant existed and a StateFlow does not
        // repeat itself, so drive it here. `InProgress` is left alone: an attempt is
        // already in flight, and its outcome re-enters the collector.
        scope.launch {
            val awaitingAuth = (serviceClient.sessionState.value as? SessionState.Connected)
                ?.dataConnectionState as? DataConnectionState.AwaitingAuth
            if (awaitingAuth != null && awaitingAuth.authProcessState != AuthProcessState.InProgress) {
                spendOAuthGrant(grant)
            }
        }
    }

    /**
     * Spend a deep-link OAuth grant. A grant that was sent is NOT cleared here: an attempt
     * that the transport aborts mid-round-trip leaves the session state untouched, so the next
     * `AwaitingAuth(NotStarted)` must be able to retry with it. Only a settled outcome
     * (Authenticated, Failed, LoggedOut) or the watchdog clears it. The grant goes only to
     * the server that the sign-in was started on; on another server it is dropped.
     */
    private suspend fun spendOAuthGrant(grant: OAuthGrant) {
        if (spendingOAuthGrant) return
        spendingOAuthGrant = true
        oauthGrantAttempted = true
        attemptedLogin = null
        try {
            val serverId = connectedServerId() ?: return
            if (serverId != grant.signIn.serverId) {
                log.w { "OAuth: sign-in was started on another server" }
                clearPendingOAuthGrant()
                refuseSignIn(Res.string.auth_error_other_server.toDisplayString())
                return
            }
            val token = when (grant) {
                is OAuthGrant.Token -> grant.token
                is OAuthGrant.Code -> exchangeAuthorizationCode(grant) ?: return
            }
            serviceClient.authorize(token, isAutoLogin = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.e(e) { "Authorization failed" }
            clearPendingOAuthGrant()
            _authState.value = AuthState.Error(e.message ?: "Authorization failed")
        } finally {
            spendingOAuthGrant = false
        }
    }

    /**
     * Exchange [grant] for an access token, or return null when there is none to spend.
     *
     * The server accepts a code once, so the token replaces the grant: a retry after an
     * aborted `auth` spends the token and never repeats the exchange. A connection loss
     * keeps the grant, because the request may not have reached the server.
     */
    private suspend fun exchangeAuthorizationCode(grant: OAuthGrant.Code): String? {
        if (!isForThisRemoteId(grant)) {
            log.w { "OAuth: passkey sign-in is not for the Remote ID of this connection" }
            clearPendingOAuthGrant()
            refuseSignIn(Res.string.auth_error_sign_in_failed.toDisplayString())
            return null
        }
        val answer = serviceClient.sendRequest(
            Request.Auth.exchange(grant.state, grant.code, grant.codeVerifier, settings.deviceName.value),
        ).getOrElse {
            log.w(it) { "OAuth: code exchange not answered" }
            return null
        }
        // A logout or a newer sign-in replaced the grant while the exchange was in flight.
        if (pendingOAuthGrant != grant) return null
        val response = answer.resultAs<LoginResponse>()
        val token = response?.token?.takeIf { response.success && it.isNotBlank() } ?: run {
            log.w { "OAuth: code exchange with ${grant.signIn.providerId} refused: ${response?.error}" }
            clearPendingOAuthGrant()
            refuseSignIn(
                signInErrorText(response?.translationKey, response?.error)
                    ?: Res.string.auth_error_sign_in_failed.toDisplayString(),
            )
            return null
        }
        pendingOAuthGrant = OAuthGrant.Token(token, grant.signIn)
        return token
    }

    /**
     * A passkey sign-in over Remote Access is only for the server with the Remote ID that the
     * passkey signed. Other sign-ins have no such Remote ID and always pass.
     */
    private fun isForThisRemoteId(grant: OAuthGrant.Code): Boolean {
        val startedOn = grant.signIn.passkeyRemoteId ?: return true
        val connectedTo = (serviceClient.sessionState.value as? SessionState.Connected.WebRTC)?.remoteId?.rawId
        return grant.remoteId == startedOn && connectedTo == startedOn
    }

    private fun connectedServerId(): String? =
        (serviceClient.sessionState.value as? SessionState.Connected)?.serverInfo?.serverId

    private fun unspentOAuthGrant(): OAuthGrant? = pendingOAuthGrant?.takeUnless { oauthGrantAttempted }

    private fun clearPendingOAuthGrant() {
        pendingOAuthGrant = null
        pendingOAuthWatchdog?.cancel()
        pendingOAuthWatchdog = null
    }

    /**
     * Saves the token under the user, and retires the token that a version before user rows
     * kept for the whole server: the sign-in that just succeeded is the one it was for.
     */
    private fun saveLogin(serverId: String, user: User, token: String, now: Long) {
        KnownUser.from(user, now)?.let { known ->
            settings.setToken(serverId, known.userId, token)
            settings.rememberUser(serverId, known)
            settings.setTokenForServer(serverId, null)
        } ?: settings.setTokenForServer(serverId, token)
    }

    private fun clearSavedLogin(serverId: String, login: SavedLogin) =
        login.userId?.let { settings.setToken(serverId, it, null) }
            ?: settings.setTokenForServer(serverId, null)

    /** Lets the next `AwaitingAuth(NotStarted)` try the saved sign-in again, after a logout. */
    fun allowAutoLogin() {
        settings.autoLoginBlocked = false
    }

    /**
     * Keeps the next `AwaitingAuth(NotStarted)` on the login form, like a logout does. A completed
     * sign-in lifts the block. For a switch to a user without a token: the saved sign-in of another
     * user must not run in their place.
     */
    fun blockAutoLogin() {
        settings.autoLoginBlocked = true
    }

    private suspend fun authorizeWithSavedToken(token: String) {
        try {
            serviceClient.authorize(token, isAutoLogin = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Silent failure - user will see auth UI
        }
    }

    override suspend fun logout(): Result<Unit> {
        return try {
            // The block is stored, so it survives a restart: a completed sign-in lifts it.
            settings.autoLoginBlocked = true
            clearPendingOAuthGrant()
            settings.pendingSignIn = null
            signInRefusal = null
            // The token stays, so the user can sign in again from the Known servers list.
            serviceClient.logout()
            _authState.value = AuthState.Idle
            Result.success(Unit)
        } catch (e: Exception) {
            settings.autoLoginBlocked = false
            Result.failure(e)
        }
    }

    fun close() {
        scope.cancel()
    }

    /** What an OAuth deep link carries to complete the sign-in. */
    private sealed interface OAuthGrant {
        val signIn: PendingSignIn

        data class Token(val token: String, override val signIn: PendingSignIn) : OAuthGrant

        data class Code(
            val code: String,
            val state: String,
            val codeVerifier: String,
            val remoteId: String?,
            override val signIn: PendingSignIn,
        ) : OAuthGrant
    }

    /** The server refused to start a sign-in. [text] tells the user why. */
    private class SignInRefusedException(val text: DisplayString) : Exception()

    private companion object {
        /**
         * How long a deep-link OAuth grant may wait for a transport that can spend it.
         * Longer than the old connect wait because the window now covers a full
         * foreground reconnect, including its backoff, not just a readiness check.
         */
        const val OAUTH_TOKEN_WAIT_MS = 20_000L
    }
}
