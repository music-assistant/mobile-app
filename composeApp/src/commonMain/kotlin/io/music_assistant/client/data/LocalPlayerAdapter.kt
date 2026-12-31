package io.music_assistant.client.data

import co.touchlab.kermit.Logger
import io.music_assistant.client.api.ErrorMessageBus
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.client.ImageType
import io.music_assistant.client.data.model.client.Player
import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.client.PlayerMedia
import io.music_assistant.client.data.model.client.PlayerType
import io.music_assistant.client.data.model.client.Queue
import io.music_assistant.client.data.model.client.QueueInfo
import io.music_assistant.client.data.model.client.QueueItems
import io.music_assistant.client.data.model.client.RepeatMode
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.image
import io.music_assistant.client.data.model.client.nextMovesQueue
import io.music_assistant.client.data.model.client.presentationChapter
import io.music_assistant.client.data.model.client.toAbsoluteSeekSeconds
import io.music_assistant.client.data.share.DeviceAudioSource
import io.music_assistant.client.settings.SendspinPlayerSettings
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.action.PlayerAction
import io.music_assistant.client.utils.NetworkLink
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.combineState
import io.music_assistant.client.utils.mapState
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.Endpoint
import io.music_assistant.sendspin.api.FailureCause
import io.music_assistant.sendspin.api.FormatRejection
import io.music_assistant.sendspin.api.LocalPlayerConfig
import io.music_assistant.sendspin.api.PlayerEvent
import io.music_assistant.sendspin.api.PlayerState
import io.music_assistant.sendspin.api.SampleRateRange
import io.music_assistant.sendspin.api.StopCause
import io.music_assistant.sendspin.api.VolumeControl
import io.music_assistant.sendspin.api.WarningCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.sendspin_failed_incompatible_protocol
import musicassistantclient.composeapp.generated.resources.sendspin_failed_server_rejected
import musicassistantclient.composeapp.generated.resources.sendspin_failed_setup
import musicassistantclient.composeapp.generated.resources.sendspin_failed_unauthorized
import musicassistantclient.composeapp.generated.resources.sendspin_failed_unpaired
import musicassistantclient.composeapp.generated.resources.sendspin_format_bad_header
import musicassistantclient.composeapp.generated.resources.sendspin_format_not_offered
import org.jetbrains.compose.resources.getString
import kotlin.coroutines.CoroutineContext
import io.music_assistant.sendspin.api.SendspinPlayer as SendspinPlayerApi

/**
 * App side of the local (Sendspin) player. Owns the [SendspinPlayer] through
 * its config flow ([LocalPlayerEndpoints] derives the endpoint from the MA
 * session), and keeps everything that is about the MA player model: the
 * half-synthetic [PlayerData], optimistic UI updates, the offline command
 * queue, and reconciliation of the server events the MA API forwards.
 *
 * [MainDataSource] depends on this one-way. The control plane stays on the MA
 * REST API: Sendspin is an audio endpoint (player@v1), not a controller. While the device audio
 * is shared, the same connection also offers the source role ([DeviceAudioSource]).
 *
 * The audio link lives with the process: it stays up while the MA session is torn down in
 * the background, so the server can start a stream on the phone at any time, and
 * [wantsSession] then brings the MA session back. Every play intent that is not a
 * [PlayerAction] goes through [prepareQueue], which waits for the player to be connected.
 *
 * Registered in `SharedModule` with [LocalPlayerEndpoints] and the
 * [LocalPlayerFactory], which holds the platform ports (sink, decoders, key
 * store). [approvePairing] is the app's half of silent pairing: the module
 * has no MA API client, so it calls back here to spend the pairing token on
 * `sendspin/pair_web_player`, which pairs the player without a person.
 */
