package io.music_assistant.client.data.share

import io.music_assistant.client.api.ErrorMessageBus
import io.music_assistant.sendspin.api.AudioCapture
import io.music_assistant.sendspin.api.AudioStatus
import io.music_assistant.sendspin.api.CaptureFormat
import io.music_assistant.sendspin.api.CapturedAudio
import io.music_assistant.sendspin.api.ClockQuality
import io.music_assistant.sendspin.api.Endpoint
import io.music_assistant.sendspin.api.PlayerState
import io.music_assistant.sendspin.api.SourceStatus
import io.music_assistant.sendspin.api.WireVersion
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The capture collector of the router reads a null, and a new share starts before it acts on it. */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
class DeviceAudioRouterCaptureRaceTest {
    private object Capture : AudioCapture {
        override val format = CaptureFormat(sampleRate = 48_000, channels = 2, bitDepth = 16)
        override fun frames(): Flow<CapturedAudio> = emptyFlow()
    }

    private class GatedCapture(val backing: MutableStateFlow<AudioCapture?>) : StateFlow<AudioCapture?> {
        val gate = CompletableDeferred<Unit>()
        override val value get() = backing.value
        override val replayCache get() = backing.replayCache
        override suspend fun collect(collector: FlowCollector<AudioCapture?>): Nothing {
            var first = true
            backing.collect {
                if (first) {
                    first = false
                    gate.await()
                }
                collector.emit(it)
            }
        }
    }

    private class Share : DeviceAudioShare {
        val backing = MutableStateFlow<AudioCapture?>(null)
        override val capture = GatedCapture(backing)
        override val isSupported = true
        override var endedBySystem = false
        override val startFailures = MutableSharedFlow<Unit>()
        override fun stop() {
            backing.value = null
        }
    }

    @Test
    fun `a late null from before the share does not end it`() = runTest {
        val share = Share()
        val player = MutableStateFlow<PlayerState>(
            PlayerState.Connected("device", "Server", ClockQuality.Good, AudioStatus.IDLE, SourceStatus.Streaming),
        )
        val router = DeviceAudioRouter(
            share = share,
            source = DeviceAudioSource(share, MutableStateFlow("sendspin")),
            playerState = player,
            endpoint = MutableStateFlow(Endpoint.WebSocket("ws://server/sendspin", WireVersion.SPEC_1_0)),
            isListed = { true },
            play = {},
            releasePlayer = { _, _ -> },
            errorBus = ErrorMessageBus(),
            scope = backgroundScope,
            describe = { it.key },
        )
        // The collector has the initial null and waits at the gate.
        runCurrent()
        share.backing.value = Capture
        router.route("kitchen")
        share.capture.gate.complete(Unit)
        runCurrent()

        assertEquals(DeviceAudioShareState.Active, router.state.value)
    }
}
