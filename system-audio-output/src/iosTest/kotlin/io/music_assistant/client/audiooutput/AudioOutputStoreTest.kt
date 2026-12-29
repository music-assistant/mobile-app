package io.music_assistant.client.audiooutput

import com.russhwolf.settings.MapSettings
import io.music_assistant.sendspin.api.WireVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AudioOutputStoreTest {
    private val store = AudioOutputStore(MapSettings())

    @Test
    fun theMenuStaysAfterTheServerIsGone() {
        store.server = server("one")
        store.menu = MENU
        store.server = null
        // The extension needs it to take these players out of the menu.
        assertEquals(MENU, store.menu)
    }

    @Test
    fun theLastPlayersAreKnownForTheirServerOnly() {
        store.menu = MENU
        assertEquals(MENU.players, store.playersOf(server("one")))
        assertEquals(emptyList(), store.playersOf(server("two")))
    }

    @Test
    fun aMenuOfAnotherFormatIsNoMenu() {
        val settings = MapSettings("menu" to "[]")
        assertNull(AudioOutputStore(settings).menu)
    }

    private fun server(id: String) = AudioOutputServer(
        serverId = id,
        host = "192.168.1.10",
        port = 8095,
        webUrl = "http://192.168.1.10:8095",
        wsUrl = "ws://192.168.1.10:8095",
        token = "token",
        wire = WireVersion.SPEC_1_0_RC2,
        ownPlayerId = null,
        deviceName = "Phone",
        appVersion = "1.1.0",
    )

    private companion object {
        val MENU = OutputMenu("one", "192.168.1.10", 8095, listOf(OutputPlayer(id = "kitchen", name = "Kitchen")))
    }
}
