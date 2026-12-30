package io.music_assistant.client.widget

import io.music_assistant.client.utils.SessionState
import org.junit.Test
import kotlin.test.assertEquals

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