class LocalPlayerAdapter(
    private val settings: SettingsRepository,
    private val apiClient: ServiceClient,
    private val playerRequestFactory: PlayerRequestFactory,
    private val positionTracker: PlayerPositionTracker,
    private val userPreferences: UserPreferences,
    private val errorBus: ErrorMessageBus,
    private val endpoints: LocalPlayerEndpoints,
    playerFactory: LocalPlayerFactory,
    deviceAudioSource: DeviceAudioSource,
    networkLink: StateFlow<NetworkLink?>,
    /**
     * The device output level, offered to the server while the user turns it on. Null on a platform that
     * cannot set it ([io.music_assistant.client.utils.supportsServerVolume]).
     */
    private val volumeControl: VolumeControl? = null,
) : CoroutineScope {
    private val log = Logger.withTag("Sendspin.LocalPlayerAdapter")
    private val supervisorJob = SupervisorJob()
    override val coroutineContext: CoroutineContext = supervisorJob + Dispatchers.IO

    /**
     * The player data and the hold in one value: a reader never pairs the new state of one with the
     * old state of the other. [held] mirrors the hold this adapter set on [player]; it masks the
     * server's stale "playing", and it outlives the data ([clearState] keeps it).
     */
    private data class LocalState(
        val data: PlayerData? = null,
        val held: Boolean = false,
        /**
         * The resume Play that waits to be sent, until it is sent, dropped, or replaced by a user's
         * Pause. While it waits, the player shows a pending Play and wants the session, whatever
         * the server reports, and a second Play is ignored.
         */
        val waitingResume: Any? = null,
    )

    private val localState = MutableStateFlow(LocalState())

    /** The now-playing surfaces read `player.currentMedia`; fall back to the queued track before the first Play. */
    val localPlayerData: StateFlow<PlayerData?> = localState.mapState { state ->
        state.data
            ?.let { data -> if (state.waitingResume != null) data.copy(pendingPlay = true) else data }
            ?.withNowPlayingFallback()
    }

    private inline fun updateData(transform: (PlayerData?) -> PlayerData?) {
        localState.update { it.copy(data = transform(it.data)) }
    }

    private val _optimisticQueueChanges = Channel<QueueInfo>(Channel.BUFFERED)
    val optimisticQueueChanges: Flow<QueueInfo> = _optimisticQueueChanges.receiveAsFlow()

    /** The server registered (or re-registered) the player: refetch players and queues. */
    private val _needsServerRefresh = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val needsServerRefresh: SharedFlow<Unit> = _needsServerRefresh.asSharedFlow()

    private val config: StateFlow<LocalPlayerConfig?> = combine(
        settings.sendspinEnabled,
        endpoints.endpoint,
        settings.sendspinPlayerSettings,
        settings.sendspinStaticDelayMs,
        deviceAudioSource.config,
    ) { enabled, endpoint, playerSettings, staticDelayMs, source ->
        localPlayerConfig(
            enabled = enabled,
            endpoint = endpoint,
            deviceName = playerSettings.name,
            codec = playerSettings.codecPreference,
            bitDepth = playerSettings.effectiveBitDepth(),
            sampleRates = playerSettings.effectiveSampleRates(),
            bufferSeconds = playerSettings.bufferSeconds,
            staticDelayMs = staticDelayMs,
            volume = volumeControl.takeIf { playerSettings.effectiveServerVolume() },
        )?.copy(source = source)
    }.stateIn(this, SharingStarted.Eagerly, null)

    /**
     * True while the local player plays, or while a local pause is not yet confirmed by the
     * server. The hold is that pause: the server still streams until the queued pause lands,
     * so the MA session must keep reconnecting instead of being torn down in the background.
     * A stop forced by an empty buffer during an outage is such a pause, like a user's.
     *
     * Also true while a Play waits: it can wait for a reconnect ([DropWait.WHILE_RECONNECTING]),
     * and a background teardown in that wait would drop it.
     *
     * Also true while the device audio is shared. The user is then in the app that plays, not
     * in this one, and the share needs the session: for the play request that starts it, for
     * the stop that ends it, and for the audio channel of a remote connection.
     */
    val wantsSession: StateFlow<Boolean> = localState.combineState(config) { state, config ->
        state.data?.let { it.player.isPlaying || state.held } == true ||
            state.waitingResume != null || config?.source != null
    }

    val player: SendspinPlayerApi = playerFactory.create(config, ::approvePairing, this)

    /** Connection and audio state for the UI; null while disabled. */
    val playerState: StateFlow<PlayerState?> = player.state
        .map { it.takeUnless { state -> state == PlayerState.Disabled } }
        .stateIn(this, SharingStarted.Eagerly, null)

    /** Seconds of audio buffered ahead of the playhead, for the slider's buffered band. */
    val bufferedSeconds: StateFlow<Double> = player.state
        .map { state ->
            when (state) {
                is PlayerState.Connected -> state.audio.bufferedMs / 1_000.0
                is PlayerState.Reconnecting -> state.audio.bufferedMs / 1_000.0
                else -> 0.0
            }
        }
        .stateIn(this, SharingStarted.Eagerly, 0.0)

    /** A command needs the MA session and a registered player: the server drops a command for a player it cannot reach. */
    private val isReadyForCommands: StateFlow<Boolean> =
        apiClient.isReadyForCommands.combineState(player.state) { ready, state ->
            ready && state is PlayerState.Connected
        }

    /** The session and the player are connected or on their way back; a stopped one gives false. */
    private val recovering: StateFlow<Boolean> =
        apiClient.sessionState.combineState(player.state) { session, state ->
            val sessionComing = session is SessionState.Connected || session is SessionState.Connecting ||
                session is SessionState.Reconnecting
            val playerComing = state is PlayerState.Connected || state is PlayerState.Connecting ||
                state is PlayerState.Reconnecting
            sessionComing && playerComing
        }

    private val commands = LocalCommandQueue(
        isReady = isReadyForCommands,
        recovering = recovering,
        send = apiClient::sendRequest,
        scope = this,
        onRejected = ::revertOptimisticToggle,
        requestRecovery = apiClient::requestCommandRecovery,
    )
    private var pendingPlayTimeoutJob: Job? = null

    private var pausedByInterruption = false

    /** The refused stream format that the user was told about, until a stream plays. */
    private var announcedRejection: WarningCode.StreamFormatRejected? = null

    private val outputHeld: Boolean get() = localState.value.held

    /**
     * A release without a hold does nothing: after a confirmed pause the player still silences the
     * rest of the paused stream, and the server runs a play intent only after that stream.
     */
    private fun hold(held: Boolean) {
        if (!held && !outputHeld) return
        localState.update { it.copy(held = held) }
        player.hold(held)
    }

    init {
        launch { player.events.collect(::onPlayerEvent) }
        // A long background leaves the link in a long backoff or silently dead; check it at once.
        launch { apiClient.foregroundEvents.collect { player.checkConnection() } }
        // A VPN can keep the default network online throughout a handoff. Probe the
        // existing session on the new link, or wake a retry, without dropping queued audio.
        val linkAtStart = networkLink.value
        launch {
            networkLink.dropWhile { it == linkAtStart }.collect { link ->
                if (link != null) player.checkConnection()
            }
        }
        val formatAtStart = settings.sendspinPlayerSettings.value.streamFormat()
        launch { restartStreamOnFormatChange(formatAtStart) }
        // A connection proves the peer again, so a later lost channel may rebuild it.
        launch { player.state.filterIsInstance<PlayerState.Connected>().collect { endpoints.onPlayerConnected() } }
        launch {
            // The server addresses the local player by the module's identity; keep the
            // persisted mirror in sync so other screens address the right player.
            player.state.collect { state ->
                if (state is PlayerState.Connected && state.playerId != settings.sendspinEffectivePlayerId.value) {
                    settings.setSendspinEffectivePlayerId(state.playerId)
                    updateData { it?.copy(player = it.player.copy(id = state.playerId)) }
                }
            }
        }
        launch {
            // Failed is terminal. Say why once, so the player is not offered as
            // a working one that answers every command with a server error.
            // The state is a StateFlow, so it emits only on change: one message
            // per entry into Failed, and another if the player fails again
            // after a restart.
            player.state.filterIsInstance<PlayerState.Failed>()
                .collect { errorBus.emit(getString(it.cause.message)) }
        }
    }

    /**
     * The server builds the audio chain, and with it the quality badge, when a stream starts.
     * A reconnect with a new codec, bit depth or sample rate range starts no stream, so the chain would show the
     * old format until the next track. After such a change, a playing player pauses and plays
     * once the new connection is active, which gives a fresh stream (a seek would fail on
     * radio). The save already warned that it interrupts playback.
     *
     * [formatAtStart] is read when the adapter starts, not when this collector subscribes:
     * a collector that subscribes late would take a change made in between as its baseline.
     */
    private suspend fun restartStreamOnFormatChange(formatAtStart: Triple<AudioCodec, Int, SampleRateRange>) {
        settings.sendspinPlayerSettings
            .map { it.streamFormat() }
            .distinctUntilChanged()
            .dropWhile { it == formatAtStart }
            .collectLatest {
                if (localPlayerData.value?.player?.isPlaying != true) return@collectLatest
                withTimeoutOrNull(FORMAT_RESTART_WAIT_MS) {
                    player.events.first { it == PlayerEvent.ServerRefreshNeeded }
                } ?: return@collectLatest
                val data = localPlayerData.value?.takeUnless { outputHeld } ?: return@collectLatest
                val requests = listOf(PlayerAction.Pause, PlayerAction.Play)
                    .mapNotNull { playerRequestFactory.buildRequest(data, it) }
                log.i { "Restarting the stream in the new format" }
                commands.sendOrDrop(requests)
            }
    }

    private fun SendspinPlayerSettings.streamFormat() =
        Triple(codecPreference, effectiveBitDepth(), effectiveSampleRates())

    private val FailureCause.message
        get() = when (this) {
            FailureCause.Unauthorized -> Res.string.sendspin_failed_unauthorized
            FailureCause.Unpaired -> Res.string.sendspin_failed_unpaired
            FailureCause.ServerRejected -> Res.string.sendspin_failed_server_rejected
            FailureCause.SetupFailed -> Res.string.sendspin_failed_setup
            FailureCause.IncompatibleProtocol -> Res.string.sendspin_failed_incompatible_protocol
        }

    /**
     * The player refuses the stream and connects again, and the server sends the same format on
     * every attempt. So the user hears about one format once, until a stream plays.
     */
    private suspend fun announceRejection(rejected: WarningCode.StreamFormatRejected) {
        if (rejected == announcedRejection) return
        announcedRejection = rejected
        val message = when (rejected.reason) {
            FormatRejection.NotListed -> with(rejected) {
                getString(Res.string.sendspin_format_not_offered, codec.uppercase(), sampleRate, bitDepth, channels)
            }
            FormatRejection.InvalidCodecHeader -> getString(Res.string.sendspin_format_bad_header)
        }
        errorBus.emit(message)
    }

    private suspend fun approvePairing(pairingToken: String) {
        val request = Request(
            command = PAIR_WEB_PLAYER_COMMAND,
            args = kotlinx.serialization.json.buildJsonObject {
                put("pairing_token", kotlinx.serialization.json.JsonPrimitive(pairingToken))
            },
        )
        val answer = apiClient.sendRequest(request).getOrThrow()
        check(!answer.json.containsKey("error_code")) { "pairing rejected: ${answer.json["error_code"]}" }
    }

    private suspend fun onPlayerEvent(event: PlayerEvent) {
        when (event) {
            is PlayerEvent.PlaybackStarted -> {
                pausedByInterruption = false
                announcedRejection = null
                localPlayerData.value?.queueInfo?.id?.let(positionTracker::confirmPlaying)
                confirmLocalPlaying()
            }

            is PlayerEvent.PlaybackStopped -> when (event.cause) {
                // A local pause like a user's: held, queued, and answered with a pause if the
                // server starts a stream first. The player never resumes on its own.
                StopCause.Starved -> {
                    log.w { "Playback stopped: buffer ran dry while disconnected" }
                    pauseLocalIfPlaying()
                }

                StopCause.FocusLost -> {
                    val state = localState.value
                    pausedByInterruption = state.data?.player?.isPlaying == true || state.waitingResume != null
                    log.i { "Playback stopped: audio focus lost, resume=$pausedByInterruption" }
                    pauseLocalIfPlaying()
                }

                StopCause.SinkFailed -> {
                    log.w { "Playback stopped: audio output failed" }
                    pauseLocalIfPlaying()
                }

                StopCause.ServerEnded, StopCause.Cleared, StopCause.Disabled -> Unit
            }

            PlayerEvent.FocusRegained -> {
                log.i { "Audio focus regained: resume=$pausedByInterruption" }
                if (pausedByInterruption) {
                    pausedByInterruption = false
                    localPlayerData.value?.let { handleLocalCommand(it, PlayerAction.Play) }
                }
            }

            PlayerEvent.ServerRefreshNeeded -> _needsServerRefresh.emit(Unit)

            // The local pause never reached the server (lost, or the session was reset):
            // send it again. Built from the event's id, because the player data may be gone.
            is PlayerEvent.StreamStartedWhileHeld -> {
                log.i { "Server started a stream while held: pausing ${event.playerId}" }
                // A Play that waits for this reconnect still wins, so it stays pending.
                optimisticPause(byApp = true)
                launch {
                    // Not a user pause, so not counted: a Play that waits for this reconnect still wins.
                    commands.sendOrQueue(
                        PlayerAction.Pause,
                        Request.Player.simpleCommand(playerId = event.playerId, command = "pause"),
                    )
                }
            }

            is PlayerEvent.Warning -> {
                log.w { "Local player warning: ${event.code}" }
                (event.code as? WarningCode.StreamFormatRejected)?.let { announceRejection(it) }
            }
        }
    }

    // --- Command entry (canonical local-player command surface) ---

    /**
     * The one entry point for every local-player command surface: in-app controls,
     * Control Center / lock screen / Android Auto transport, and interruption handling.
     * Applies the optimistic UI update, then sends or offline-queues the request.
     */
    fun handleLocalCommand(data: PlayerData, action: PlayerAction) {
        val resolved = playerRequestFactory.resolve(data, resolveLocalToggle(data, action))
        if (resolved.movesPlayback) {
            sendOrDrop(data, resolved)
            return
        }
        applyOptimisticUpdate(data, resolved)
        val request = playerRequestFactory.buildRequest(data, resolved) ?: return
        // Counted now: a waiting Play drops, and a later one waits until this pause is queued or sent.
        val counted = resolved.endsPlayback
        if (counted) commands.countPause()
        launch { commands.sendOrQueue(resolved, request, counted) }
    }

    /**
     * Play, Next, Previous and seeks go to a reachable server or nowhere. While the session is
     * not ready, the optimistic update (it lifts the hold) waits for the send, so a dropped
     * command changes nothing. A Play that lifts a hold pauses first: the server may still play
     * the timeline that the hold discarded, and a plain play does nothing there. The pause and
     * play give a fresh stream at once.
     *
     * A Play stays pending for its whole wait, so a second tap is a Pause that drops it, and the
     * session stays wanted. The confirmation timeout starts when the Play is sent.
     */
    private fun sendOrDrop(data: PlayerData, action: PlayerAction) {
        // Taken first: a Pause given from now on, on any thread, must drop this command.
        val pausesBefore = commands.pauseMark
        val request = playerRequestFactory.buildRequest(data, action) ?: return
        val resync = playerRequestFactory.buildRequest(data, PlayerAction.Pause)
            .takeIf { action == PlayerAction.Play && outputHeld }
        // A resume after an outage (an earbud Play) is worth a reconnect; a late skip or seek is not.
        val resume = action == PlayerAction.Play
        val token = Any()
        if (resume && !claimResume(token)) {
            // A second press on a device that shows "paused" while the first Play waits.
            log.i { "A Play already waits for the reconnect; this one is ignored" }
            return
        }
        val appliedNow = apiClient.isReadyForCommands.value
        if (appliedNow) applyOptimisticUpdate(data, action)
        // The wait itself is bounded; the confirmation timeout starts when the Play is sent.
        if (resume) cancelPendingPlayTimeout()
        launch {
            val wait = if (resume) DropWait.WHILE_RECONNECTING else DropWait.SHORT
            val sent = commands.sendOrDrop(listOfNotNull(resync, request), wait, pausesBefore) {
                if (resume) releaseResume(token, dropped = false)
                if (!appliedNow) applyOptimisticUpdate(data, action)
                if (resume) armPendingPlayTimeout()
            }
            if (resume && !sent) releaseResume(token, dropped = true)
        }
    }

    /** Makes [token] the waiting resume Play, unless a Play already waits. */
    private fun claimResume(token: Any): Boolean {
        var claimed = false
        localState.update { state ->
            claimed = state.waitingResume == null
            if (claimed) state.copy(waitingResume = token) else state
        }
        return claimed
    }

    /** The resume Play [token] is sent or dropped. A dropped one also clears the pending flag of its optimistic update. */
    private fun releaseResume(token: Any, dropped: Boolean) {
        var owned = false
        localState.update { state ->
            owned = state.waitingResume === token
            when {
                !owned -> state
                dropped -> state.copy(waitingResume = null, data = state.data?.copy(pendingPlay = false))
                else -> state.copy(waitingResume = null)
            }
        }
        if (owned && dropped) cancelPendingPlayTimeout()
    }

    /** The local player is addressed by its player id, by its own queue id, or by the queue it is synced to. */
    fun ownsQueue(queueOrPlayerId: String): Boolean {
        val data = localPlayerData.value
        return queueOrPlayerId == settings.sendspinEffectivePlayerId.value ||
            queueOrPlayerId == data?.queueId ||
            queueOrPlayerId == data?.player?.queueId
    }

    /**
     * A play request from another surface (library, car, Siri, queue item) is about to leave
     * for [queueOrPlayerId]. For the local player: lift the hold before the server's stream
     * arrives, or it would be paused again, and wait for the player to be connected, or the
     * server rejects the play for an unreachable player. A WebRTC audio channel needs the MA
     * session, so a disconnected player asks for the session back. Returns once the player is
     * connected or the wait budget is spent; the request is sent either way, so a failure is
     * the server's answer.
     */
    suspend fun prepareQueue(queueOrPlayerId: String) {
        if (!ownsQueue(queueOrPlayerId)) return
        hold(false)
        if (player.state.value is PlayerState.Connected) return
        apiClient.requestCommandRecovery()
        withTimeoutOrNull(LocalCommandQueue.SEND_OR_DROP_WAIT_MS) {
            player.state.first { it is PlayerState.Connected }
        }
    }

    /** Platform remote command (Control Center, lock screen, CarPlay). */
    fun onRemoteCommand(command: String) {
        val playerData = localPlayerData.value ?: run {
            log.w { "No local player for remote command: $command" }
            return
        }
        remoteCommandToPlayerAction(command, playerData.queueInfo)
            ?.let { handleLocalCommand(playerData, remapChapterRelativeSeek(playerData, it)) }
            ?: log.w { "Unknown remote command: $command" }
    }

    // --- Optimistic UI updates ---

    private fun armPendingPlayTimeout() {
        pendingPlayTimeoutJob?.cancel()
        pendingPlayTimeoutJob = launch {
            delay(PENDING_PLAY_TIMEOUT_MS)
            updateData { current ->
                if (current?.pendingPlay == true && !current.player.isPlaying) {
                    log.w { "Pending play timed out without confirmation; clearing spinner" }
                    current.copy(pendingPlay = false)
                } else {
                    current
                }
            }
        }
    }

    private fun cancelPendingPlayTimeout() {
        pendingPlayTimeoutJob?.cancel()
        pendingPlayTimeoutJob = null
    }

    private fun applyOptimisticUpdate(data: PlayerData, action: PlayerAction) {
        when (action) {
            PlayerAction.TogglePlayPause -> if (data.player.isPlaying) optimisticPause() else optimisticPlay()
            PlayerAction.Play -> optimisticPlay()
            // The server ends the stream on Stop; its idle update releases the hold.
            PlayerAction.Pause, PlayerAction.Stop -> optimisticPause()

            // Smart shuffle needs shuffle on, so turning it off clears the indicator at once; turning
            // it on waits for the server, which alone knows the smart shuffle setting.
            is PlayerAction.ToggleShuffle -> updateOptimisticQueueInfo {
                it.copy(
                    shuffleEnabled = !action.current,
                    smartShuffleActive = it.smartShuffleActive && !action.current,
                )
            }

            is PlayerAction.ToggleRepeatMode -> {
                val nextMode = when (action.current) {
                    RepeatMode.OFF -> RepeatMode.ALL
                    RepeatMode.ALL -> RepeatMode.ONE
                    RepeatMode.ONE -> RepeatMode.OFF
                }
                updateOptimisticQueueInfo { it.copy(repeatMode = nextMode) }
            }

            is PlayerAction.ToggleDontStopTheMusic -> updateOptimisticQueueInfo {
                it.copy(
                autoPlayEnabled = !action.current,
            )
            }
            is PlayerAction.ToggleCrossfade -> updateOptimisticQueueInfo { it.copy(crossfadeEnabled = !action.current) }

            is PlayerAction.SeekTo -> {
                hold(false) // the server may start playback from the new position
                // Freeze until Sendspin confirms audio, not merely until the server echoes the seek.
                updateOptimisticQueueInfo { it.copy(elapsedTime = action.position.toDouble()) }
                data.queueInfo?.id?.let { queueId ->
                    val freezeId = positionTracker.setOptimisticSeek(
                        queueId = queueId,
                        elapsedSec = action.position.toDouble(),
                        durationSec = data.queueInfo.currentItem?.track?.duration,
                        speed = data.queueInfo.playbackSpeed,
                    )
                    releaseIfUnconfirmed(queueId, freezeId)
                }
            }

            // The server ignores a next on the last item, so nothing would release a 0:00 freeze.
            PlayerAction.Next -> if (data.queueInfo?.nextMovesQueue != false) optimisticTrackChange(data)
            PlayerAction.Previous -> optimisticTrackChange(data)

            else -> Unit
        }
    }

    /**
     * The server refused a toggle, for example crossfade with a playback method that cannot
     * crossfade, and sends no update for it. So the value from before the tap comes back here.
     * A smart shuffle indicator that the shuffle toggle cleared comes back with the next update.
     */
    private fun revertOptimisticToggle(action: PlayerAction) {
        when (action) {
            is PlayerAction.ToggleShuffle -> updateOptimisticQueueInfo { it.copy(shuffleEnabled = action.current) }
            is PlayerAction.ToggleRepeatMode -> updateOptimisticQueueInfo { it.copy(repeatMode = action.current) }
            is PlayerAction.ToggleDontStopTheMusic ->
                updateOptimisticQueueInfo { it.copy(autoPlayEnabled = action.current) }
            is PlayerAction.ToggleCrossfade -> updateOptimisticQueueInfo { it.copy(crossfadeEnabled = action.current) }
            else -> Unit
        }
    }

    private fun optimisticTrackChange(data: PlayerData) {
        hold(false) // the server starts the next track
        data.queueInfo?.id?.let { queueId ->
            val freezeId = positionTracker.setOptimisticTrackChange(
                queueId = queueId,
                elapsedSec = 0.0,
                durationSec = data.queueInfo.currentItem?.track?.duration,
                speed = data.queueInfo.playbackSpeed,
            )
            releaseIfUnconfirmed(queueId, freezeId)
        }
    }

    /** A server that ignored or rejected the command never reports the frozen position. */
    private fun releaseIfUnconfirmed(queueId: String, freezeId: Long) {
        launch {
            delay(PlayerPositionTracker.SERVER_CONFIRM_WINDOW)
            positionTracker.releaseUnconfirmed(queueId, freezeId)
        }
    }

    /** The spinner is the only feedback an offline Play gives; [armPendingPlayTimeout] bounds it. */
    private fun optimisticPlay() {
        hold(false)
        updateData { current -> current?.copy(pendingPlay = true) }
        armPendingPlayTimeout()
    }

    /**
     * Silences the output before the request leaves: the server may be
     * unreachable or slow, and the buffer can hold minutes of audio.
     */
    private fun optimisticPause(byApp: Boolean = false) {
        hold(true)
        cancelPendingPlayTimeout()
        // A user's pause replaces a waiting Play; a pause that the app sends on its own keeps it.
        localState.update { state ->
            state.copy(
                waitingResume = state.waitingResume.takeIf { byApp },
                data = state.data?.let { it.copy(player = it.player.copy(isPlaying = false), pendingPlay = false) },
            )
        }
    }

    // --- Server event reconciliation ---

    fun onServerPlayerUpdate(player: Player) {
        if (player.isPlaying) {
            cancelPendingPlayTimeout()
            // Real playback after a confirmed pause, also when the paused stream never ended.
            if (!outputHeld) this.player.hold(false)
        } else if (outputHeld) {
            // The server caught up with the local pause: its next stream/start is a real play.
            // It may still stream the fade-out of the pause, which must stay silent.
            localState.update { it.copy(held = false) }
            this.player.releaseHoldAtStreamEnd()
        }
        updateData { current ->
            if (current == null) {
                if (!settings.sendspinEnabled.value) return@updateData null
                return@updateData PlayerData(
                    player = player.copy(isPlaying = player.isPlaying && !outputHeld),
                    queue = DataState.NoData(),
                    parentBind = null,
                    childrenBinds = emptyList(),
                    isLocal = true,
                )
            }
            // Mask transient server pauses during a frozen handoff; real local pauses
            // already flipped current.player.isPlaying before this reconciliation runs.
            val queueId = current.queueInfo?.id
            val maskHandoffPause = !player.isPlaying &&
                current.player.isPlaying &&
                queueId != null &&
                positionTracker.isFrozenUntilConfirmed(queueId)
            current.copy(
                player = when {
                    // Until the server sees the local pause, its "playing" is stale.
                    outputHeld -> player.copy(isPlaying = false)
                    maskHandoffPause -> player.copy(isPlaying = true)
                    else -> player
                },
                pendingPlay = if (player.isPlaying) false else current.pendingPlay,
            )
        }
    }

    /** The items are not kept here: `MainDataSource` joins the loaded pages of the queue on every read. */
    fun onServerQueueUpdate(queueInfo: QueueInfo) {
        updateData { current ->
            current?.copy(queue = DataState.Data(Queue(info = queueInfo, items = QueueItems.none(queueInfo.itemCount))))
        }
    }

    // --- Synthetic player ---

    fun onInitialPlayersReceived(hasLocalPlayer: Boolean) {
        if (!settings.sendspinEnabled.value) {
            updateData { null }
            return
        }
        if (!hasLocalPlayer && localState.value.data == null) {
            log.i { "Injecting synthetic local player" }
            updateData {
                PlayerData(
                    player = Player(
                        id = settings.sendspinEffectivePlayerId.value,
                        name = settings.sendspinPlayerSettings.value.name,
                        provider = "builtin",
                        type = PlayerType.PLAYER,
                        isListed = true,
                        isAvailable = true,
                        needsSetup = false,
                        canSetVolume = false,
                        volumeLevel = null,
                        volumeControl = null,
                        volumeMuted = false,
                        canMute = false,
                        queueId = null,
                        isPlaying = false,
                        isAnnouncing = false,
                        canGroupWith = null,
                        groupMembers = null,
                        staticGroupMembers = null,
                        groupVolume = null,
                        groupVolumeMuted = false,
                        activeGroup = null,
                        syncedTo = null,
                        currentMedia = null,
                        canPower = false,
                        isPowered = true,
                    ),
                    queue = DataState.NoData(),
                    parentBind = null,
                    childrenBinds = emptyList(),
                    isLocal = true,
                )
            }
        }
    }

    /**
     * Full reset: drop the optimistic UI state and pending offline commands (logout, disable).
     * The hold stays: a pause lost here is sent again on the next stream/start while held.
     */
    fun clearState() {
        localState.update { it.copy(data = null, waitingResume = null) }
        launch { commands.clear() }
    }

    // --- Private helpers ---

    /** Once Sendspin confirms audio is flowing, reflect it; the false direction stays with pause. */
    private fun confirmLocalPlaying() {
        cancelPendingPlayTimeout()
        updateData { current ->
            if (current == null || current.player.isPlaying) return@updateData current
            current.copy(player = current.player.copy(isPlaying = true), pendingPlay = false)
        }
    }

    /** Pauses a playing player, and cancels a Play that waits, like a user's Pause. */
    private fun pauseLocalIfPlaying() {
        val waiting = localState.value.waitingResume != null
        localPlayerData.value
            ?.takeIf { it.player.isPlaying || waiting }
            ?.let { handleLocalCommand(it, PlayerAction.Pause) }
    }

    private fun PlayerData.withNowPlayingFallback(): PlayerData {
        if (player.currentMedia?.title?.isNotBlank() == true) return this
        val item = queueInfo?.currentItem ?: return this
        val track = item.track
        return copy(
            player = player.copy(
                currentMedia = PlayerMedia(
                    title = track.displayName,
                    artist = track.subtitle,
                    album = null,
                    imageUrl = track.image(ImageType.THUMB)?.url,
                    duration = track.duration,
                    queueId = queueInfo.id,
                    queueItemId = item.id,
                    mediaType = (track as? AppMediaItem)?.mediaType,
                    uri = track.uri,
                ),
            ),
        )
    }

    private fun updateOptimisticQueueInfo(transform: (QueueInfo) -> QueueInfo) {
        val newState = localState.updateAndGet { state ->
            state.copy(
                data = state.data?.let { pd ->
                val queueData = pd.queue as? DataState.Data ?: return@let pd
                val existingStamp = queueData.data.info.elapsedTimeLastUpdated ?: 0.0
                val transformed = transform(queueData.data.info).copy(
                    elapsedTimeLastUpdated = existingStamp + OPTIMISTIC_BUMP_EPSILON_S,
                )
                pd.copy(queue = DataState.Data(queueData.data.copy(info = transformed)))
            },
            )
        }.data
        (newState?.queue as? DataState.Data)?.data?.info?.let { _optimisticQueueChanges.trySend(it) }
    }

    /** Remaps chapter-relative system-scrubber SeekTo payloads to absolute seconds. */
    private fun remapChapterRelativeSeek(data: PlayerData, action: PlayerAction): PlayerAction {
        if (action !is PlayerAction.SeekTo || !userPreferences.isChapterProgressEnabled) return action
        val elapsedSec = data.queueInfo?.id?.let(positionTracker::effectiveSec)
        val chapter = data.presentationChapter(elapsedSec) ?: return action
        return PlayerAction.SeekTo(chapter.toAbsoluteSeekSeconds(action.position.toDouble()))
    }

    internal companion object {
        const val PAIR_WEB_PLAYER_COMMAND = "sendspin/pair_web_player"

        /**
         * Settings to module config. The persisted static delay is a latency
         * compensation (positive = play earlier); the module's [LocalPlayerConfig.userDelayMs]
         * is a lag (positive = play later), so the sign flips here and nowhere else.
         */
        fun localPlayerConfig(
            enabled: Boolean,
            endpoint: Endpoint?,
            deviceName: String,
            codec: AudioCodec,
            bitDepth: Int,
            sampleRates: SampleRateRange,
            bufferSeconds: Int,
            staticDelayMs: Int,
            volume: VolumeControl? = null,
        ): LocalPlayerConfig? {
            if (!enabled || endpoint == null) return null
            return LocalPlayerConfig(
                endpoint = endpoint,
                deviceName = deviceName,
                codecPreference = listOf(codec),
                bitDepth = bitDepth,
                sampleRates = sampleRates,
                bufferSeconds = bufferSeconds,
                userDelayMs = -staticDelayMs,
                volume = volume,
            )
        }

        /** Optimistic-bump offset; safely below any realistic server-confirmation RTT. */
        const val OPTIMISTIC_BUMP_EPSILON_S = 0.0001

        /** Backstop for play requests that neither confirm nor fail. */
        const val PENDING_PLAY_TIMEOUT_MS = 10_000L

        /** A format change while offline must not pause and play much later. */
        const val FORMAT_RESTART_WAIT_MS = 30_000L
    }
}

