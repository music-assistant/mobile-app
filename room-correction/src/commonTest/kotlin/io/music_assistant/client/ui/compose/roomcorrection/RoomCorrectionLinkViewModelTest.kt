package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.data.model.server.ROOM_CORRECTION_MIN_SCHEMA
import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.data.model.server.User
import io.music_assistant.client.data.roomcorrection.FakeRoomCorrectionClient
import io.music_assistant.client.data.roomcorrection.RoomCorrectionLink
import io.music_assistant.client.data.roomcorrection.RoomCorrectionPlayer
import io.music_assistant.client.utils.ConnectionData
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.webrtc.model.RemoteId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RoomCorrectionLinkViewModelTest {
    private val client = FakeRoomCorrectionClient(
        mutableMapOf(
            APICommands.AUTH_SCOPES to """{"admin": ["*"], "guest": ["library.read"]}""",
            APICommands.ROOM_CORRECTION_SESSION_GET to session("level", connected = false),
        ),
    ).apply { sessionState.value = signedIn("admin") }
    private val players = MutableStateFlow<List<RoomCorrectionPlayer>?>(null)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(link: RoomCorrectionLink): RoomCorrectionLinkViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        return RoomCorrectionLinkViewModel(link, client, players)
    }

    @Test
    fun `a slow player list keeps loading and says so instead of refusing`() = runTest {
        val viewModel = viewModel(RoomCorrectionLink.Player("living"))
        advanceTimeBy(60_000)

        assertTrue(viewModel.state.value.slow)
        assertNull(viewModel.state.value.error)

        players.value = listOf(player("living", "Living room"))
        runCurrent()

        val target = viewModel.state.value.target
        assertEquals("Living room", target?.playerName)
        assertEquals(RoomCorrectionLink.Player("living"), target?.opening)
        assertFalse(viewModel.state.value.slow)
    }

    @Test
    fun `a hidden player or one on another server is refused with its own error`() = runTest {
        players.value = listOf(player("kitchen", "Kitchen"))
        val viewModel = viewModel(RoomCorrectionLink.Player("living"))
        advanceTimeBy(5_000)

        assertEquals(RoomCorrectionLinkViewModel.PLAYER_NOT_LISTED_ERROR, viewModel.state.value.error?.code)
        assertNull(viewModel.state.value.target)
    }

    @Test
    fun `a measurement of a hidden player is refused like a link to the player`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] = session("level", connected = false)
        players.value = listOf(player("kitchen", "Kitchen"))
        val viewModel = viewModel(RoomCorrectionLink.Session("s1"))
        advanceTimeBy(5_000)

        assertEquals(RoomCorrectionLinkViewModel.PLAYER_NOT_LISTED_ERROR, viewModel.state.value.error?.code)
        assertNull(viewModel.state.value.target)
    }

    @Test
    fun `a player added while the app was in the background is found once the list is read again`() = runTest {
        players.value = listOf(player("kitchen", "Kitchen"))
        val viewModel = viewModel(RoomCorrectionLink.Player("living"))
        advanceTimeBy(1_000)
        assertNull(viewModel.state.value.error)

        players.value = listOf(player("kitchen", "Kitchen"), player("living", "Living room"))
        runCurrent()

        assertEquals("Living room", viewModel.state.value.target?.playerName)
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun `a measurement of a player added while the app was in the background is found too`() = runTest {
        players.value = listOf(player("kitchen", "Kitchen"))
        val viewModel = viewModel(RoomCorrectionLink.Session("s1"))
        advanceTimeBy(1_000)

        players.value = listOf(player("kitchen", "Kitchen"), player("living", "Living room"))
        runCurrent()

        assertEquals(RoomCorrectionLink.Session("s1"), viewModel.state.value.target?.opening)
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun `an account that may not change player settings is refused before anything loads`() = runTest {
        client.sessionState.value = signedIn("guest")
        players.value = listOf(player("living", "Living room"))
        val viewModel = viewModel(RoomCorrectionLink.Session("s1"))
        runCurrent()

        assertEquals(RoomCorrectionLinkViewModel.NO_PERMISSION_ERROR, viewModel.state.value.error?.code)
        assertTrue(client.sent.none { it.command == APICommands.ROOM_CORRECTION_SESSION_GET })
    }

    @Test
    fun `a running measurement asks to join and warns when another microphone records it`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] = session("level", connected = true)
        players.value = listOf(player("living", "Living room"))
        val viewModel = viewModel(RoomCorrectionLink.Session("s1"))
        runCurrent()

        val target = viewModel.state.value.target
        assertEquals(RoomCorrectionLink.Session("s1"), target?.opening)
        assertEquals("living", target?.playerId)
        assertTrue(target?.takingOver == true)
    }

    @Test
    fun `a result opens the player's page without joining it`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] = session("result", connected = false)
        players.value = listOf(player("living", "Living room"))
        val viewModel = viewModel(RoomCorrectionLink.Session("s1"))
        runCurrent()

        val target = viewModel.state.value.target
        assertEquals("living", target?.playerId)
        assertNull(target?.opening)
    }

    @Test
    fun `a remote connection is refused`() = runTest {
        val direct = client.sessionState.value as SessionState.Connected.Direct
        client.sessionState.value = SessionState.Connected.WebRTC(REMOTE, direct.connectionData)
        val viewModel = viewModel(RoomCorrectionLink.Session("s1"))
        runCurrent()

        assertEquals(RoomCorrectionLinkViewModel.REMOTE_ERROR, viewModel.state.value.error?.code)
    }

    private fun signedIn(role: String): SessionState = SessionState.Connected.Direct(
        ConnectionInfo("ma.local", 8095, false),
        ConnectionData(
            ServerInfo(serverId = "server", schemaVersion = ROOM_CORRECTION_MIN_SCHEMA),
            User(username = "test", role = role),
            token = "token-1",
        ),
    )

    private fun session(state: String, connected: Boolean) =
        """{"session_id": "s1", "player_id": "living", "state": "$state", "capture": {"connected": $connected}}"""

    private fun player(id: String, name: String) = RoomCorrectionPlayer(id, name)

    private companion object {
        val REMOTE = RemoteId("PGSVXKGZJCFA6MOH4UPBH5Q9HY")
    }
}
