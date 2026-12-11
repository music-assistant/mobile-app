package io.music_assistant.client.connection

import com.russhwolf.settings.MapSettings
import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.auth.AuthenticationManager
import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.data.model.server.StubServiceClient
import io.music_assistant.client.data.model.server.User
import io.music_assistant.client.settings.ConnectionHistoryEntry
import io.music_assistant.client.settings.ConnectionType
import io.music_assistant.client.settings.KnownUser
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.utils.AuthProcessState
import io.music_assistant.client.utils.ConnectionData
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ServerSwitcherTest {
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class Fixture(scope: TestScope) {
        val client = FakeClient()
        val settings = SettingsRepository(MapSettings(), MapSettings())
        val auth = AuthenticationManager(client, settings)
        val switcher = ServerSwitcher(client, settings, auth, scope.backgroundScope)

        fun close() = auth.close()
    }

    @Test
    fun `a switch ends the session first and connects the route`() = runTest {
        val f = Fixture(this)
        try {
            f.client.sessionState.value = signedIn(OLD, "old-user")
            f.settings.rememberUser(NEW.serverId, KnownUser("u", lastUsedAt = 1))
            f.settings.setToken(NEW.serverId, "u", "tok")

            f.switcher.switchTo(ROUTE, "u")
            runCurrent()

            assertEquals(1, f.client.disconnects, "The session machine ignores a connect while connected")
            assertEquals(listOf(ROUTE.connectionInfo), f.client.connects)
            assertEquals(ROUTE.connectionInfo, f.settings.connectionInfo.value, "The form shows the route")
            assertEquals(listOf("tok" to true), f.client.authorizeCalls, "The saved sign-in of the user runs")
            assertEquals(ROUTE.displayAddress, f.switcher.switching.value, "The sign-in is still in flight")

            f.client.sessionState.value = signedIn(NEW, "u")
            runCurrent()
            assertNull(f.switcher.switching.value)
        } finally {
            f.close()
        }
    }

    @Test
    fun `a switch to a server without a saved sign-in ends on the login form`() = runTest {
        val f = Fixture(this)
        try {
            f.switcher.switchTo(ROUTE, null)
            runCurrent()

            assertEquals(0, f.client.disconnects, "A disconnected session needs no disconnect")
            assertEquals(listOf(ROUTE.connectionInfo), f.client.connects)
            assertNull(f.switcher.switching.value, "The login form is the end of the switch")
        } finally {
            f.close()
        }
    }

    @Test
    fun `a switch after a logout runs the saved sign-in again`() = runTest {
        val f = Fixture(this)
        try {
            f.client.sessionState.value = signedIn(NEW, "u")
            runCurrent()
            f.auth.logout()
            f.client.sessionState.value = SessionState.Disconnected.ByUser
            runCurrent()

            f.switcher.switchTo(ROUTE, "u")
            runCurrent()

            assertEquals(1, f.client.authorizeCalls.size, "The logout block does not stop a chosen sign-in")
        } finally {
            f.close()
        }
    }

    @Test
    fun `a route switch after a logout keeps the login form`() = runTest {
        val f = Fixture(this)
        try {
            f.settings.rememberUser(NEW.serverId, KnownUser("u", lastUsedAt = 1))
            f.settings.setToken(NEW.serverId, "u", "tok")
            f.client.sessionState.value = signedIn(NEW, "u")
            runCurrent()
            f.auth.logout()

            f.switcher.switchRoute(ROUTE)
            runCurrent()

            assertEquals(listOf(ROUTE.connectionInfo), f.client.connects)
            assertEquals(emptyList(), f.client.authorizeCalls, "The logout block stays")
            assertNull(f.switcher.switching.value, "The login form is the end of the switch")
        } finally {
            f.close()
        }
    }

    @Test
    fun `a user without a token gets the login form and not the sign-in of another user`() = runTest {
        val f = Fixture(this)
        try {
            f.settings.rememberUser(NEW.serverId, KnownUser("with-token", lastUsedAt = 2))
            f.settings.setToken(NEW.serverId, "with-token", "tok")
            f.settings.rememberUser(NEW.serverId, KnownUser("no-token", lastUsedAt = 1))

            f.switcher.switchTo(ROUTE, "no-token")
            runCurrent()

            assertEquals(listOf(ROUTE.connectionInfo), f.client.connects)
            assertEquals(emptyList(), f.client.authorizeCalls, "The other user must not be signed in")
            assertNull(f.switcher.switching.value, "The login form is the end of the switch")

            // The block is for that switch only: a later tap on the user with a token signs in.
            f.client.sessionState.value = SessionState.Disconnected.ByUser
            f.switcher.switchTo(ROUTE, "with-token")
            runCurrent()
            assertEquals(listOf("tok" to true), f.client.authorizeCalls)
        } finally {
            f.close()
        }
    }

    @Test
    fun `a failed connection ends the switch`() = runTest {
        val f = Fixture(this)
        try {
            f.client.connectResult = { SessionState.Disconnected.Error(Exception("down")) }

            f.switcher.switchTo(ROUTE, null)
            runCurrent()

            assertNull(f.switcher.switching.value)
        } finally {
            f.close()
        }
    }

    @Test
    fun `cancel ends the switch and the connection`() = runTest {
        val f = Fixture(this)
        try {
            f.settings.rememberUser(NEW.serverId, KnownUser("u", lastUsedAt = 1))
            f.settings.setToken(NEW.serverId, "u", "tok")
            f.switcher.switchTo(ROUTE, "u")
            runCurrent()
            assertEquals(ROUTE.displayAddress, f.switcher.switching.value)

            f.switcher.cancel()
            runCurrent()

            assertNull(f.switcher.switching.value)
            assertEquals(1, f.client.disconnects)
        } finally {
            f.close()
        }
    }

    private fun signedIn(serverInfo: ServerInfo, userId: String) = SessionState.Connected.Direct(
        connectionInfo = ConnectionInfo("old.local", 8095, false),
        connectionData = ConnectionData(serverInfo = serverInfo, user = User(userId, "name"), token = "tok"),
    )

    private class FakeClient : StubServiceClient() {
        override val sessionState = MutableStateFlow<SessionState>(SessionState.Disconnected.Initial)
        override val foregroundEvents: Flow<Unit> = emptyFlow()
        val connects = mutableListOf<ConnectionInfo>()
        val authorizeCalls = mutableListOf<Pair<String, Boolean>>()
        var disconnects = 0

        /** The state that a connect reaches: the server answered, and the sign-in has not started. */
        var connectResult: (ConnectionInfo) -> SessionState = { info ->
            SessionState.Connected.Direct(
                connectionInfo = info,
                connectionData = ConnectionData(serverInfo = NEW, authProcessState = AuthProcessState.NotStarted),
            )
        }

        override fun connect(connection: ConnectionInfo) {
            connects += connection
            sessionState.value = connectResult(connection)
        }

        override fun disconnectByUser() {
            disconnects++
            sessionState.value = SessionState.Disconnected.ByUser
        }

        override suspend fun authorize(token: String, isAutoLogin: Boolean) {
            authorizeCalls += token to isAutoLogin
            sessionState.value = (sessionState.value as SessionState.Connected)
                .update(authProcessState = AuthProcessState.InProgress)
        }

        override fun logout() = Unit
    }

    private companion object {
        val OLD = ServerInfo(serverId = "old")
        val NEW = ServerInfo(serverId = "new")
        val ROUTE = ConnectionHistoryEntry(
            type = ConnectionType.DIRECT,
            host = "nas.local",
            port = 8095,
            isTls = false,
            serverId = "new",
        )
    }
}