/**
 * Resolves a local play/pause toggle to the explicit action the user asked for,
 * against the state they see. A queued `play_pause` would replay against the
 * server's state instead, and [LocalCommandQueue] dedups toggles in their own
 * class, so a toggle and a later Pause would both survive an outage. Local only:
 * remote players keep the atomic server-side command.
 */
internal fun resolveLocalToggle(data: PlayerData, action: PlayerAction): PlayerAction =
    if (action == PlayerAction.TogglePlayPause) {
        if (data.player.isPlaying || data.pendingPlay) PlayerAction.Pause else PlayerAction.Play
    } else {
        action
    }

/**
 * Maps a platform remote-command string (Control Center / lock screen / CarPlay)
 * to the [PlayerAction] to dispatch. Toggle commands read their current state
 * from [queueInfo], defaulting to off when no queue exists.
 */
internal fun remoteCommandToPlayerAction(command: String, queueInfo: QueueInfo?): PlayerAction? = when {
    command == "play" -> PlayerAction.Play
    command == "pause" -> PlayerAction.Pause
    command == "toggle_play_pause" -> PlayerAction.TogglePlayPause
    command == "next" -> PlayerAction.Next
    command == "previous" -> PlayerAction.Previous
    command == "toggle_shuffle" -> PlayerAction.ToggleShuffle(current = queueInfo?.shuffleEnabled == true)
    command == "toggle_repeat" -> PlayerAction.ToggleRepeatMode(current = queueInfo?.repeatMode ?: RepeatMode.OFF)
    command.startsWith(
        "seek:",
    ) -> command.removePrefix("seek:").toDoubleOrNull()?.let { PlayerAction.SeekTo(it.toLong()) }
    command.startsWith("seek_by:") -> command.removePrefix("seek_by:").toLongOrNull()?.let { PlayerAction.SeekBy(it) }
    else -> null
}
