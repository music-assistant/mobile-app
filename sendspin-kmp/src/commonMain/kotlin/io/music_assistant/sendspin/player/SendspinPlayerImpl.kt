package io.music_assistant.sendspin.player

import co.touchlab.kermit.Logger
import io.ktor.client.HttpClient
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.AudioPhase
import io.music_assistant.sendspin.api.ClockQuality
import io.music_assistant.sendspin.api.Endpoint
import io.music_assistant.sendspin.api.FailureCause
import io.music_assistant.sendspin.api.FormatRejection
import io.music_assistant.sendspin.api.LocalPlayerConfig
import io.music_assistant.sendspin.api.PlayerEvent
import io.music_assistant.sendspin.api.PlayerState
import io.music_assistant.sendspin.api.SampleRateRange
import io.music_assistant.sendspin.api.SendspinDeps
import io.music_assistant.sendspin.api.SendspinPlayer
import io.music_assistant.sendspin.api.SourceConfig
import io.music_assistant.sendspin.api.SourceSignal
import io.music_assistant.sendspin.api.SourceStatus
import io.music_assistant.sendspin.api.StopCause
import io.music_assistant.sendspin.api.VolumeControl
import io.music_assistant.sendspin.api.VolumeLevel
import io.music_assistant.sendspin.api.WarningCode
import io.music_assistant.sendspin.api.WireVersion
import io.music_assistant.sendspin.api.advertisedFormats
import io.music_assistant.sendspin.api.bufferCapacityBytes
import io.music_assistant.sendspin.audio.AudioEvent
import io.music_assistant.sendspin.audio.AudioPipeline
import io.music_assistant.sendspin.audio.Hold
import io.music_assistant.sendspin.audio.StreamAction
import io.music_assistant.sendspin.audio.StreamLifecycle
import io.music_assistant.sendspin.audio.StreamPhase
import io.music_assistant.sendspin.clock.ClockProbe
import io.music_assistant.sendspin.clock.ClockSync
import io.music_assistant.sendspin.connection.ConnectionState
import io.music_assistant.sendspin.connection.ConnectionSupervisor
import io.music_assistant.sendspin.identity.SendspinTrustStore
import io.music_assistant.sendspin.noise.NoiseFraming
import io.music_assistant.sendspin.noise.crypto.CryptographyKotlinNoiseCrypto
import io.music_assistant.sendspin.noise.crypto.NoiseCrypto
import io.music_assistant.sendspin.session.Activation
import io.music_assistant.sendspin.session.ActivationPolicy
import io.music_assistant.sendspin.session.NoiseSession
import io.music_assistant.sendspin.session.SessionConfig
import io.music_assistant.sendspin.session.SessionHandler
import io.music_assistant.sendspin.session.SessionInfo
import io.music_assistant.sendspin.session.TrustLevel
import io.music_assistant.sendspin.source.SourceCodecHealth
import io.music_assistant.sendspin.source.SourceStreamer
import io.music_assistant.sendspin.transport.TransportConnector
import io.music_assistant.sendspin.wire.AudioChunk
import io.music_assistant.sendspin.wire.ClientStateMessage
import io.music_assistant.sendspin.wire.ClientStatePayload
import io.music_assistant.sendspin.wire.EncryptedDeviceInfo
import io.music_assistant.sendspin.wire.GoodbyeReason
import io.music_assistant.sendspin.wire.PlayerCommand
import io.music_assistant.sendspin.wire.PlayerCommandObject
import io.music_assistant.sendspin.wire.PlayerStateObject
import io.music_assistant.sendspin.wire.PlayerStateValue
import io.music_assistant.sendspin.wire.PlayerSupport
import io.music_assistant.sendspin.wire.ServerMessage
import io.music_assistant.sendspin.wire.SourceFeatures
import io.music_assistant.sendspin.wire.SourceStateObject
import io.music_assistant.sendspin.wire.SourceSupport
import io.music_assistant.sendspin.wire.StreamStartPlayer
import io.music_assistant.sendspin.wire.VersionedRole
import io.music_assistant.sendspin.wire.WireAudioFormat
import io.music_assistant.sendspin.wire.WireCodec
import io.music_assistant.sendspin.wire.formatRejection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Composition root. `config == null` is the only stop. Reconnect-class fields
 * restart the connection; the audio pipeline lives as long as the player is
 * enabled, so buffered audio drains across reconnects.
 *
 * Ownership follows the coroutine tree, which is also the teardown order:
 *
 * ```
 * scope (supplied by the application)
 * └─ config.enabled collector           collectLatest: "false" cancels everything below
 *    └─ runEnabled()                    trust store, clock sync, pipeline, connector
 *       ├─ pipeline.run()               on deps.audioDispatcher; outlives every connection
 *       ├─ live-config collectors       userDelayMicros, hold
 *       └─ ConnectionSupervisor.run()   restarted when a reconnect-class field changes
 *          └─ one attempt at a time
 *             ├─ session.run()          reader coroutine
 *             └─ companion              clock probes and state reports
 * ```
 *
 * Three invariants hold across the module. No class implements `CoroutineScope`,
 * so cancellation is the only teardown. The session reader never blocks on the
 * sink, because it must stay free to process the `stream/clear` that frees the
 * buffer. The audio thread is the single owner of the decoder and the sink handle.
 */
