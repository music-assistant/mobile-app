package io.music_assistant.client.auth

import com.russhwolf.settings.MapSettings
import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.api.ConnectionLostException
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.connection.ConnectionManager
import io.music_assistant.client.data.model.server.AuthProvider
import io.music_assistant.client.data.model.server.SERVER_2_11_SCHEMA
import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.data.model.server.User
import io.music_assistant.client.data.model.server.events.Event
import io.music_assistant.client.settings.ConnectionHistoryEntry
import io.music_assistant.client.settings.ConnectionType
import io.music_assistant.client.settings.KnownUser
import io.music_assistant.client.settings.PendingSignIn
import io.music_assistant.client.settings.SavedLogin
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.ui.compose.auth.AuthenticationViewModel
import io.music_assistant.client.ui.compose.auth.hidesPasswordForm
import io.music_assistant.client.ui.utils.toDisplayString
import io.music_assistant.client.utils.AuthProcessState
import io.music_assistant.client.utils.ConnectionData
import io.music_assistant.client.utils.SavedToken
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.currentTimeMillis
import io.music_assistant.client.webrtc.DataChannelWrapper
import io.music_assistant.client.webrtc.WebRTCHttpProxy
import io.music_assistant.client.webrtc.model.RemoteId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.auth_error_idp_unreachable
import musicassistantclient.composeapp.generated.resources.auth_error_login_no_account
import musicassistantclient.composeapp.generated.resources.auth_error_other_server
import musicassistantclient.composeapp.generated.resources.auth_error_sign_in_expired
import musicassistantclient.composeapp.generated.resources.auth_error_sign_in_failed
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Guards the cancellation contract that [io.music_assistant.client.ui.compose.auth.AuthenticationViewModel]
 * depends on. The viewmodel loads providers inside a `flatMapLatest`, so a
 * session-state change (disconnect, Direct↔WebRTC switch) cancels the
 * in-flight [AuthenticationManager.getProviders] coroutine as a matter of
 * routine. Because `CancellationException` is an [Exception], the manager's
 * broad `catch (e: Exception)` blocks would otherwise swallow it — surfacing a
 * spurious [AuthState.Error] (getProviders, login) or an absorbed failure
 * Result (getOAuthUrl) instead of letting the coroutine cancel. Each cancellable
 * suspend entry point is verified here.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AuthenticationManagerTest {
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `getProviders rethrows cancellation instead of driving authState to Error`() = runTest {
        val client = StubServiceClient()
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            val job = launch { manager.getProviders() }
            runCurrent() // getProviders sets Loading, then suspends inside sendRequest

            assertEquals(
                AuthState.Loading,
                manager.authState.value,
                "Precondition: an in-flight getProviders() shows Loading",
            )

            job.cancel()
            runCurrent() // deliver the cancellation into the suspended sendRequest

            assertTrue(
                manager.authState.value !is AuthState.Error,
                "Cancelling an in-flight getProviders() must not be swallowed into a " +
                    "spurious AuthState.Error",
            )
            assertTrue(job.isCancelled, "The cancellation must propagate, not be absorbed")
        } finally {
            manager.close()
        }
    }

    @Test
    fun `loginWithCredentials rethrows cancellation instead of driving authState to Error`() = runTest {
        val client = StubServiceClient()
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            val job = launch { manager.loginWithCredentials("builtin", "user", "pass") }
            runCurrent() // login sets Loading, then suspends inside serviceClient.login

            job.cancel()
            runCurrent()

            assertTrue(
                manager.authState.value !is AuthState.Error,
                "Cancelling an in-flight login must not be swallowed into a spurious AuthState.Error",
            )
            assertTrue(job.isCancelled, "The cancellation must propagate, not be absorbed")
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a provider load that the transport drops leaves no error on the login screen`() = runTest {
        val client = StubServiceClient()
        client.respond = { Result.failure(ConnectionLostException("Transport disconnected")) }
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            val result = manager.getProviders()

            assertTrue(result.isFailure)
            assertEquals(
                AuthState.Loading,
                manager.authState.value,
                "The reconnect loads the providers again, so a load that died with the old " +
                    "socket must not show as a failure",
            )
        } finally {
            manager.close()
        }
    }

    @Test
    fun `loginWithToken spends the trimmed token as a manual login`() = runTest {
        val client = StubServiceClient()
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.loginWithToken(" long-lived\n")

            assertEquals(
                listOf("long-lived" to false),
                client.authorizeCalls,
                "A pasted token must reach the server without its surrounding whitespace " +
                    "and never as a silent auto-login",
            )
            assertEquals(AuthState.Loading, manager.authState.value)
        } finally {
            manager.close()
        }
    }

    @Test
    fun `getOAuthUrl rethrows cancellation instead of completing with a failure result`() = runTest {
        val client = StubServiceClient()
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            // getOAuthUrl shows an error only for a failure Result, and job.isCancelled is
            // true whether or not the body swallows the cancellation — so the discriminator is the
            // return value: a propagated cancellation yields no Result at all, while a
            // swallowed one is absorbed into Result.failure and assigned here.
            var result: Result<String>? = null
            val job = launch { result = manager.getOAuthUrl(HA_PROVIDER, "musicassistant://auth/callback") }
            runCurrent() // suspends inside serviceClient.sendRequest

            job.cancel()
            runCurrent()

            assertNull(
                result,
                "Cancellation must propagate; getOAuthUrl must not absorb it into a failure Result",
            )
        } finally {
            manager.close()
        }
    }

    // --- OAuth deep-link token buffering (issue #901) ---

    @Test
    fun `a deep-link OAuth token is spent once the transport becomes ready`() = runTest {
        val client = StubServiceClient()
        val manager = AuthenticationManager(client, settingsWithPendingToken())
        try {
            // The deep link arrives while the foreground reconnect is still in flight,
            // so there is no live socket to send on yet.
            manager.handleOAuthCallbackUrl(TOKEN_CALLBACK)
            runCurrent()

            assertTrue(
                client.authorizeCalls.isEmpty(),
                "The token must not be sent while no transport can carry it",
            )

            client.sessionState.value = awaitingAuth()
            runCurrent()

            assertEquals(
                listOf("oauth-token" to false),
                client.authorizeCalls,
                "The buffered token must be spent as a user-initiated login once ready",
            )
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a deep-link OAuth token survives a reconnect that aborts the first attempt`() = runTest {
        val client = StubServiceClient()
        val manager = AuthenticationManager(client, settingsWithPendingToken())
        try {
            client.sessionState.value = awaitingAuth()
            manager.handleOAuthCallbackUrl(TOKEN_CALLBACK)
            runCurrent()
            assertEquals(1, client.authorizeCalls.size, "Precondition: the first attempt was made")

            // The transport bounces: authorize resolved to Aborted, nothing settled.
            client.sessionState.value = SessionState.Reconnecting.Direct(
                attempt = 1,
                connectionInfo = CONNECTION,
            )
            runCurrent()
            client.sessionState.value = awaitingAuth()
            runCurrent()

            assertEquals(
                listOf("oauth-token" to false, "oauth-token" to false),
                client.authorizeCalls,
                "An aborted attempt must not consume the token — the reconnect has to retry it",
            )
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a spent OAuth token is not replayed after the session authenticates`() = runTest {
        val client = StubServiceClient()
        val manager = AuthenticationManager(client, settingsWithPendingToken())
        try {
            client.sessionState.value = awaitingAuth()
            manager.handleOAuthCallbackUrl(TOKEN_CALLBACK)
            runCurrent()

            client.sessionState.value = SessionState.Connected.Direct(
                connectionInfo = CONNECTION,
                connectionData = ConnectionData(
                    serverInfo = SERVER_INFO,
                    user = USER,
                    token = "oauth-token",
                ),
            )
            runCurrent()
            client.sessionState.value = awaitingAuth()
            runCurrent()

            assertEquals(
                listOf("oauth-token" to false, "oauth-token" to true),
                client.authorizeCalls,
                "Once authenticated the token is spent and persisted, so a later AwaitingAuth " +
                    "must re-auth through the saved-token path (isAutoLogin = true), not replay " +
                    "the pending one as a fresh user login",
            )
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a deep-link OAuth token is spent when a previous attempt already failed`() = runTest {
        val client = StubServiceClient()
        val manager = AuthenticationManager(client, settingsWithPendingToken())
        try {
            // AwaitingAuth(Failed) never emits again on its own, so nothing but the
            // callback itself can drive the retry.
            client.sessionState.value = awaitingAuth(AuthProcessState.Failed("earlier failure"))
            runCurrent()

            manager.handleOAuthCallbackUrl(TOKEN_CALLBACK)
            runCurrent()

            assertEquals(
                listOf("oauth-token" to false),
                client.authorizeCalls,
                "A token arriving into a failed auth state must still be spent, not left to " +
                    "expire on the watchdog",
            )
        } finally {
            manager.close()
        }
    }

    @Test
    fun `an automatic login without a reply keeps the saved token and a refusal clears it`() = runTest {
        val client = StubServiceClient()
        val settings = SettingsRepository(MapSettings(), MapSettings())
        val manager = AuthenticationManager(client, settings)
        try {
            settings.setTokenForServer(SERVER_INFO.serverId, "saved")
            client.sessionState.value = awaitingAuth()
            runCurrent()
            assertEquals(listOf("saved" to true), client.authorizeCalls)
            client.sessionState.value =
                awaitingAuth(AuthProcessState.Failed("no reply", SavedToken.KEEP_AND_RETRY))
            runCurrent()
            assertEquals("saved", settings.getTokenForServer(SERVER_INFO.serverId))

            // The client retries through NotStarted, and the retry is refused.
            client.sessionState.value = awaitingAuth()
            runCurrent()
            assertEquals(listOf("saved" to true, "saved" to true), client.authorizeCalls)
            client.sessionState.value = awaitingAuth(AuthProcessState.Failed("refused"))
            runCurrent()
            assertEquals(null, settings.getTokenForServer(SERVER_INFO.serverId))
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a wrong password after an automatic login without a reply keeps the saved token`() = runTest {
        val client = StubServiceClient()
        val settings = SettingsRepository(MapSettings(), MapSettings())
        val manager = AuthenticationManager(client, settings)
        try {
            settings.setTokenForServer(SERVER_INFO.serverId, "saved")
            client.sessionState.value = awaitingAuth()
            runCurrent()
            client.sessionState.value =
                awaitingAuth(AuthProcessState.Failed("no reply", SavedToken.KEEP_AND_RETRY))
            runCurrent()

            manager.loginWithToken("typed")
            runCurrent()
            client.sessionState.value = awaitingAuth(AuthProcessState.Failed("refused"))
            runCurrent()

            assertEquals(listOf("saved" to true, "typed" to false), client.authorizeCalls)
            assertEquals(
                "saved",
                settings.getTokenForServer(SERVER_INFO.serverId),
                "The refusal of the typed token must not clear the token of the automatic login",
            )
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a logout blocks the saved sign-in after a restart until a manual login`() = runTest {
        val client = StubServiceClient()
        val settings = SettingsRepository(MapSettings(), MapSettings())
        settings.setTokenForServer(SERVER_INFO.serverId, "saved")
        AuthenticationManager(client, settings).let { manager ->
            manager.logout()
            manager.close()
        }

        val restarted = AuthenticationManager(client, settings)
        try {
            client.sessionState.value = awaitingAuth()
            runCurrent()
            assertEquals(
                emptyList(),
                client.authorizeCalls,
                "A restart must not sign the logged-out user in again",
            )

            restarted.loginWithToken("typed")
            client.sessionState.value = awaitingAuth(AuthProcessState.Failed("Invalid token"))
            client.sessionState.value = awaitingAuth()
            runCurrent()
            assertEquals(
                listOf("typed" to false),
                client.authorizeCalls,
                "A refused login must not sign the logged-out user in again",
            )

            client.sessionState.value = authenticated(token = "typed")
            client.sessionState.value = awaitingAuth()
            runCurrent()
            assertEquals(listOf("typed" to false, "typed" to true), client.authorizeCalls)
        } finally {
            restarted.close()
        }
    }

    // --- OAuth cancellation (issue #901, item 3) ---

    @Test
    fun `a handler that cannot report cancellation still has abandonment inferred`() = runTest {
        val client = StubServiceClient()
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.oauthHandler = FakeOAuthHandler(reportsCancellation = false)
            manager.startOAuthFlow("https://example.test/authorize")
            runCurrent()
            assertEquals(AuthState.Loading, manager.authState.value, "Precondition: flow pending")

            client.foregroundEventsFlow.emit(Unit)
            runCurrent()

            assertEquals(
                AuthState.Idle,
                manager.authState.value,
                "Custom Tabs backgrounds the app and never reports a dismissal, so returning " +
                    "to the foreground without a callback is the only cancellation signal there is",
            )
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a handler that reports cancellation suppresses the foreground heuristic`() = runTest {
        val client = StubServiceClient()
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.oauthHandler = FakeOAuthHandler(reportsCancellation = true)
            manager.startOAuthFlow("https://example.test/authorize")
            runCurrent()

            client.foregroundEventsFlow.emit(Unit)
            runCurrent()

            assertEquals(
                AuthState.Loading,
                manager.authState.value,
                "An in-app auth session reports its own dismissal, so a foreground event must " +
                    "not tear down a flow that is still on screen",
            )
        } finally {
            manager.close()
        }
    }

    @Test
    fun `cancelOAuthFlow is a no-op unless a flow is pending`() = runTest {
        val client = StubServiceClient()
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.cancelOAuthFlow("dismissed")
            assertEquals(
                AuthState.Idle,
                manager.authState.value,
                "A late or duplicate cancel must not manufacture an error out of nothing",
            )

            manager.oauthHandler = FakeOAuthHandler(reportsCancellation = true)
            manager.startOAuthFlow("https://example.test/authorize")
            runCurrent()
            manager.cancelOAuthFlow("dismissed")
            val afterFirst = manager.authState.value
            manager.cancelOAuthFlow("dismissed again")

            assertTrue(afterFirst is AuthState.Error)
            assertEquals(AuthState.Error("dismissed"), afterFirst)
            assertEquals(
                afterFirst,
                manager.authState.value,
                "The handler may cancel without knowing whether something else already settled " +
                    "the flow, so a second call must change nothing",
            )
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a dismissal with no reason drops back to the login screen without an error`() = runTest {
        val client = StubServiceClient()
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.oauthHandler = FakeOAuthHandler(reportsCancellation = true)
            manager.startOAuthFlow("https://example.test/authorize")
            runCurrent()

            manager.cancelOAuthFlow(null)

            assertEquals(
                AuthState.Idle,
                manager.authState.value,
                "Backing out of the sheet is a choice, not a failure — no error banner",
            )
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a token saved for this server drives a silent auto-login`() = runTest {
        val client = StubServiceClient()
        val settings = SettingsRepository(MapSettings(), MapSettings())
        settings.setTokenForServer(SERVER_INFO.serverId, "saved-token")
        val manager = AuthenticationManager(client, settings)
        try {
            client.sessionState.value = awaitingAuth()
            runCurrent()

            assertEquals(
                listOf("saved-token" to true),
                client.authorizeCalls,
                "The saved token must be spent as an auto-login",
            )
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a token saved for another server is never offered to this one`() = runTest {
        val client = StubServiceClient()
        val settings = SettingsRepository(MapSettings(), MapSettings())
        // The same address now hosts a different server, for example a beta build.
        settings.setTokenForServer("another-server", "saved-token")
        val manager = AuthenticationManager(client, settings)
        try {
            client.sessionState.value = awaitingAuth()
            runCurrent()

            assertTrue(client.authorizeCalls.isEmpty(), "No token belongs to this server")
            assertTrue(
                client.forceDisconnectCalls.isEmpty(),
                "An unknown server must present the login form, not kill the connection",
            )
        } finally {
            manager.close()
        }
    }

    @Test
    fun `authenticating saves the token under the id the auto-login reads back`() = runTest {
        val client = StubServiceClient()
        val settings = SettingsRepository(MapSettings(), MapSettings())
        val manager = AuthenticationManager(client, settings)
        try {
            client.sessionState.value = authenticated("fresh-token")
            runCurrent()

            assertEquals("fresh-token", settings.getTokenForServer(SERVER_INFO.serverId))
            val entry = settings.connectionHistory.value.single()
            assertEquals(SERVER_INFO.serverId, entry.serverId)
            assertTrue(
                settings.hasCredentialsForAddress(entry.serverIdentifier),
                "The saved-credentials button must light up for this address",
            )
        } finally {
            manager.close()
        }
    }

    @Test
    fun `authenticating saves the token under the user and retires the token of the server`() = runTest {
        val client = StubServiceClient()
        val settings = SettingsRepository(MapSettings(), MapSettings())
        settings.setTokenForServer(SERVER_INFO.serverId, "old-token")
        val manager = AuthenticationManager(client, settings)
        try {
            client.sessionState.value = authenticated("fresh-token", User(userId = "u1", username = "daveb"))
            runCurrent()

            assertEquals("fresh-token", settings.getToken(SERVER_INFO.serverId, "u1"))
            assertNull(settings.getTokenForServer(SERVER_INFO.serverId), "The token without a user is retired")
            assertEquals("u1", settings.knownUsers.value.getValue(SERVER_INFO.serverId).single().userId)
            assertEquals(SavedLogin("u1", "fresh-token"), settings.savedLogin(SERVER_INFO.serverId))
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a refused automatic login clears the token it tried and a refused manual login clears none`() = runTest {
        val client = StubServiceClient()
        val settings = SettingsRepository(MapSettings(), MapSettings())
        settings.rememberUser(SERVER_INFO.serverId, KnownUser("u1", lastUsedAt = 1))
        settings.setToken(SERVER_INFO.serverId, "u1", "tok-1")
        settings.rememberUser(SERVER_INFO.serverId, KnownUser("u2", lastUsedAt = 2))
        settings.setToken(SERVER_INFO.serverId, "u2", "tok-2")
        val manager = AuthenticationManager(client, settings)
        try {
            client.sessionState.value = awaitingAuth()
            runCurrent()
            assertEquals(listOf("tok-2" to true), client.authorizeCalls, "The most recent user signs in")

            client.sessionState.value = awaitingAuth(AuthProcessState.Failed("refused"))
            runCurrent()
            assertNull(settings.getToken(SERVER_INFO.serverId, "u2"))
            assertEquals("tok-1", settings.getToken(SERVER_INFO.serverId, "u1"), "The other user keeps its token")

            // A wrong password typed on the login form is refused in the same way.
            client.sessionState.value = awaitingAuth(AuthProcessState.Failed("wrong password"))
            runCurrent()
            assertEquals("tok-1", settings.getToken(SERVER_INFO.serverId, "u1"))
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a logout keeps the token for the known servers list`() = runTest {
        val client = StubServiceClient()
        val settings = SettingsRepository(MapSettings(), MapSettings())
        val manager = AuthenticationManager(client, settings)
        try {
            client.sessionState.value = authenticated("fresh-token", User(userId = "u1", username = "daveb"))
            runCurrent()

            manager.logout()
            client.sessionState.value = awaitingAuth(AuthProcessState.LoggedOut)
            runCurrent()

            assertEquals("fresh-token", settings.getToken(SERVER_INFO.serverId, "u1"))
            client.sessionState.value = awaitingAuth()
            runCurrent()
            assertTrue(client.authorizeCalls.isEmpty(), "No automatic sign-in after a logout")
        } finally {
            manager.close()
        }
    }

    // --- Sign-in that returns to the app (PKCE, server 2.11 over Remote Access, issue #1184) ---

    @Test
    fun `a remote sign-in returns to the app and exchanges the code with its verifier`() = runTest {
        val client = StubServiceClient()
        client.sessionState.value = remoteAwaitingAuth()
        client.respond = { request ->
            when (request.command) {
                "auth/authorization_url" -> authorizationUrlAnswer(state = "n.state-1")
                "auth/exchange" -> loginAnswer("exchanged-token")
                else -> null
            }
        }
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            val url = manager.getOAuthUrl(HA_PROVIDER, OAuthCallback.RETURN_URL)
            assertEquals("https://ha.example/auth/authorize", url.getOrNull())
            val start = checkNotNull(client.requests.single().args)
            assertEquals("app", start.string("redirect_target"))
            assertEquals("S256", start.string("code_challenge_method"))

            manager.handleOAuthCallbackUrl(
                "musicassistant://auth/callback?code=ha-code&state=n.state-1",
            )
            runCurrent()

            val exchange = checkNotNull(client.requests.last().args)
            assertEquals("n.state-1", exchange.string("state"))
            assertEquals("ha-code", exchange.string("code"))
            assertEquals(
                start.string("code_challenge"),
                Pkce.challengeOf(checkNotNull(exchange.string("code_verifier"))),
                "The verifier must be the one whose challenge started the sign-in",
            )
            assertEquals(listOf("exchanged-token" to false), client.authorizeCalls)
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a direct session keeps the server callback flow`() = runTest {
        val client = StubServiceClient()
        client.sessionState.value = awaitingAuth(
            serverInfo = ServerInfo(serverId = "server-1", schemaVersion = SERVER_2_11_SCHEMA),
        )
        client.respond = { authorizationUrlAnswer(state = "w.state-1") }
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.getOAuthUrl(HA_PROVIDER, OAuthCallback.RETURN_URL)

            val start = checkNotNull(client.requests.single().args)
            assertNull(start["code_challenge"], "The server refuses the app return outside Remote Access")
            assertNull(start["redirect_target"])
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a remote session on server 2_10 keeps the server callback flow`() = runTest {
        val client = StubServiceClient()
        client.sessionState.value = remoteAwaitingAuth(schemaVersion = SERVER_2_11_SCHEMA - 1)
        client.respond = { authorizationUrlAnswer(state = "w.state-1") }
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.getOAuthUrl(HA_PROVIDER, OAuthCallback.RETURN_URL)

            assertNull(checkNotNull(client.requests.single().args)["code_challenge"])
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a code for a sign-in this app did not start fails without an exchange`() = runTest {
        val client = StubServiceClient()
        client.sessionState.value = remoteAwaitingAuth()
        client.respond = { authorizationUrlAnswer(state = "n.state-1") }
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.oauthHandler = FakeOAuthHandler(reportsCancellation = true)
            manager.getOAuthUrl(HA_PROVIDER, OAuthCallback.RETURN_URL)
            manager.startOAuthFlow("https://ha.example/auth/authorize")

            manager.handleOAuthCallbackUrl(
                "musicassistant://auth/callback?code=ha-code&state=n.other",
            )
            runCurrent()

            assertIs<AuthState.Error>(manager.authState.value)
            assertTrue(client.requests.none { it.command == "auth/exchange" })
            assertTrue(client.authorizeCalls.isEmpty())
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a refused exchange shows the server error`() = runTest {
        val client = StubServiceClient()
        client.sessionState.value = remoteAwaitingAuth()
        client.respond = { request ->
            when (request.command) {
                "auth/authorization_url" -> authorizationUrlAnswer(state = "n.state-1")
                else -> Result.success(
                    answer(
                        buildJsonObject {
                            put("success", false)
                            put("error", "This sign-in is invalid or has expired")
                        },
                    ),
                )
            }
        }
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.getOAuthUrl(HA_PROVIDER, OAuthCallback.RETURN_URL)
            manager.handleOAuthCallbackUrl(
                "musicassistant://auth/callback?code=ha-code&state=n.state-1",
            )
            runCurrent()

            assertEquals(
                AuthState.Error("This sign-in is invalid or has expired"),
                manager.authState.value,
            )
            assertTrue(client.authorizeCalls.isEmpty())
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a reconnect after the exchange spends the token and does not repeat the exchange`() = runTest {
        val client = StubServiceClient()
        client.sessionState.value = remoteAwaitingAuth()
        client.respond = { request ->
            when (request.command) {
                "auth/authorization_url" -> authorizationUrlAnswer(state = "n.state-1")
                "auth/exchange" -> loginAnswer("exchanged-token")
                else -> null
            }
        }
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.getOAuthUrl(HA_PROVIDER, OAuthCallback.RETURN_URL)
            manager.handleOAuthCallbackUrl(
                "musicassistant://auth/callback?code=ha-code&state=n.state-1",
            )
            runCurrent()

            // The transport bounces: `auth` resolved to Aborted, nothing settled.
            client.sessionState.value = SessionState.Reconnecting.WebRTC(
                attempt = 1,
                remoteId = REMOTE_ID,
            )
            runCurrent()
            client.sessionState.value = remoteAwaitingAuth()
            runCurrent()

            assertEquals(1, client.requests.count { it.command == "auth/exchange" })
            assertEquals(
                listOf("exchanged-token" to false, "exchanged-token" to false),
                client.authorizeCalls,
                "The server accepts a code once, so the retry must spend the token",
            )
        } finally {
            manager.close()
        }
    }

    // --- Sign-in that returns to the app on a direct connection (schema 142) ---

    @Test
    fun `a direct sign-in returns to the app and exchanges the code with its verifier`() = runTest {
        val client = signInClient(directAwaitingAuth())
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.getOAuthUrl(EXAMPLE_PROVIDER, OAuthCallback.RETURN_URL)
            val start = checkNotNull(client.requests.single().args)
            assertEquals("example--1", start.string("provider_id"))
            assertEquals("server", start.string("redirect_target"))

            manager.handleOAuthCallbackUrl(CODE_CALLBACK)
            runCurrent()

            val exchange = checkNotNull(client.requests.last().args)
            assertEquals("n.state-1", exchange.string("state"))
            assertEquals("one-time-code", exchange.string("code"))
            assertEquals(
                start.string("code_challenge"),
                Pkce.challengeOf(checkNotNull(exchange.string("code_verifier"))),
            )
            assertEquals(listOf("exchanged-token" to false), client.authorizeCalls)
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a direct sign-in below schema 142 spends the token of the callback`() = runTest {
        val client = signInClient(directAwaitingAuth(schemaVersion = 141))
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.getOAuthUrl(HA_PROVIDER, OAuthCallback.RETURN_URL)
            assertEquals(setOf("provider_id", "return_url"), client.requests.single().args?.keys)

            manager.handleOAuthCallbackUrl("musicassistant://auth/callback?code=access-token")
            runCurrent()

            assertTrue(client.requests.none { it.command == "auth/exchange" })
            assertEquals(listOf("access-token" to false), client.authorizeCalls)
        } finally {
            manager.close()
        }
    }

    // --- Passkey over Remote Access, on the page of the hosted web app (schema 149) ---

    @Test
    fun `a passkey gets a button over Remote Access from schema 149 only`() = runTest {
        // The server lists it without a redirect over Remote Access and with one on a direct connection.
        suspend fun hasButton(session: SessionState, listedWithRedirect: Boolean): Boolean {
            val options = signInOptions(true, passkeyMethod(requiresRedirect = listedWithRedirect))
            return loadedProviders(session, options).single { it.id == "passkey" }.requiresRedirect
        }

        assertTrue(hasButton(remoteAwaitingAuth(schemaVersion = 149), listedWithRedirect = false))
        assertFalse(hasButton(remoteAwaitingAuth(schemaVersion = 148), listedWithRedirect = false))
        assertFalse(hasButton(directAwaitingAuth(schemaVersion = 149), listedWithRedirect = false))
        assertTrue(hasButton(directAwaitingAuth(schemaVersion = 149), listedWithRedirect = true))
    }

    @Test
    fun `only the available passkey of the server gets the button`() = runTest {
        val remote = remoteAwaitingAuth(schemaVersion = 149)

        assertEquals(
            listOf("passkey"),
            loadedProviders(remote, signInOptions(false, passkeyMethod())).map { it.id },
            "The button is a way in, so the password form can hide",
        )
        assertEquals(
            listOf("builtin"),
            loadedProviders(remote, signInOptions(false, passkeyMethod(available = false))).map { it.id },
        )
        assertFalse(
            loadedProviders(remote, signInOptions(true, signInMethod("example--1", requiresRedirect = false)))
                .single { it.id == "example--1" }.requiresRedirect,
            "Another method without a redirect still has no button",
        )
    }

    @Test
    fun `a remote passkey sign-in returns to the app and exchanges the answer`() = runTest {
        val client = passkeyClient(remoteAwaitingAuth(schemaVersion = 149))
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            assertEquals(PASSKEY_PAGE, manager.getOAuthUrl(PASSKEY_PROVIDER, OAuthCallback.RETURN_URL).getOrNull())
            val start = checkNotNull(client.requests.single().args)
            assertEquals("passkey", start.string("provider_id"))
            assertEquals("musicassistant://auth/callback", start.string("return_url"))
            assertEquals("app", start.string("redirect_target"))
            assertEquals("S256", start.string("code_challenge_method"))

            manager.handleOAuthCallbackUrl(PASSKEY_CALLBACK)
            runCurrent()

            val exchange = checkNotNull(client.requests.last().args)
            assertEquals("n.state-1", exchange.string("state"))
            assertEquals("a.b.c.d.e", exchange.string("code"))
            assertEquals(
                start.string("code_challenge"),
                Pkce.challengeOf(checkNotNull(exchange.string("code_verifier"))),
            )
            assertEquals(listOf("exchanged-token" to false), client.authorizeCalls)
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a remote passkey sign-in opens only the page of the hosted web app`() = runTest {
        listOf(
            "http://app.music-assistant.io/auth/passkey/#state=n.state-1",
            "https://app.music-assistant.io.example/auth/passkey/#state=n.state-1",
            "https://ma.example/auth/passkey/#state=n.state-1",
            "https://app.music-assistant.io:8443/auth/passkey/#state=n.state-1",
            "https://user@app.music-assistant.io/auth/passkey/#state=n.state-1",
            "https://app.music-assistant.io/auth/passkey/?next=x#state=n.state-1",
            "https://app.music-assistant.io/auth/passkey#state=n.state-1",
            "https://app.music-assistant.io/auth/passkey/other/#state=n.state-1",
            "https://app.music-assistant.io/auth/passkey/",
        ).forEach { address ->
            val client = passkeyClient(remoteAwaitingAuth(schemaVersion = 149), address)
            val settings = SettingsRepository(MapSettings(), MapSettings())
            val manager = AuthenticationManager(client, settings)
            try {
                assertTrue(manager.getOAuthUrl(PASSKEY_PROVIDER, OAuthCallback.RETURN_URL).isFailure, address)
                assertEquals(SIGN_IN_FAILED, manager.authState.value, address)
                assertNull(settings.pendingSignIn, "No sign-in waits for the browser: $address")
            } finally {
                manager.close()
            }
        }
    }

    @Test
    fun `a remote passkey sign-in opens its page without the session of the browser`() = runTest {
        val client = passkeyClient(remoteAwaitingAuth(schemaVersion = 149))
        val handler = FakeOAuthHandler(reportsCancellation = true)
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        manager.oauthHandler = handler
        try {
            manager.startOAuthFlow(manager.getOAuthUrl(PASSKEY_PROVIDER, OAuthCallback.RETURN_URL).getOrThrow())

            assertEquals(listOf(PASSKEY_PAGE), handler.openedUrls)
            assertEquals(listOf(false), handler.sharedBrowserSessions, "sharesBrowserSession of the passkey page")
        } finally {
            manager.close()
        }
    }

    @Test
    fun `another remote sign-in opens its page with the session of the browser`() = runTest {
        val client = signInClient(remoteAwaitingAuth(schemaVersion = 149))
        val handler = FakeOAuthHandler(reportsCancellation = true)
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        manager.oauthHandler = handler
        try {
            manager.startOAuthFlow(manager.getOAuthUrl(HA_PROVIDER, OAuthCallback.RETURN_URL).getOrThrow())

            assertEquals(listOf("https://ha.example/auth/authorize"), handler.openedUrls)
            assertEquals(listOf(true), handler.sharedBrowserSessions, "sharesBrowserSession of the provider page")
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a remote passkey callback without the one Remote ID of the connection is refused`() = runTest {
        val start = "musicassistant://auth/callback?code=a.b.c.d.e&state=n.state-1"
        listOf(
            start,
            "$start&remote_id=",
            "$start&remote_id=${REMOTE_ID.rawId}&remote_id=${REMOTE_ID.rawId}",
            "$start&remote_id=${REMOTE_ID.rawId}&remote_id=${OTHER_REMOTE_ID.rawId}",
            "$start&remote_id=${REMOTE_ID.rawId.lowercase()}",
            "$start&remote_id=${REMOTE_ID.rawId.dropLast(1)}",
            "$start&remote_id=${OTHER_REMOTE_ID.rawId}",
        ).forEach { callback ->
            val client = passkeyClient(remoteAwaitingAuth(schemaVersion = 149))
            val settings = SettingsRepository(MapSettings(), MapSettings())
            val manager = AuthenticationManager(client, settings)
            try {
                manager.getOAuthUrl(PASSKEY_PROVIDER, OAuthCallback.RETURN_URL)
                manager.handleOAuthCallbackUrl(callback)
                runCurrent()

                assertEquals(SIGN_IN_FAILED, manager.authState.value, callback)
                assertNull(settings.pendingSignIn, "A sign-in returns once: $callback")

                manager.handleOAuthCallbackUrl(PASSKEY_CALLBACK)
                runCurrent()
                assertTrue(client.requests.none { it.command == "auth/exchange" }, callback)
                assertTrue(client.authorizeCalls.isEmpty(), callback)
            } finally {
                manager.close()
            }
        }
    }

    @Test
    fun `a remote passkey sign-in completes after a reconnect to the same Remote ID only`() = runTest {
        val remote = remoteAwaitingAuth(schemaVersion = 149)
        listOf(
            remote to true,
            remote.copy(remoteId = OTHER_REMOTE_ID) to false,
            directAwaitingAuth(schemaVersion = 149) to false,
        ).forEach { (reconnected, completes) ->
            // Both callbacks: the ID of the start, and the ID of the connection after the reconnect.
            listOf(REMOTE_ID, OTHER_REMOTE_ID).forEach { returned ->
                val client = passkeyClient(remote)
                val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
                try {
                    manager.getOAuthUrl(PASSKEY_PROVIDER, OAuthCallback.RETURN_URL)
                    client.sessionState.value = SessionState.Disconnected.Backgrounded
                    manager.handleOAuthCallbackUrl(PASSKEY_CALLBACK.replace(REMOTE_ID.rawId, returned.rawId))
                    client.sessionState.value = reconnected
                    runCurrent()

                    val expected = if (completes && returned == REMOTE_ID) 1 else 0
                    val case = "$reconnected, callback for $returned"
                    assertEquals(expected, client.requests.count { it.command == "auth/exchange" }, case)
                    if (expected == 0) assertEquals(SIGN_IN_FAILED, manager.authState.value, case)
                } finally {
                    manager.close()
                }
            }
        }
    }

    @Test
    fun `a remote passkey exchange that lost its connection repeats on the same Remote ID only`() = runTest {
        val remote = remoteAwaitingAuth(schemaVersion = 149)
        listOf(remote to 2, remote.copy(remoteId = OTHER_REMOTE_ID) to 1).forEach { (reconnected, exchanges) ->
            val client = passkeyClient(remote)
            val answered = client.respond
            client.respond = { request ->
                when (request.command) {
                    "auth/exchange" -> Result.failure(ConnectionLostException("Transport disconnected"))
                    else -> answered(request)
                }
            }
            val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
            try {
                manager.getOAuthUrl(PASSKEY_PROVIDER, OAuthCallback.RETURN_URL)
                manager.handleOAuthCallbackUrl(PASSKEY_CALLBACK)
                runCurrent()
                client.sessionState.value = SessionState.Reconnecting.WebRTC(attempt = 1, remoteId = REMOTE_ID)
                runCurrent()
                client.sessionState.value = reconnected
                runCurrent()

                assertEquals(exchanges, client.requests.count { it.command == "auth/exchange" }, "$reconnected")
                if (exchanges == 1) assertEquals(SIGN_IN_FAILED, manager.authState.value)
            } finally {
                manager.close()
            }
        }
    }

    @Test
    fun `a remote passkey sign-in keeps its Remote ID across a restart`() = runTest {
        listOf(REMOTE_ID to 1, OTHER_REMOTE_ID to 0).forEach { (connected, exchanges) ->
            val general = MapSettings()
            val secrets = MapSettings()
            val remote = remoteAwaitingAuth(schemaVersion = 149)
            AuthenticationManager(passkeyClient(remote), SettingsRepository(general, secrets)).let { manager ->
                manager.getOAuthUrl(PASSKEY_PROVIDER, OAuthCallback.RETURN_URL)
                manager.close()
            }

            val client = passkeyClient(remote.copy(remoteId = connected))
            val restarted = AuthenticationManager(client, SettingsRepository(general, secrets))
            try {
                restarted.handleOAuthCallbackUrl(PASSKEY_CALLBACK)
                runCurrent()

                assertEquals(exchanges, client.requests.count { it.command == "auth/exchange" }, "$connected")
            } finally {
                restarted.close()
            }
        }
    }

    @Test
    fun `other sign-ins open the address of the server and ignore a Remote ID`() = runTest {
        val direct = directAwaitingAuth(schemaVersion = 149)
        val remote = remoteAwaitingAuth(schemaVersion = 149)
        listOf(
            direct to PASSKEY_PROVIDER to "server",
            direct to EXAMPLE_PROVIDER to "server",
            remote to HA_PROVIDER to "app",
        ).forEach { (signIn, redirectTarget) ->
            val (session, provider) = signIn
            val client = passkeyClient(session, page = "https://ma.example/auth/passkey?state=n.state-1")
            val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
            try {
                assertTrue(manager.getOAuthUrl(provider, OAuthCallback.RETURN_URL).isSuccess)
                assertEquals(redirectTarget, client.requests.single().args?.string("redirect_target"))

                manager.handleOAuthCallbackUrl("$CODE_CALLBACK&remote_id=${OTHER_REMOTE_ID.rawId}")
                runCurrent()
                assertEquals(listOf("exchanged-token" to false), client.authorizeCalls)
            } finally {
                manager.close()
            }
        }
    }

    // --- A pending sign-in across an app restart ---

    @Test
    fun `a sign-in started before a restart is completed after it`() = runTest {
        val general = MapSettings()
        val secrets = MapSettings()
        val started = signInClient(directAwaitingAuth())
        AuthenticationManager(started, SettingsRepository(general, secrets)).let { manager ->
            manager.getOAuthUrl(EXAMPLE_PROVIDER, OAuthCallback.RETURN_URL)
            manager.close()
        }
        assertTrue(
            general.keys.none { general.getStringOrNull(it).orEmpty().contains("n.state-1") },
            "The verifier stays in the secrets store",
        )

        val client = signInClient(SessionState.Disconnected.Initial)
        val restarted = AuthenticationManager(client, SettingsRepository(general, secrets))
        try {
            restarted.handleOAuthCallbackUrl(CODE_CALLBACK)
            runCurrent()
            assertTrue(client.requests.isEmpty(), "Nothing to send before the app is connected")

            client.sessionState.value = directAwaitingAuth()
            runCurrent()

            assertEquals(
                started.requests.single().args?.string("code_challenge"),
                Pkce.challengeOf(checkNotNull(client.requests.single().args?.string("code_verifier"))),
            )
            assertEquals(listOf("exchanged-token" to false), client.authorizeCalls)

            restarted.handleOAuthCallbackUrl(CODE_CALLBACK)
            runCurrent()
            assertEquals(1, client.requests.size, "A sign-in returns once")
        } finally {
            restarted.close()
        }
    }

    @Test
    fun `a restart connects to the server of the sign-in and not to the last signed-in one`() = runTest {
        val started = ConnectionInfo(host = "new.local", port = 8095, isTls = false)
        listOf(
            ConnectionHistoryEntry(ConnectionType.DIRECT, host = started.host, port = started.port, isTls = false),
            ConnectionHistoryEntry(ConnectionType.WEBRTC, remoteId = REMOTE_ID.rawId),
        ).forEach { connected ->
            val settings = SettingsRepository(MapSettings(), MapSettings())
            settings.addOrUpdateHistoryEntry(
                ConnectionHistoryEntry(ConnectionType.DIRECT, "old.local", 8095, serverId = "old"),
            )
            settings.setTokenForServer("old", "saved")
            // The client saves each new connection before the sign-in (`Effect.RecordConnection`).
            settings.addOrUpdateHistoryEntry(connected)
            settings.pendingSignIn = pendingSignIn()

            val client = signInClient(SessionState.Disconnected.Initial)
            val restarted = AuthenticationManager(client, settings)
            try {
                ConnectionManager(client, settings)
                runCurrent()
                assertEquals(listOf(connected.connectionInfo ?: REMOTE_ID), client.connects)

                restarted.handleOAuthCallbackUrl(CODE_CALLBACK)
                client.sessionState.value = directAwaitingAuth()
                runCurrent()
                assertEquals(listOf("exchanged-token" to false), client.authorizeCalls)
            } finally {
                restarted.close()
            }
        }
    }

    @Test
    fun `a sign-in older than 10 minutes has expired`() = runTest {
        val client = signInClient(directAwaitingAuth())
        val settings = SettingsRepository(MapSettings(), MapSettings())
        settings.pendingSignIn = pendingSignIn(age = PendingSignIn.LIFETIME_MS + 1000)
        val manager = AuthenticationManager(client, settings)
        try {
            manager.handleOAuthCallbackUrl(CODE_CALLBACK)
            runCurrent()

            assertEquals(
                AuthState.Error(Res.string.auth_error_sign_in_expired.toDisplayString()),
                manager.authState.value,
            )
            assertTrue(client.requests.isEmpty())
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a code never goes to another server than the one it was started on`() = runTest {
        val client = signInClient(directAwaitingAuth())
        val settings = SettingsRepository(MapSettings(), MapSettings())
        settings.pendingSignIn = pendingSignIn(serverId = "server-2")
        settings.autoLoginBlocked = true
        val manager = AuthenticationManager(client, settings)
        try {
            manager.handleOAuthCallbackUrl(CODE_CALLBACK)
            runCurrent()

            assertEquals(
                AuthState.Error(Res.string.auth_error_other_server.toDisplayString()),
                manager.authState.value,
            )
            assertTrue(client.requests.isEmpty())
            assertTrue(settings.autoLoginBlocked, "A refused sign-in keeps the logout block")
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a refused exchange does not sign the logged-out user in on the next connection`() = runTest {
        val client = signInClient(SessionState.Disconnected.Initial)
        val settings = SettingsRepository(MapSettings(), MapSettings())
        settings.setTokenForServer("server-1", "saved")
        settings.autoLoginBlocked = true
        settings.pendingSignIn = pendingSignIn()
        client.respond = { refusal("login_no_account") }
        val manager = AuthenticationManager(client, settings)
        try {
            client.sessionState.value = directAwaitingAuth()
            manager.handleOAuthCallbackUrl(CODE_CALLBACK)
            runCurrent()
            assertEquals("auth/exchange", client.requests.single().command)

            client.sessionState.value = SessionState.Disconnected.Backgrounded
            client.sessionState.value = directAwaitingAuth()
            runCurrent()
            assertTrue(client.authorizeCalls.isEmpty(), "Only a completed sign-in lifts the logout block")
        } finally {
            manager.close()
        }
    }

    // --- A callback with an access token completes only a sign-in that the app started ---

    @Test
    fun `an access token without a started sign-in is ignored`() = runTest {
        val client = signInClient(directAwaitingAuth())
        val settings = SettingsRepository(MapSettings(), MapSettings())
        settings.autoLoginBlocked = true
        val manager = AuthenticationManager(client, settings)
        try {
            assertTrue(manager.handleOAuthCallbackUrl(TOKEN_CALLBACK), "The link is not a page link")
            runCurrent()

            assertEquals(AuthState.Idle, manager.authState.value)
            assertTrue(client.authorizeCalls.isEmpty())
            assertTrue(settings.autoLoginBlocked, "Only a sign-in of the user lifts the logout block")
        } finally {
            manager.close()
        }
    }

    @Test
    fun `an access token does not complete a sign-in that waits for a code`() = runTest {
        val client = signInClient(directAwaitingAuth())
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.getOAuthUrl(EXAMPLE_PROVIDER, OAuthCallback.RETURN_URL)
            manager.handleOAuthCallbackUrl(TOKEN_CALLBACK)
            runCurrent()
            assertTrue(client.authorizeCalls.isEmpty())

            manager.handleOAuthCallbackUrl(CODE_CALLBACK)
            runCurrent()
            assertEquals(listOf("exchanged-token" to false), client.authorizeCalls)
        } finally {
            manager.close()
        }
    }

    @Test
    fun `an access token completes a started sign-in once`() = runTest {
        val client = signInClient(directAwaitingAuth(schemaVersion = 141))
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.getOAuthUrl(HA_PROVIDER, OAuthCallback.RETURN_URL)

            manager.handleOAuthCallbackUrl(TOKEN_CALLBACK)
            runCurrent()
            assertEquals(listOf("oauth-token" to false), client.authorizeCalls)

            manager.handleOAuthCallbackUrl(TOKEN_CALLBACK)
            runCurrent()
            assertEquals(1, client.authorizeCalls.size, "A sign-in returns once")
        } finally {
            manager.close()
        }
    }

    @Test
    fun `an access token completes a sign-in started before a restart`() = runTest {
        val general = MapSettings()
        val secrets = MapSettings()
        val started = signInClient(directAwaitingAuth(schemaVersion = 141))
        AuthenticationManager(started, SettingsRepository(general, secrets)).let { manager ->
            manager.getOAuthUrl(HA_PROVIDER, OAuthCallback.RETURN_URL)
            manager.close()
        }

        val client = signInClient(SessionState.Disconnected.Initial)
        val settings = SettingsRepository(general, secrets)
        assertEquals("server-1", settings.pendingSignIn?.serverId)
        val restarted = AuthenticationManager(client, settings)
        try {
            restarted.handleOAuthCallbackUrl(TOKEN_CALLBACK)
            client.sessionState.value = directAwaitingAuth(schemaVersion = 141)
            runCurrent()

            assertEquals(listOf("oauth-token" to false), client.authorizeCalls)
        } finally {
            restarted.close()
        }
    }

    @Test
    fun `an access token for a sign-in older than 10 minutes is refused`() = runTest {
        val client = signInClient(directAwaitingAuth())
        val manager = AuthenticationManager(
            client,
            settingsWithPendingToken(age = PendingSignIn.LIFETIME_MS + 1000),
        )
        try {
            manager.handleOAuthCallbackUrl(TOKEN_CALLBACK)
            runCurrent()

            assertEquals(
                AuthState.Error(Res.string.auth_error_sign_in_expired.toDisplayString()),
                manager.authState.value,
            )
            assertTrue(client.authorizeCalls.isEmpty())
        } finally {
            manager.close()
        }
    }

    @Test
    fun `an access token never goes to another server than the one it was started on`() = runTest {
        val client = signInClient(directAwaitingAuth())
        val settings = settingsWithPendingToken(serverId = "server-2")
        settings.autoLoginBlocked = true
        val manager = AuthenticationManager(client, settings)
        try {
            manager.handleOAuthCallbackUrl(TOKEN_CALLBACK)
            runCurrent()

            assertEquals(
                AuthState.Error(Res.string.auth_error_other_server.toDisplayString()),
                manager.authState.value,
            )
            assertTrue(client.authorizeCalls.isEmpty())
            assertTrue(settings.autoLoginBlocked, "A refused sign-in keeps the logout block")
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a sign-in after a dismissed one completes`() = runTest {
        val client = signInClient(directAwaitingAuth(schemaVersion = 141))
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.oauthHandler = FakeOAuthHandler(reportsCancellation = true)
            repeat(2) { attempt ->
                val url = manager.getOAuthUrl(HA_PROVIDER, OAuthCallback.RETURN_URL).getOrThrow()
                manager.startOAuthFlow(url)
                if (attempt == 0) manager.cancelOAuthFlow(null)
            }
            manager.handleOAuthCallbackUrl(TOKEN_CALLBACK)
            runCurrent()

            assertEquals(listOf("oauth-token" to false), client.authorizeCalls)
        } finally {
            manager.close()
        }
    }

    // --- Why a sign-in was refused ---

    @Test
    fun `a refused sign-in keeps its reason after a restart and a provider load`() = runTest {
        val client = signInClient(SessionState.Disconnected.Initial)
        val settings = SettingsRepository(MapSettings(), MapSettings())
        settings.pendingSignIn = pendingSignIn()
        val manager = AuthenticationManager(client, settings)
        val refused = AuthState.Error(Res.string.auth_error_idp_unreachable.toDisplayString())
        try {
            manager.handleOAuthCallbackUrl(
                "musicassistant://auth/callback?error=idp_unreachable&error_description=Down&state=n.state-1",
            )
            assertEquals(refused, manager.authState.value)

            client.sessionState.value = directAwaitingAuth()
            assertTrue(manager.getProviders().isSuccess)
            assertEquals(refused, manager.authState.value, "The user has not seen the reason yet")

            manager.loginWithToken("typed")
            manager.getProviders()
            assertIs<AuthState.ProvidersLoaded>(manager.authState.value, "A new sign-in clears the reason")
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a refusal of a sign-in this app did not start shows nothing`() = runTest {
        val manager = AuthenticationManager(
            signInClient(directAwaitingAuth()),
            SettingsRepository(MapSettings(), MapSettings()),
        )
        try {
            manager.handleOAuthCallbackUrl(
                "musicassistant://auth/callback?error=x&error_description=Unexpected&state=n.other",
            )

            assertEquals(AuthState.Idle, manager.authState.value)
        } finally {
            manager.close()
        }
    }

    @Test
    fun `the key of the server picks the text of a refused start and a refused exchange`() = runTest {
        val client = signInClient(directAwaitingAuth())
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            manager.getOAuthUrl(EXAMPLE_PROVIDER, OAuthCallback.RETURN_URL)
            client.respond = { refusal("login_no_account") }
            manager.handleOAuthCallbackUrl(CODE_CALLBACK)
            runCurrent()
            assertEquals(
                AuthState.Error(Res.string.auth_error_login_no_account.toDisplayString()),
                manager.authState.value,
            )

            client.respond = { refusal("idp_unreachable") }
            manager.getOAuthUrl(EXAMPLE_PROVIDER, OAuthCallback.RETURN_URL)
            assertEquals(
                AuthState.Error(Res.string.auth_error_idp_unreachable.toDisplayString()),
                manager.authState.value,
            )
        } finally {
            manager.close()
        }
    }

    /** Starts and completes every sign-in, and lists no providers. */
    private fun signInClient(session: SessionState) = StubServiceClient().apply {
        sessionState.value = session
        respond = { request ->
            when (request.command) {
                "auth/authorization_url" -> authorizationUrlAnswer(state = "n.state-1")
                "auth/exchange" -> loginAnswer("exchanged-token")
                "auth/providers" ->
                    Result.success(Answer(buildJsonObject { put("result", JsonArray(emptyList())) }))
                else -> null
            }
        }
    }

    /** Starts a sign-in on [page] and completes it. */
    private fun passkeyClient(session: SessionState, page: String = PASSKEY_PAGE) = signInClient(session).apply {
        val completed = respond
        respond = { request ->
            when (request.command) {
                "auth/authorization_url" -> authorizationUrlAnswer(state = "n.state-1", url = page)
                else -> completed(request)
            }
        }
    }

    private fun refusal(key: String) = Result.success(
        answer(
            buildJsonObject {
                put("success", false)
                put("error", "The reason in English")
                put("translation_key", key)
            },
        ),
    )

    private fun directAwaitingAuth(schemaVersion: Int = 142) =
        awaitingAuth(serverInfo = ServerInfo(serverId = "server-1", schemaVersion = schemaVersion))

    private fun pendingSignIn(serverId: String = "server-1", age: Long = 0) = PendingSignIn(
        state = "n.state-1",
        codeVerifier = "verifier",
        serverId = serverId,
        providerId = "example--1",
        createdAt = currentTimeMillis() - age,
    )

    /** The settings of an app that waits for a callback with an access token. */
    private fun settingsWithPendingToken(serverId: String = "server-1", age: Long = 0) =
        SettingsRepository(MapSettings(), MapSettings()).apply {
            pendingSignIn = PendingSignIn(serverId, HA_PROVIDER.id, currentTimeMillis() - age)
        }

    // --- Login errors and unusable providers ---

    @Test
    fun `a tap on a sign-in method shows progress while the server prepares the sign-in`() = runTest {
        val client = StubServiceClient()
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            val job = launch { manager.getOAuthUrl(HA_PROVIDER, OAuthCallback.RETURN_URL) }
            runCurrent() // suspends inside serviceClient.sendRequest

            assertEquals(
                AuthState.Loading,
                manager.authState.value,
                "The buttons stay enabled until the state is Loading, so a second tap would start a second sign-in",
            )
            job.cancel()
        } finally {
            manager.close()
        }
    }

    @Test
    fun `a refused OAuth start shows the server error`() = runTest {
        val client = StubServiceClient()
        client.respond = {
            Result.success(
                answer(
                    buildJsonObject {
                        put("authorization_url", JsonNull)
                        put("error", "Provider does not support OAuth or does not exist")
                    },
                ),
            )
        }
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            val result = manager.getOAuthUrl(HA_PROVIDER, OAuthCallback.RETURN_URL)

            assertTrue(result.isFailure)
            assertEquals(
                AuthState.Error("Provider does not support OAuth or does not exist"),
                manager.authState.value,
                "The tap must not end silently: the browser never opens",
            )
        } finally {
            manager.close()
        }
    }

    @Test
    fun `over Remote Access a redirect provider shows only when the browser can come back`() = runTest {
        val remote210 = remoteAwaitingAuth(schemaVersion = SERVER_2_11_SCHEMA - 1)
        assertEquals(
            listOf("builtin"),
            loadedProviderIds(remote210, supportsRemoteApp = true),
            "No External URL and no return to the app: the callback is an internal address",
        )
        assertEquals(
            listOf("builtin", "homeassistant"),
            loadedProviderIds(
                remote210.copy(
                    connectionData = remote210.connectionData.copy(
                        serverInfo = ServerInfo(
                            serverId = "server-1",
                            schemaVersion = SERVER_2_11_SCHEMA - 1,
                            externalUrl = "https://ma.example",
                        ),
                    ),
                ),
                supportsRemoteApp = false,
            ),
            "The server callback goes to the External URL, which only Home Assistant uses",
        )
        assertEquals(
            listOf("builtin", "homeassistant", "example--1"),
            loadedProviderIds(remoteAwaitingAuth(), supportsRemoteApp = true),
            "The sign-in returns to the app",
        )
        assertEquals(
            listOf("builtin"),
            loadedProviderIds(remoteAwaitingAuth(), supportsRemoteApp = false),
        )
        assertEquals(
            listOf("builtin", "homeassistant", "example--1"),
            loadedProviderIds(awaitingAuth(), supportsRemoteApp = false),
            "A direct session reaches the server callback itself",
        )
    }

    private suspend fun loadedProviderIds(session: SessionState, supportsRemoteApp: Boolean): List<String> {
        val client = StubServiceClient()
        client.sessionState.value = session
        client.respond = {
            Result.success(
                Answer(
                    buildJsonObject {
                        put(
                            "result",
                            JsonArray(
                                listOf(
                                    buildJsonObject {
                                        put("provider_id", "builtin")
                                        put("provider_type", "builtin")
                                        put("requires_redirect", false)
                                    },
                                    buildJsonObject {
                                        put("provider_id", "homeassistant")
                                        put("provider_type", "homeassistant")
                                        put("requires_redirect", true)
                                        put("supports_remote_app", supportsRemoteApp)
                                    },
                                    buildJsonObject {
                                        put("provider_id", "example--1")
                                        put("provider_type", "oidc")
                                        put("name", "Example ID")
                                        put("requires_redirect", true)
                                        put("supports_remote_app", supportsRemoteApp)
                                    },
                                ),
                            ),
                        )
                    },
                ),
            )
        }
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        return try {
            manager.getProviders().getOrThrow().map { it.id }
        } finally {
            manager.close()
        }
    }

    // --- Sign-in policy ---

    @Test
    fun `the server schema picks the command that loads the sign-in methods`() = runTest {
        val client = StubServiceClient()
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        try {
            listOf(144 to "auth/providers", 145 to "auth/signin_methods").forEach { (schema, command) ->
                client.requests.clear()
                client.sessionState.value = directAwaitingAuth(schemaVersion = schema)
                val job = launch { manager.getProviders() }
                runCurrent() // suspends inside serviceClient.sendRequest

                assertEquals(listOf(command), client.requests.map { it.command }, "Schema $schema")
                job.cancel()
            }
        } finally {
            manager.close()
        }
    }

    @Test
    fun `both answers of the server give the same sign-in methods`() = runTest {
        val expected = listOf(
            AuthProvider("builtin", "builtin", requiresRedirect = false),
            AuthProvider("example--1", "oidc", requiresRedirect = true, supportsRemoteApp = true, name = "Example ID"),
        )
        val passwordForm = buildJsonObject {
            put("provider_id", "builtin")
            put("provider_type", "builtin")
            put("requires_redirect", false)
        }
        val method = buildJsonObject {
            put("provider_id", "example--1")
            put("provider_type", "oidc")
            put("name", "Example ID")
            put("icon", "openid")
            put("requires_redirect", true)
            put("supports_remote_app", true)
        }

        assertEquals(
            expected,
            loadedProviders(directAwaitingAuth(schemaVersion = 144), JsonArray(listOf(passwordForm, method))),
        )
        assertEquals(
            expected,
            loadedProviders(directAwaitingAuth(schemaVersion = 145), signInOptions(true, signInMethod("example--1"))),
        )
    }

    @Test
    fun `an unavailable sign-in method does not show`() = runTest {
        val options = signInOptions(true, signInMethod("example--1", available = false), signInMethod("example--2"))

        assertEquals(
            listOf("builtin", "example--2"),
            loadedProviders(directAwaitingAuth(schemaVersion = 145), options).map { it.id },
        )
    }

    @Test
    fun `the password form hides when passwords are off and a method has a button`() = runTest {
        val options = signInOptions(false, signInMethod("homeassistant"), signInMethod("example--1"))

        listOf(directAwaitingAuth(schemaVersion = 145), remoteAwaitingAuth(schemaVersion = 145)).forEach {
            assertEquals(listOf("homeassistant", "example--1"), loadedProviders(it, options).map { it.id })
        }
    }

    @Test
    fun `the password form stays when passwords are off and no method has a button`() = runTest {
        val direct = directAwaitingAuth(schemaVersion = 145)
        assertEquals(
            listOf("builtin"),
            loadedProviders(direct, signInOptions(false)).map { it.id },
            "The server has no method",
        )
        assertEquals(
            listOf("builtin"),
            loadedProviders(direct, signInOptions(false, signInMethod("example--1", available = false))).map { it.id },
            "The only method is not available",
        )
        assertEquals(
            listOf("builtin", "example--1"),
            loadedProviders(direct, signInOptions(false, signInMethod("example--1", requiresRedirect = false)))
                .map { it.id },
            "The app has no button for a method without a redirect",
        )
        assertEquals(
            listOf("builtin"),
            loadedProviders(
                remoteAwaitingAuth(schemaVersion = 145),
                signInOptions(false, signInMethod("example--1", supportsRemoteApp = false)),
            ).map { it.id },
            "The browser cannot come back over Remote Access",
        )
    }

    @Test
    fun `one method with a button is enough to hide the password form`() = runTest {
        val direct = directAwaitingAuth(schemaVersion = 145)
        val oneReturnsToTheApp = signInOptions(
            false,
            signInMethod("example--1", supportsRemoteApp = false),
            signInMethod("example--2"),
        )
        val loaded = listOf(
            loadedProviders(direct, signInOptions(false, signInMethod("homeassistant"))),
            loadedProviders(direct, signInOptions(false, signInMethod("example--1"))),
            loadedProviders(remoteAwaitingAuth(schemaVersion = 145), oneReturnsToTheApp),
        )

        assertEquals(
            listOf(listOf("homeassistant"), listOf("example--1"), listOf("example--2")),
            loaded.map { providers -> providers.map { it.id } },
        )
        assertTrue(loaded.all { it.hidesPasswordForm() }, "The panel offers the way to the form")
    }

    @Test
    fun `the app opens no sign-in method by itself`() = runTest {
        val client = StubServiceClient()
        client.sessionState.value = directAwaitingAuth(schemaVersion = 145)
        client.respond = { request ->
            when (request.command) {
                "auth/signin_methods" -> Result.success(
                    answer(signInOptions(false, signInMethod("example--1"), autoLaunch = "example--1")),
                )
                "auth/authorization_url" -> authorizationUrlAnswer(state = "n.state-1")
                else -> null
            }
        }
        val handler = FakeOAuthHandler(reportsCancellation = true)
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        manager.oauthHandler = handler
        try {
            val viewModel = AuthenticationViewModel(manager, client.sessionState)
            runCurrent()

            assertEquals(listOf("example--1"), viewModel.providers.value.map { it.id })
            assertEquals(listOf("auth/signin_methods"), client.requests.map { it.command })
            assertTrue(handler.openedUrls.isEmpty(), "Nobody tapped a button")

            viewModel.login(viewModel.providers.value.single())
            runCurrent()

            assertEquals(listOf("https://ha.example/auth/authorize"), handler.openedUrls)
        } finally {
            manager.close()
        }
    }

    private fun signInMethod(
        id: String,
        available: Boolean = true,
        requiresRedirect: Boolean = true,
        supportsRemoteApp: Boolean = true,
    ) = buildJsonObject {
        put("provider_id", id)
        put("provider_type", if (id == "homeassistant") id else "oidc")
        put("name", "Example ID")
        put("icon", "openid")
        put("requires_redirect", requiresRedirect)
        put("available", available)
        put("unavailable_reason", if (available) null else "idp_unreachable")
        put("supports_remote_app", supportsRemoteApp)
    }

    /** The passkey method as the server lists it over Remote Access. */
    private fun passkeyMethod(available: Boolean = true, requiresRedirect: Boolean = false) = buildJsonObject {
        put("provider_id", "passkey")
        put("provider_type", "passkey")
        put("name", "Passkey")
        put("requires_redirect", requiresRedirect)
        put("available", available)
        put("supports_remote_app", false)
    }

    private fun signInOptions(
        passwordEnabled: Boolean,
        vararg methods: JsonObject,
        autoLaunch: String? = null,
    ) = buildJsonObject {
        put("methods", JsonArray(methods.toList()))
        put("password_enabled", passwordEnabled)
        put("auto_launch_provider_id", autoLaunch)
    }

    private suspend fun loadedProviders(session: SessionState, result: JsonElement): List<AuthProvider> {
        val client = StubServiceClient()
        client.sessionState.value = session
        client.respond = { Result.success(Answer(buildJsonObject { put("result", result) })) }
        val manager = AuthenticationManager(client, SettingsRepository(MapSettings(), MapSettings()))
        return try {
            manager.getProviders().getOrThrow()
        } finally {
            manager.close()
        }
    }

    @Test
    fun `the PKCE challenge matches the RFC 7636 example`() = runTest {
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            Pkce.challengeOf("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
        val pkce = Pkce.create()
        assertEquals(43, pkce.verifier.length, "The server accepts 43 to 128 characters")
        assertEquals(Pkce.challengeOf(pkce.verifier), pkce.challenge)
    }

    private fun remoteAwaitingAuth(schemaVersion: Int = SERVER_2_11_SCHEMA) = SessionState.Connected.WebRTC(
        remoteId = REMOTE_ID,
        connectionData = ConnectionData(
            serverInfo = ServerInfo(serverId = "server-1", schemaVersion = schemaVersion),
        ),
    )

    private fun JsonObject.string(key: String) = get(key)?.jsonPrimitive?.contentOrNull

    private fun answer(result: JsonObject) = Answer(buildJsonObject { put("result", result) })

    private fun authorizationUrlAnswer(
        state: String,
        url: String = "https://ha.example/auth/authorize",
    ) = Result.success(
        answer(
            buildJsonObject {
                put("authorization_url", url)
                put("state", state)
            },
        ),
    )

    private fun loginAnswer(token: String) = Result.success(
        answer(
            buildJsonObject {
                put("success", true)
                put("access_token", token)
                put("user", buildJsonObject { put("username", "daveb") })
            },
        ),
    )

    private fun awaitingAuth(
        authProcessState: AuthProcessState = AuthProcessState.NotStarted,
        serverInfo: ServerInfo = SERVER_INFO,
    ) = SessionState.Connected.Direct(
        connectionInfo = CONNECTION,
        connectionData = ConnectionData(
            serverInfo = serverInfo,
            authProcessState = authProcessState,
        ),
    )

    private fun authenticated(token: String, user: User = USER) = SessionState.Connected.Direct(
        connectionInfo = CONNECTION,
        connectionData = ConnectionData(
            serverInfo = SERVER_INFO,
            user = user,
            token = token,
        ),
    )

    private companion object {
        val CONNECTION = ConnectionInfo(host = "ma.local", port = 8095, isTls = false)
        val SERVER_INFO = ServerInfo(serverId = "server-1")
        val USER = User(username = "daveb")
        val REMOTE_ID = RemoteId("PGSVXKGZJCFA6MOH4UPBH5Q9HY")
        val OTHER_REMOTE_ID = RemoteId("ABCDEFGHJKLMNPQRSTUVWXYZ23")
        val PASSKEY_PAGE = "https://app.music-assistant.io/auth/passkey/#state=n.state-1&remote_id=${REMOTE_ID.rawId}"
        val PASSKEY_CALLBACK =
            "musicassistant://auth/callback?code=a.b.c.d.e&state=n.state-1&remote_id=${REMOTE_ID.rawId}"
        val SIGN_IN_FAILED = AuthState.Error(Res.string.auth_error_sign_in_failed.toDisplayString())
        const val CODE_CALLBACK = "musicassistant://auth/callback?code=one-time-code&state=n.state-1"
        const val TOKEN_CALLBACK = "musicassistant://auth/callback?code=oauth-token"
        val EXAMPLE_PROVIDER = AuthProvider(
            id = "example--1",
            type = "oidc",
            requiresRedirect = true,
            name = "Example ID",
        )
        val PASSKEY_PROVIDER = AuthProvider(
            id = "passkey",
            type = "passkey",
            requiresRedirect = true,
            name = "Passkey",
        )
        val HA_PROVIDER = AuthProvider(
            id = "homeassistant",
            type = "homeassistant",
            requiresRedirect = true,
            supportsRemoteApp = true,
        )
    }
}

/**
 * Minimal [ServiceClient] for manager tests. [sendRequest] parks via
 * [awaitCancellation], unless [respond] answers, so a caller can be cancelled
 * mid-request; the session stays Disconnected unless a test sets it.
 */
private class StubServiceClient : ServiceClient {
    override val sessionState = MutableStateFlow<SessionState>(SessionState.Disconnected.Initial)
    override val isReadyForCommands = MutableStateFlow(false)
    override val externalConsumerActive = MutableStateFlow(false)
    override val webRTCHttpProxy: WebRTCHttpProxy? = null
    override val events: Flow<Event<out Any>> = emptyFlow()
    override val webrtcSendspinChannel: DataChannelWrapper? = null
    val foregroundEventsFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val foregroundEvents: Flow<Unit> = foregroundEventsFlow

    val requests = mutableListOf<Request>()

    /** Answers a request, or null to park it until cancelled. */
    var respond: (Request) -> Result<Answer>? = { null }

    override suspend fun sendRequest(request: Request): Result<Answer> {
        requests += request
        return respond(request) ?: awaitCancellation()
    }
    override suspend fun login(username: String, password: String): Unit = awaitCancellation()
    val authorizeCalls = mutableListOf<Pair<String, Boolean>>()

    override suspend fun authorize(token: String, isAutoLogin: Boolean) {
        authorizeCalls += token to isAutoLogin
    }
    override fun logout() = Unit
    override fun resolveImageUrl(
        path: String,
        provider: String,
        isRemotelyAccessible: Boolean,
        proxyId: String?,
    ): String? = null
    override fun rebaseServerImageUrl(rawUrl: String): String? = null
    override fun forceWebRTCReconnect() = Unit
    override fun onAppForeground() = Unit
    override fun onAppBackground() = Unit
    override fun disconnectByUser() = Unit

    /** The address or the Remote ID of each connect. */
    val connects = mutableListOf<Any>()
    override fun connect(connection: ConnectionInfo) {
        connects += connection
    }
    override fun connectWebRTC(remoteId: RemoteId) {
        connects += remoteId
    }
    override fun onExternalConsumerActive() = Unit
    override fun requestCommandRecovery() = Unit
    override fun onPlaybackActive() = Unit
    override fun onExternalConsumerInactive() = Unit
    override fun onPlaybackInactive() = Unit
    val forceDisconnectCalls = mutableListOf<Exception>()

    override fun forceDisconnect(reason: Exception) {
        forceDisconnectCalls += reason
    }
    override fun noServer() = Unit
}

/** Records presentation without doing any. */
private class FakeOAuthHandler(override val reportsCancellation: Boolean) : OAuthHandler {
    val openedUrls = mutableListOf<String>()
    val sharedBrowserSessions = mutableListOf<Boolean>()
    override fun openOAuthUrl(url: String, sharesBrowserSession: Boolean) {
        openedUrls += url
        sharedBrowserSessions += sharesBrowserSession
    }
}
