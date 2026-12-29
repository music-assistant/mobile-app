package io.music_assistant.client.audiooutput

import com.russhwolf.settings.MapSettings
import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.data.model.server.User
import io.music_assistant.client.utils.AuthProcessState
import io.music_assistant.client.utils.ConnectionData
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.webrtc.model.RemoteId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AudioOutputPublisherTest {
    private val session = MutableStateFlow<SessionState>(SessionState.Disconnected.Initial)
    private val options = MutableStateFlow(OPTIONS)
    private val store = AudioOutputStore(MapSettings())

    @Test
    fun aDirectSessionGivesTheServer() = publishing {
        session.value = direct()
        runCurrent()
        val server = assertNotNull(store.server)
        assertEquals("http://192.168.1.10:8095/ma", server.webUrl)
        assertEquals("ws://192.168.1.10:8095/ma", server.wsUrl)
        assertEquals("token-1", server.token)
        assertEquals("phone", server.ownPlayerId)
        assertTrue(server.wire.isSpec)
    }

    @Test
    fun theExtensionHasTheNameOfThePlayerOfTheApp() = publishing {
        session.value = direct()
        runCurrent()
        assertEquals("Phone (AirPlay)", store.server?.deviceName)
        options.value = OPTIONS.copy(ownPlayerName = "Kitchen phone")
        runCurrent()
        assertEquals("Kitchen phone (AirPlay)", store.server?.deviceName)
    }

    @Test
    fun theServerStaysWhileTheAppIsNotConnected() = publishing {
        session.value = direct()
        runCurrent()
        session.value = SessionState.Disconnected.Backgrounded
        runCurrent()
        options.value = OPTIONS.copy(allowsGrouping = true)
        runCurrent()
        assertNotNull(store.server)
    }

    @Test
    fun aStartOfTheAppKeepsTheServerUntilTheSessionIsKnown() = runTest {
        AudioOutputPublisher(session, options, store, backgroundScope)
        session.value = direct()
        runCurrent()
        AudioOutputPublisher(MutableStateFlow(SessionState.Disconnected.Initial), options, store, backgroundScope)
        runCurrent()
        assertNotNull(store.server)
    }

    @Test
    fun aSignOutRemovesTheServer() = publishing {
        session.value = direct()
        runCurrent()
        session.value = SessionState.Connected.Direct(
            CONNECTION,
            ConnectionData(serverInfo = INFO, authProcessState = AuthProcessState.LoggedOut),
        )
        runCurrent()
        assertNull(store.server)
    }

    @Test
    fun aDisconnectByTheUserRemovesTheServerUntilTheNextSession() = publishing {
        session.value = direct()
        runCurrent()
        session.value = SessionState.Disconnected.ByUser
        runCurrent()
        assertNull(store.server)
        session.value = direct()
        runCurrent()
        assertNotNull(store.server)
    }

    @Test
    fun theSwitchRemovesTheServerAlsoWithoutAConnection() = publishing {
        session.value = direct()
        runCurrent()
        session.value = SessionState.Disconnected.Backgrounded
        options.value = OPTIONS.copy(enabled = false)
        runCurrent()
        assertNull(store.server)
    }

    @Test
    fun theSwitchGivesTheServerOfASessionThatIsThere() = publishing {
        options.value = OPTIONS.copy(enabled = false)
        session.value = direct()
        runCurrent()
        assertNull(store.server)
        options.value = OPTIONS
        runCurrent()
        assertNotNull(store.server)
    }

    @Test
    fun aGroupingChangeWhileNotConnectedIsKept() = publishing {
        session.value = direct()
        runCurrent()
        session.value = SessionState.Disconnected.Backgrounded
        runCurrent()
        options.value = OPTIONS.copy(allowsGrouping = true)
        runCurrent()
        assertTrue(store.allowsGrouping)
    }

    @Test
    fun aSessionThatTheExtensionCannotUseGivesNoServer() {
        val webRtc = SessionState.Connected.WebRTC(RemoteId("ABCDEFGHIJKLMNOPQRSTUVWXYZ"), SIGNED_IN)
        assertNull(audioOutputServerOf(webRtc, OPTIONS))
        assertNull(audioOutputServerOf(direct(), OPTIONS.copy(hasClientCertificate = true)))
        val old = SIGNED_IN.copy(serverInfo = INFO.copy(serverVersion = "2.10.0", schemaVersion = 63))
        assertNull(audioOutputServerOf(SessionState.Connected.Direct(CONNECTION, old), OPTIONS))
    }

    private fun publishing(test: suspend TestScope.() -> Unit) = runTest {
        AudioOutputPublisher(session, options, store, backgroundScope)
        runCurrent()
        test()
    }

    private fun direct() = SessionState.Connected.Direct(CONNECTION, SIGNED_IN)

    private companion object {
        val CONNECTION = ConnectionInfo(host = "192.168.1.10", port = 8095, isTls = false, basePath = "ma/")
        val INFO = ServerInfo(serverId = "server-1", serverVersion = "2.11.1", schemaVersion = 122)
        val SIGNED_IN = ConnectionData(serverInfo = INFO, user = User(username = "daveb"), token = "token-1")
        val OPTIONS = AudioOutputOptions(
            enabled = true,
            allowsGrouping = false,
            hasClientCertificate = false,
            ownPlayerId = "phone",
            ownPlayerName = "Phone",
            appVersion = "1.1.0",
        )
    }
}
