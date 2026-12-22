package io.music_assistant.client.audiooutput

import io.music_assistant.sendspin.api.AudioStatus
import io.music_assistant.sendspin.api.CapturedAudio
import io.music_assistant.sendspin.api.ClockQuality
import io.music_assistant.sendspin.api.Endpoint
import io.music_assistant.sendspin.api.LocalPlayerConfig
import io.music_assistant.sendspin.api.PlayerEvent
import io.music_assistant.sendspin.api.PlayerState
import io.music_assistant.sendspin.api.SendspinPlayer
import io.music_assistant.sendspin.api.SourceStatus
import io.music_assistant.sendspin.api.WireVersion
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class AudioOutputSourceTest {
    private class FakeClient(
        val config: StateFlow<LocalPlayerConfig?>,
        val approvePairing: suspend (String) -> Unit,
    ) : SendspinPlayer {
        override val state = MutableStateFlow<PlayerState>(PlayerState.Connecting(0))
        override val events = emptyFlow<PlayerEvent>()
        override fun hold(held: Boolean) = Unit
        override fun checkConnection() = Unit

        /** The player role of each connection, and null for each goodbye. */
        val connections = mutableListOf<Boolean?>()

        fun connected(source: SourceStatus) {
            state.value = PlayerState.Connected("phone", "MA", ClockQuality.Good, AudioStatus.IDLE, source)
        }
    }

    private lateinit var client: FakeClient
    private val pairings = mutableListOf<String>()
    private val ready = mutableListOf<String>()

    private fun TestScope.start(): AudioOutputSource = AudioOutputSource(
        server = AudioOutputServer(
            serverId = "id", host = "ma", port = 8095, webUrl = "http://ma:8095/x", wsUrl = "ws://ma:8095/x",
            token = "secret", wire = WireVersion.SPEC_1_0_RC2, ownPlayerId = null, deviceName = "Phone", appVersion = "1",
        ),
        pair = { pairings += it },
        scope = backgroundScope,
    ) { config, approve ->
        FakeClient(config, approve).also { fake ->
            client = fake
            backgroundScope.launch {
                config.collect {
                    fake.connections += it?.player
                    fake.state.value = if (it == null) PlayerState.Disabled else PlayerState.Connecting(0)
                }
            }
        }
    }
        .also {
            it.start(ready::add)
            runCurrent()
        }

    @Test
    fun aPairedDeviceOffersTheSourceOnly() = runTest {
        start()
        val endpoint = client.config.value?.endpoint as Endpoint.WebSocket
        assertEquals("ws://ma:8095/x/sendspin", endpoint.url)
        assertEquals("secret", endpoint.authToken)
        client.connected(SourceStatus.Ready)
        runCurrent()
        assertEquals(false, client.config.value?.player)
        assertEquals(listOf("phone"), ready)
        assertEquals(emptyList(), pairings)
    }

    @Test
    fun anUnknownDevicePairsAsAPlayerAndThenDropsThePlayer() = runTest {
        start()
        client.approvePairing("first")
        runCurrent()
        assertEquals(true, client.config.value?.player, "the server pairs a player only")
        assertEquals(emptyList(), pairings)

        client.approvePairing("second")
        assertEquals(listOf("second"), pairings)

        client.connected(SourceStatus.Ready)
        runCurrent()
        assertEquals(false, client.config.value?.player)
        assertEquals(emptyList(), ready, "nothing plays on the connection that ends")
        // Without a goodbye the server takes the player for the source that it knows.
        assertEquals(listOf(false, null, true, null, false), client.connections)

        client.connected(SourceStatus.Ready)
        runCurrent()
        assertEquals(listOf("phone"), ready)
    }

    @Test
    fun aNewConnectionPlaysAgain() = runTest {
        start()
        client.connected(SourceStatus.Ready)
        runCurrent()
        client.connected(SourceStatus.Streaming)
        runCurrent()
        client.state.value = PlayerState.Reconnecting(1, null, AudioStatus.IDLE)
        runCurrent()
        client.connected(SourceStatus.Ready)
        runCurrent()
        assertEquals(listOf("phone", "phone"), ready)
    }

    @Test
    fun aStopByTheServerHoldsUntilTheSoundComesBackAfterASilence() = runTest {
        val source = start()
        fun hear(atSeconds: Double, silent: Boolean = false) {
            source.push(CapturedAudio(ByteArray(6), (atSeconds * 1_000_000).toLong()), silent)
            runCurrent()
        }
        client.connected(SourceStatus.Ready)
        runCurrent()
        client.connected(SourceStatus.Streaming)
        runCurrent()
        hear(1.0)
        client.connected(SourceStatus.Ready)
        runCurrent()
        hear(1.5)
        assertEquals(1, ready.size, "the user plays something else on the player")

        hear(2.0, silent = true)
        hear(70.0, silent = true)
        assertEquals(1, ready.size)
        hear(70.1)
        assertEquals(2, ready.size, "the sound is back")
    }

    @Test
    fun aPauseWithoutAnyAudioIsASilenceToo() = runTest {
        val source = start()
        client.connected(SourceStatus.Ready)
        runCurrent()
        source.push(CapturedAudio(ByteArray(6), 1_000_000), silent = false)
        runCurrent()
        assertEquals(1, ready.size, "the first sound does not play the source twice")
        client.connected(SourceStatus.Streaming)
        runCurrent()
        client.connected(SourceStatus.Ready)
        runCurrent()
        val before = ready.size
        source.push(CapturedAudio(ByteArray(6), 90_000_000), silent = false)
        runCurrent()
        assertEquals(before + 1, ready.size)
    }

    @Test
    fun aStopDisablesTheClient() = runTest {
        val source = start()
        source.stop()
        assertNull(client.config.value)
    }
}