internal class SendspinPlayerImpl(
    private val config: StateFlow<LocalPlayerConfig?>,
    private val deps: SendspinDeps,
    scope: CoroutineScope,
    /** Noise primitives; a test seam only, the app never chooses them. */
    private val crypto: NoiseCrypto = CryptographyKotlinNoiseCrypto(),
    /** One connector per enabled lifetime; injectable so tests can watch its close. */
    private val connectorFactory: (HttpClient) -> TransportConnector = { TransportConnector.ktor(it, deps.clock) },
) : SendspinPlayer {
    private val logger = Logger.withTag("Sendspin.Player")
    private val _state = MutableStateFlow<PlayerState>(PlayerState.Disabled)
    private val _events = MutableSharedFlow<PlayerEvent>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    override val state: StateFlow<PlayerState> = _state
    override val events: Flow<PlayerEvent> = _events

    private val hold = MutableStateFlow(Hold.Off)
    private val connectionChecks = MutableStateFlow(0)

    override fun hold(held: Boolean) {
        hold.value = if (held) Hold.On else Hold.Off
    }

    override fun releaseHoldAtStreamEnd() {
        hold.update { if (it == Hold.On) Hold.UntilStreamEnds else it }
    }

    override fun checkConnection() {
        connectionChecks.update { it + 1 }
    }

    private data class ConnectionKey(
        val endpoint: Endpoint,
        val deviceName: String,
        val codecs: List<AudioCodec>,
        val bitDepth: Int,
        val sampleRates: SampleRateRange,
        val bufferSeconds: Int,
        val source: SourceConfig?,
        val volume: VolumeControl?,
        val player: Boolean,
    ) {
        fun formats(supports: (AudioCodec) -> Boolean) = advertisedFormats(codecs, bitDepth, sampleRates, supports)
    }

    /**
     * `buffer_capacity` reaches the server only in `client/hello`, so the local cap changes with
     * the connection. A smaller local cap than the advertised one evicts the future chunks that
     * the server still sends, and every evicted chunk is a gap in the timeline.
     */
    private fun ConnectionKey.capacityBytes() = bufferCapacityBytes(formats(deps.decoders::supports), bufferSeconds)

    /** An unsupported endpoint never reaches a session, so its wire is moot. */
    private val Endpoint.wire: WireVersion
        get() = when (this) {
            is Endpoint.WebSocket -> wire
            is Endpoint.WebRtc -> wire
            is Endpoint.Unsupported -> WireVersion.LEGACY_9
        }

    /** This client has no source role on the 9.x wire, so without the player role it has no role at all. */
    private fun LocalPlayerConfig.usableEndpoint(): Endpoint = when {
        player || endpoint.wire.isSpec || endpoint is Endpoint.Unsupported -> endpoint
        else -> Endpoint.Unsupported("the source role alone needs a spec wire")
    }

    init {
        scope.launch {
            config.map { it != null }.distinctUntilChanged().collectLatest { enabled ->
                if (enabled) runEnabledOrFail()
            }
        }
    }

    /**
     * An enabled lifetime must always end in a state. Without this the setup
     * in [runEnabled] could throw straight out of the collector, leaving the
     * app on whatever it last saw and offering a player that cannot play.
     */
    private suspend fun runEnabledOrFail() {
        try {
            runEnabled()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(e) { "Local player setup failed" }
            _state.value = PlayerState.Failed(FailureCause.SetupFailed)
        }
    }

    private suspend fun runEnabled() = coroutineScope {
        val trustStore = SendspinTrustStore.load(deps.keyStore, crypto)
        val clockSync = ClockSync(deps.clock)
        val pipeline = AudioPipeline(
            deps.sink,
            deps.decoders,
            clockSync,
            deps.clock,
            0,
        )
        val connector = connectorFactory(deps.httpClient)
        val supervisor = ConnectionSupervisor(
            connector = connector,
            trustStore = trustStore,
            crypto = crypto,
            online = deps.online,
            clock = deps.clock,
            approvePairing = deps.approvePairing,
            connectionChecks = connectionChecks,
        )
        val session = Session(pipeline, clockSync, trustStore, supervisor)
        val sourceHealth = SourceCodecHealth()
        launch(deps.audioDispatcher) { pipeline.run() }
        launch {
            config.filterNotNull().collect {
                pipeline.userDelayMicros = it.userDelayMs * 1_000L
            }
        }
        launch { hold.collect(pipeline::hold) }
        launch { session.publishState() }
        launch { session.forwardAudioEvents() }
        launch { session.watchStarvation() }
        try {
            config.filterNotNull()
                .map {
                    ConnectionKey(
                        it.usableEndpoint(),
                        it.deviceName,
                        it.codecPreference,
                        it.bitDepth,
                        it.sampleRates,
                        it.bufferSeconds,
                        // The 9.x wire has a different, older source role.
                        it.source.takeIf { _ -> it.endpoint.wire.isSpec },
                        it.volume,
                        it.player,
                    )
                }
                .distinctUntilChanged()
                .collectLatest { key ->
                    if (!key.player) session.endPlayback()
                    pipeline.capacityBytes = key.capacityBytes()
                    session.volume = key.volume
                    session.offersPlayer = key.player
                    session.listedFormats = key.takeIf { it.player }
                        ?.formats(deps.decoders::supports).orEmpty().map(WireAudioFormat::from)
                    session.source.value = key.source?.let { source ->
                        SourceStreamer(
                            source,
                            deps.encoders,
                            clockSync,
                            deps.clock,
                            deps.audioDispatcher,
                            sourceHealth,
                            rc1 = key.endpoint.wire == WireVersion.SPEC_1_0,
                        )
                    }
                    supervisor.run(
                        endpoint = key.endpoint,
                        sessionConfig = session.sessionConfig(key),
                        handler = session,
                        goodbyeOnCancel = { if (config.value == null) GoodbyeReason.UserRequest else GoodbyeReason.Restart },
                        companion = session::companion,
                    )
                }
        } finally {
            connector.close()
            if (pipeline.status.value.phase == AudioPhase.Playing) {
                _events.tryEmit(
                    PlayerEvent.PlaybackStopped(StopCause.Disabled),
                )
            }
            _state.value = PlayerState.Disabled
        }
    }

    /** One enabled lifetime: session handler plus the state and event mappings. */
    private inner class Session(
        private val pipeline: AudioPipeline,
        private val clockSync: ClockSync,
        private val trustStore: SendspinTrustStore,
        private val supervisor: ConnectionSupervisor,
    ) : SessionHandler {
        private val playerId: String get() = trustStore.clientId
        private var serverName = ""

        /** True until the first stream/start of a new connection: that one may resume. */
        private var newConnection = false

        /** The source role of the current connection key, set before its supervisor runs. */
        val source = MutableStateFlow<SourceStreamer?>(null)

        /** Every frame the server sent, for the liveness watchdog: audio is life too. */
        private val serverFrames = MutableStateFlow(0L)

        /**
         * The output level of the current connection key, set before its supervisor runs. Null
         * accepts no player command, and the player reports no level.
         */
        var volume: VolumeControl? = null

        /** The player role of the current connection key, set before its supervisor runs. */
        var offersPlayer = true

        /**
         * The `supported_formats` of the current connection key, set before its supervisor runs.
         * Empty without the player role.
         */
        var listedFormats: List<WireAudioFormat> = emptyList()

        fun sessionConfig(key: ConnectionKey) = SessionConfig(
            wire = key.endpoint.wire,
            deviceName = key.deviceName,
            playerSupport = if (key.player) {
                PlayerSupport(
                    supportedFormats = listedFormats,
                    bufferCapacity = key.capacityBytes(),
                    supportedCommands = key.volume?.let { PlayerCommand.VOLUME_COMMANDS } ?: emptyList(),
                )
            } else {
                null
            },
            deviceInfo = with(deps.deviceInfo) {
                EncryptedDeviceInfo(
                    productName = productName,
                    manufacturer = manufacturer,
                    softwareVersion = softwareVersion,
                )
            },
            roles = listOfNotNull(
                VersionedRole.PLAYER_V1.takeIf { key.player },
                VersionedRole.SOURCE_V1.takeIf { key.source != null },
            ) + deps.applicationRoles.map(::VersionedRole),
            sourceSupport = key.source?.let { sourceSupportFor(key.endpoint.wire) },
        )

        /**
         * Spec 1.0.0-rc2: the player plays only while the connection declares the `playback` activity.
         * The rc2 wire also refuses a stream format that spec 1.0.0-rc3 forbids, because an rc2 server
         * already sends only the formats that the client listed.
         */
        private var gatedOnPlayback = false
        private var playback = false
        private val playerStreams: Boolean get() = playback || !gatedOnPlayback

        override fun onReady(info: SessionInfo) {
            serverName = info.serverName
            newConnection = true
            gatedOnPlayback = info.wire == WireVersion.SPEC_1_0_RC2
            playback = false
            source.value?.onReady(trusted = info.trustLevel == TrustLevel.USER)
        }

        override fun onActivated(activation: Activation) {
            playback = ActivationPolicy.ACTIVITY_PLAYBACK in activation.activities
            source.value?.onActivated(activation)
            _events.tryEmit(PlayerEvent.ServerRefreshNeeded)
        }

        override suspend fun onMessage(message: ServerMessage) {
            serverFrames.update { it + 1 }
            when (message) {
                is ServerMessage.Time -> clockSync.onReply(message.payload, message.receivedAtMicros)
                is ServerMessage.StreamStart -> message.player?.let(::onStreamStart)
                is ServerMessage.StreamEnd -> pipeline.apply(StreamLifecycle.onEnd(pipeline.phase))
                is ServerMessage.StreamClear ->
                    pipeline.apply(StreamLifecycle.onClear(pipeline.phase, message.fromTimestampMicros))
                is ServerMessage.Command -> {
                    message.source?.let { command -> source.value?.onCommand(command) }
                    message.player?.let(::onPlayerCommand)
                }
                else -> logger.d { "Ignoring ${message::class.simpleName}" }
            }
        }

        private fun onStreamStart(format: StreamStartPlayer) {
            if (!playerStreams) {
                logger.i { "Ignoring stream/start: the connection has no playback activity" }
                return
            }
            if (gatedOnPlayback) format.formatRejection(listedFormats)?.let { reject(format, it) }
            if (hold.value == Hold.On) _events.tryEmit(PlayerEvent.StreamStartedWhileHeld(playerId))
            pipeline.apply(StreamLifecycle.onStart(pipeline.phase, pipeline.stream.value.format, format, newConnection))
            newConnection = false
        }

        /** Thrown on the session's reader coroutine, so the session closes the connection. */
        private fun reject(format: StreamStartPlayer, reason: FormatRejection): Nothing {
            val rejected = with(format) {
                WarningCode.StreamFormatRejected(codec, sampleRate, channels, bitDepth, reason)
            }
            logger.w { "Closing on stream/start: $rejected" }
            _events.tryEmit(PlayerEvent.Warning(rejected))
            throw NoiseFraming.ProtocolException("stream/start format refused: $reason")
        }

        override fun onAudio(chunk: AudioChunk) {
            serverFrames.update { it + 1 }
            if (playerStreams) pipeline.onAudio(chunk)
        }

        /**
         * The spec has the client ignore a command that it did not offer. The new level reaches the
         * server in `client/state`, from [VolumeControl.levels], so a command has no reply.
         */
        private fun onPlayerCommand(command: PlayerCommandObject) {
            val control = volume ?: run {
                logger.d { "Ignoring the player command ${command.command}: none is offered" }
                return
            }
            when (command.command) {
                PlayerCommandObject.VOLUME -> command.volume?.let { control.setVolume(it.coerceIn(0, MAX_VOLUME)) }
                PlayerCommandObject.MUTE -> command.mute?.let(control::setMuted)
                else -> null
            } ?: logger.d { "Ignoring the player command ${command.command}" }
        }

        private fun levels(): Flow<VolumeLevel?> = volume?.levels()?.distinctUntilChanged() ?: flowOf(null)

        /** Per attempt: clock probes (also liveness), state reports, and the clock-quality watch. */
        suspend fun companion(scope: CoroutineScope, session: NoiseSession) {
            scope.launch {
                ClockProbe(clockSync, deps.clock, connectionChecks, serverFrames) { session.send(it) }.run()
            }
            scope.launch { reportState(session) }
            scope.launch { watchClockQuality() }
            source.value?.let { streamer -> scope.launch { streamer.run(session) } }
        }

        private suspend fun reportState(session: NoiseSession) = when (session.wire) {
            WireVersion.LEGACY_9 -> reportLegacyState(session)
            WireVersion.SPEC_1_0, WireVersion.SPEC_1_0_RC2 -> reportSpecState(session)
        }

        /**
         * 9.x wire: `synchronized` once after activation, then every 2 s while playing. With a
         * [volume], each level change also sends the state at once.
         */
        private suspend fun reportLegacyState(session: NoiseSession) = coroutineScope {
            val level = MutableStateFlow<VolumeLevel?>(null)
            fun json() = WireCodec.encode(
                ClientStateMessage(
                    payload = ClientStatePayload(
                        PlayerStateObject.legacy(PlayerStateValue.SYNCHRONIZED, level.value),
                        available = true,
                    ),
                ),
            )
            // The first send waits for activation; the first level comes at once, so it carries it.
            launch {
                levels().collect {
                    level.value = it
                    session.send(json())
                }
            }
            while (true) {
                delay(STATE_REPORT_MILLIS)
                if (pipeline.phase == StreamPhase.Playing) session.send(json())
            }
        }

        /**
         * Spec 1.0.0: `available` only once the time filter has its first sample (the server
         * starts no stream before it, and a strict server drops a client whose first state
         * takes over 5 s), then again on every change of the delay or of the source signal or
         * of the output level. The first report of a connection always says `present`. The
         * reported delay is informational for the server's send-ahead; the scheduler still
         * applies the signed [LocalPlayerConfig.userDelayMs] itself.
         */
        @OptIn(ExperimentalCoroutinesApi::class)
        private suspend fun reportSpecState(session: NoiseSession) {
            while (!clockSync.isSynced) delay(CLOCK_POLL_MILLIS)
            val delays = config.filterNotNull().map { it.userDelayMs }
            val signals = source.flatMapLatest { it?.signal ?: flowOf(null) }
            combine(delays, signals, levels(), ::SpecState).distinctUntilChanged().collect { (delayMs, signal, level) ->
                session.send(
                    WireCodec.encode(
                        ClientStateMessage(
                            payload = ClientStatePayload(
                                player = PlayerStateObject.spec(
                                    outputDelayMs = delayMs.coerceIn(0, MAX_OUTPUT_DELAY_MS),
                                    requiredLeadTimeMs = REQUIRED_LEAD_TIME_MS,
                                    minBufferMs = MIN_BUFFER_MS,
                                    level = level,
                                ).takeIf { offersPlayer },
                                source = signal?.let(::sourceStateOf),
                                available = true,
                            ),
                        ),
                    ),
                )
                source.value?.onStateReported()
            }
        }

        private fun sourceStateOf(signal: SourceSignal) = when (signal) {
            SourceSignal.Present -> SourceStateObject.PRESENT
            SourceSignal.Absent -> SourceStateObject.ABSENT
        }

        private suspend fun watchClockQuality() {
            var degradedSince: Long? = null
            while (true) {
                delay(STATE_REPORT_MILLIS)
                val now = deps.clock.nowMicros()
                if (clockSync.quality(now) == ClockQuality.Degraded) {
                    val since = degradedSince ?: now.also { degradedSince = it }
                    if (now - since >= CLOCK_UNSTABLE_MICROS) {
                        _events.tryEmit(PlayerEvent.Warning(WarningCode.ClockUnstable))
                        degradedSince = Long.MAX_VALUE / 2 // report once per streak
                    }
                } else {
                    degradedSince = null
                }
            }
        }

        @OptIn(ExperimentalCoroutinesApi::class)
        suspend fun publishState() {
            val sourceStatus = source.flatMapLatest { it?.status ?: flowOf(SourceStatus.Off) }
            val sourceSignal = source.flatMapLatest { it?.signal ?: flowOf(SourceSignal.Present) }
            combine(
                supervisor.state,
                pipeline.status,
                sourceStatus,
                sourceSignal,
            ) { connection, audio, source, signal ->
                when (connection) {
                    ConnectionState.Idle -> PlayerState.Connecting(0)
                    is ConnectionState.Connecting -> PlayerState.Connecting(connection.attempt)
                    is ConnectionState.Active ->
                        PlayerState.Connected(playerId, serverName, clockSync.quality(), audio, source, signal)
                    is ConnectionState.Backoff -> PlayerState.Reconnecting(
                        connection.attempt,
                        connection.retryAtMicros / 1_000,
                        audio,
                    )
                    is ConnectionState.WaitingForNetwork -> PlayerState.Reconnecting(connection.attempt, null, audio)
                    is ConnectionState.Failed -> PlayerState.Failed(connection.cause)
                }
            }.collect { _state.value = it }
        }

        suspend fun forwardAudioEvents() {
            pipeline.events.collect { event ->
                val mapped = when (event) {
                    AudioEvent.Started -> PlayerEvent.PlaybackStarted(playerId)
                    AudioEvent.Ended -> PlayerEvent.PlaybackStopped(StopCause.ServerEnded)
                    AudioEvent.Cleared -> PlayerEvent.PlaybackStopped(StopCause.Cleared)
                    AudioEvent.FocusLost -> PlayerEvent.PlaybackStopped(StopCause.FocusLost)
                    AudioEvent.FocusRegained -> PlayerEvent.FocusRegained
                    AudioEvent.SinkDied -> PlayerEvent.PlaybackStopped(StopCause.SinkFailed)
                    is AudioEvent.DecoderFailed -> PlayerEvent.Warning(WarningCode.DecoderFailed(codecOf(event.codec)))
                    is AudioEvent.UnsupportedFormat -> PlayerEvent.Warning(WarningCode.UnsupportedFormat(event.codec))
                }
                _events.tryEmit(mapped)
            }
        }

        /** Without the player role the server ends no stream, so the last one must not play on. */
        fun endPlayback() {
            if (pipeline.phase != StreamPhase.Playing) return
            pipeline.apply(StreamAction.Abort)
            _events.tryEmit(PlayerEvent.PlaybackStopped(StopCause.Disabled))
        }

        /** Starved while playing with the connection down is a real outage: stop, and say so. */
        suspend fun watchStarvation() {
            combine(pipeline.status, supervisor.state) { audio, connection ->
                audio.starved && audio.phase == AudioPhase.Playing && connection !is ConnectionState.Active
            }.distinctUntilChanged().collect { outage ->
                if (outage) {
                    logger.w { "Buffer ran dry while disconnected: stopping playback" }
                    pipeline.apply(StreamAction.Abort)
                    _events.tryEmit(PlayerEvent.PlaybackStopped(StopCause.Starved))
                }
            }
        }

        private fun codecOf(name: String): AudioCodec =
            AudioCodec.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: AudioCodec.PCM
    }

    internal companion object {
        /** Spec 1.0.0-rc1 activates the role only with this object; rc2 forbids it. */
        fun sourceSupportFor(wire: WireVersion): SourceSupport? = when (wire) {
            WireVersion.SPEC_1_0 -> SourceSupport(SourceFeatures(lineSense = true))
            WireVersion.LEGACY_9, WireVersion.SPEC_1_0_RC2 -> null
        }

        const val STATE_REPORT_MILLIS = 2_000L
        const val CLOCK_UNSTABLE_MICROS = 60_000_000L
        const val CLOCK_POLL_MILLIS = 100L

        /** Spec range of `output_delay_ms`. */
        const val MAX_OUTPUT_DELAY_MS = 5_000

        /** Startup lead the server grants a buffered source before the first chunk is due. */
        const val REQUIRED_LEAD_TIME_MS = 250

        /** Ongoing buffer the server keeps queued; absorbs Wi-Fi and WebRTC jitter. */
        const val MIN_BUFFER_MS = 1_000

        /** Spec range of `volume`: 0 to 100. */
        const val MAX_VOLUME = 100
    }
}

/** The fields of a spec `client/state` that change: a change of one sends the state again. */
private data class SpecState(val delayMs: Int, val signal: SourceSignal?, val level: VolumeLevel?)
