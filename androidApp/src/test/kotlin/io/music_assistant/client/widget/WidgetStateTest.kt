package io.music_assistant.client.widget

import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.PlayerDataFixtures
import io.music_assistant.client.data.model.client.PlayerMedia
import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.data.model.server.User
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.utils.ConnectionData
import io.music_assistant.client.utils.SessionState
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WidgetStateTest {
    private val playing = WidgetTrack("Bathroom", "Title", "Artist", "http://server/cover", isPlaying = true)

    @Test
    fun `connected shows the current track`() {
        assertEquals(WidgetState.Connected(playing, canSwitch = false), widgetState(WidgetLink.UP, playing, null))
    }

    @Test
    fun `connected with no current track does not show the last one`() {
        assertEquals(WidgetState.NothingPlaying, widgetState(WidgetLink.UP, null, playing))
    }

    @Test
    fun `disconnected shows the last track as not playing`() {
        assertEquals(
            WidgetState.Disconnected(playing.copy(isPlaying = false), connecting = false),
            widgetState(WidgetLink.DOWN, null, playing),
        )
    }

    @Test
    fun `disconnected with nothing saved asks to open the app`() {
        assertEquals(WidgetState.NotSetUp, widgetState(WidgetLink.DOWN, playing, null))
    }

    @Test
    fun `signed out never shows a track`() {
        assertEquals(WidgetState.NotSetUp, widgetState(WidgetLink.SIGNED_OUT, playing, playing))
    }

    @Test
    fun `a player with no media gives no track and the widget shows nothing playing`() {
        val phone = PlayerDataFixtures.playerData(name = "Phone")
        assertNull(phone.player.currentMedia)

        val track = phone.toWidgetTrack()

        assertNull(track)
        assertEquals(WidgetState.NothingPlaying, widgetState(WidgetLink.UP, track, playing))
    }

    @Test
    fun `a player with media gives its track`() {
        val media = PlayerMedia(
            title = "Title",
            artist = "Artist",
            album = null,
            imageUrl = "http://server/cover",
            duration = 180.0,
            queueId = "queue",
            queueItemId = "item",
            mediaType = MediaType.TRACK,
            uri = null,
        )
        val data = PlayerDataFixtures.playerData(name = "Bathroom")

        val track = data.copy(player = data.player.copy(currentMedia = media, isPlaying = true)).toWidgetTrack()

        assertEquals(playing.copy(isLongForm = false), track)
    }

    private fun connected(serverId: String) = SessionState.Connected.Direct(
        ConnectionInfo("localhost", 8095, false),
        ConnectionData(serverInfo = ServerInfo(serverId, schemaVersion = 122), user = User(userId = "u"), token = "t"),
    )

    @Test
    fun `the players of the old server do not count while the new server loads`() {
        val old = listOf("kitchen")

        assertTrue(playersLoaded(DataState.Data(old), old))
        assertFalse(playersLoaded(DataState.Loading<List<String>>(), old))
        assertFalse(playersLoaded(DataState.NoData<List<String>>(), old))
        assertFalse(playersLoaded(DataState.Data(emptyList<String>()), emptyList<String>()))
    }

    @Test
    fun `after a server switch the old track is neither shown as connected nor saved for the new server`() {
        val old = listOf("kitchen")
        val new = listOf("office")
        assertEquals(WidgetLink.UP, widgetLink(connected("a"), playersLoaded(DataState.Data(old), old)))

        // The new server has authenticated, and the lists still hold the old players.
        val link = widgetLink(connected("b"), playersLoaded(DataState.NoData<List<String>>(), old))
        assertEquals(WidgetLink.DOWN, link)
        assertTrue(mustClearSaved(link, serverId = "b", savedServerId = "a"))
        assertEquals(WidgetState.NotSetUp, widgetState(link, current = playing, lastShown = null))

        assertEquals(WidgetLink.UP, widgetLink(connected("b"), playersLoaded(DataState.Data(new), new)))
    }

    @Test
    fun `no server counts as signed out`() {
        assertEquals(
            WidgetLink.SIGNED_OUT,
            widgetLink(SessionState.Disconnected.NoServerData, playersLoaded = true),
        )
    }

    @Test
    fun `a dropped session is down`() {
        listOf(
            SessionState.Connecting,
            SessionState.Disconnected.Backgrounded,
            SessionState.Disconnected.Error(null),
        ).forEach {
            assertEquals(WidgetLink.DOWN, widgetLink(it, playersLoaded = true))
        }
    }
}
