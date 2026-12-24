package io.music_assistant.client.audiooutput

import co.touchlab.kermit.Logger
import io.ktor.client.HttpClient
import io.music_assistant.sendspin.SendspinPlayer
import io.music_assistant.sendspin.api.AudioCapture
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.AudioDecoder
import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.CaptureFormat
import io.music_assistant.sendspin.api.CapturedAudio
import io.music_assistant.sendspin.api.DecoderFactory
import io.music_assistant.sendspin.api.DeviceInfo
import io.music_assistant.sendspin.api.Endpoint
import io.music_assistant.sendspin.api.LocalPlayerConfig
import io.music_assistant.sendspin.api.MonotonicClock
import io.music_assistant.sendspin.api.PlayerState
import io.music_assistant.sendspin.api.SendspinDeps
import io.music_assistant.sendspin.api.SendspinKeyStore
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import io.music_assistant.sendspin.api.SourceConfig
import io.music_assistant.sendspin.api.SourceStatus
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.convert
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.withTimeoutOrNull
import platform.posix.CLOCK_UPTIME_RAW
import platform.posix.clock_gettime_nsec_np
import io.music_assistant.sendspin.api.SendspinPlayer as SendspinPlayerApi

/** The clock of `mach_absolute_time`, which gives the times of the CoreAudio buffers. */
internal object HostClock : MonotonicClock {
    @OptIn(ExperimentalForeignApi::class)
    override fun nowMicros(): Long = (clock_gettime_nsec_np(CLOCK_UPTIME_RAW.convert()) / NANOS_PER_MICRO).toLong()

    private const val NANOS_PER_MICRO = 1_000uL
}

/**
 * The system audio as a Sendspin source.
 *
 * The connection offers the source role only, so the server shows no second player for the phone.
 * But `sendspin/pair_web_player` pairs a player only. So while the server does not know this
 * device, the connection also offers a player that is silent, and the player goes when the server
 * accepts the source. Each of the two changes is a goodbye and a new connection: the server keeps
 * the kind of a client (source or player) over a reconnect, and refuses to pair a source.
 */
internal class AudioOutputSource(
    server: AudioOutputServer,
    private val pair: suspend (pairingToken: String) -> Unit,
    private val scope: CoroutineScope,
    createPlayer: (StateFlow<LocalPlayerConfig?>, suspend (String) -> Unit) -> SendspinPlayerApi,
) {
    private val log = Logger.withTag("AudioOutput.Source")
    private val audio = Channel<CapturedAudio>(QUEUED_BLOCKS, BufferOverflow.DROP_OLDEST)

    private val capture = object : AudioCapture {
        override val format = CaptureFormat(sampleRate = SAMPLE_RATE, channels = 2, bitDepth = BIT_DEPTH)
        override fun frames(): Flow<CapturedAudio> = flow {
            do { // Drop the audio from before the start of the stream.
                val stale = audio.tryReceive().isSuccess
            } while (stale)
            for (block in audio) emit(block)
        }
    }

    private val config = MutableStateFlow<LocalPlayerConfig?>(
        LocalPlayerConfig(
            endpoint = Endpoint.WebSocket("${server.wsUrl}/sendspin", server.wire, authToken = server.token),
            deviceName = server.deviceName,
            codecPreference = listOf(AudioCodec.PCM),
            bufferSeconds = 1,
            userDelayMs = 0,
            source = SourceConfig(capture),
            player = false,
        ),
    )

    private val client = createPlayer(config, ::onPairingToken)
    private var roleChange: Job? = null

    /** Plays the source again; null unless the server stopped the stream on this connection. */
    private var resume: (() -> Unit)? = null

    /** The capture time of the last sound; null while the input is silent. Only [push] uses it. */
    private var lastSoundMicros: Long? = null

    /**
     * Runs until the scope ends. [onReady] gets the client id when the server can take the audio:
     * on each new connection, and when the sound comes back after a silence. The server stops a
     * silent source. It also stops the source when the user plays something else on the player,
     * and then the source stays stopped.
     */
    fun start(onReady: (clientId: String) -> Unit) {
        scope.launch {
            var previous: SourceStatus? = null
            client.state
                .map { state -> (state as? PlayerState.Connected)?.let { it.source to it.playerId } }
                .distinctUntilChanged()
                .collect { connected ->
                    val status = connected?.first
                    log.i { "Source ${status ?: "not connected"}" }
                    resume = null
                    when {
                        connected == null || status != SourceStatus.Ready -> Unit
                        config.value?.player == true -> setPlayer(false)
                        previous == SourceStatus.Streaming -> resume = { onReady(connected.second) }
                        else -> onReady(connected.second)
                    }
                    previous = status
                }
        }
    }

    private fun onSoundAfterSilence() {
        scope.launch {
            resume?.invoke()
            resume = null
        }
    }

    private suspend fun onPairingToken(token: String) {
        // The new connection asks again, as a player.
        if (config.value?.player == true) pair(token) else setPlayer(true)
    }

    /** Runs in [scope], because the end of the connection cancels the caller. */
    private fun setPlayer(player: Boolean) {
        if (roleChange?.isActive == true) return
        roleChange = scope.launch {
            val next = config.value?.copy(player = player) ?: return@launch
            log.i { "New connection, player=$player" }
            sayGoodbye()
            config.value = next
        }
    }

    private suspend fun sayGoodbye() {
        config.value = null
        withTimeoutOrNull(STOP_MILLIS) { client.state.first { it is PlayerState.Disabled } }
    }

    /** [silent] tells that every sample of [block] is zero. Call it from one thread. */
    fun push(block: CapturedAudio, silent: Boolean) {
        audio.trySend(block)
        val last = lastSoundMicros
        when {
            !silent -> {
                if (last == null || block.captureTimeMicros - last > SILENCE_MICROS) onSoundAfterSilence()
                lastSoundMicros = block.captureTimeMicros
            }
            last != null && block.captureTimeMicros - last > SILENCE_MICROS -> lastSoundMicros = null
        }
    }

    /** Says goodbye to the server. */
    suspend fun stop() {
        roleChange?.cancel()
        sayGoodbye()
    }

    companion object {
        const val SAMPLE_RATE = 48_000
        private const val BIT_DEPTH = 24
        private const val QUEUED_BLOCKS = 64
        private const val STOP_MILLIS = 1_000L

        /** Less than the 5 s after which the client reports the silence, so no stop goes unnoticed. */
        private const val SILENCE_MICROS = 3_000_000L

        /** The `:sendspin-kmp` client with the ports of the extension, which plays nothing. */
        @OptIn(ExperimentalCoroutinesApi::class, DelicateCoroutinesApi::class)
        fun sendspinClient(
            config: StateFlow<LocalPlayerConfig?>,
            approvePairing: suspend (String) -> Unit,
            keyStore: SendspinKeyStore,
            http: HttpClient,
            appVersion: String,
            scope: CoroutineScope,
        ): SendspinPlayerApi = SendspinPlayer(
            config,
            SendspinDeps(
                sink = NoSink,
                decoders = NoDecoders,
                keyStore = keyStore,
                httpClient = http,
                online = MutableStateFlow(true),
                approvePairing = approvePairing,
                // One extension process has one source, so the thread ends with the process.
                audioDispatcher = newSingleThreadContext("audio-output"),
                deviceInfo = DeviceInfo("Mobile Application", "Music Assistant", appVersion),
                clock = HostClock,
                // The server pairs only the players that it recognizes as its own clients.
                applicationRoles = listOf("_ma_builtin_client@v1"),
            ),
            scope,
        )
    }
}

private object NoSink : AudioSink {
    override fun open(format: SinkFormat): SinkHandle = error("The audio output plays nothing")
}

private object NoDecoders : DecoderFactory {
    override fun supports(codec: AudioCodec): Boolean = codec == AudioCodec.PCM
    override fun create(codec: AudioCodec): AudioDecoder = error("The audio output plays nothing")
}
