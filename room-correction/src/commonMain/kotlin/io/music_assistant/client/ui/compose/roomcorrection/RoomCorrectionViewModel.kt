package io.music_assistant.client.ui.compose.roomcorrection

import androidx.lifecycle.ViewModel
import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.api.followEvents
import io.music_assistant.client.data.model.server.events.RoomCorrectionSessionUpdatedEvent
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import io.music_assistant.client.data.model.server.roomcorrection.SpotStatus
import io.music_assistant.client.data.model.server.supportsKeepRecordings
import io.music_assistant.client.data.roomcorrection.CaptureState
import io.music_assistant.client.data.roomcorrection.CommandError
import io.music_assistant.client.data.roomcorrection.MIC_ROUTE_CHANGED_FAILURE
import io.music_assistant.client.data.roomcorrection.Recording
import io.music_assistant.client.data.roomcorrection.RoomCorrectionCapture
import io.music_assistant.client.data.roomcorrection.RoomCorrectionLink
import io.music_assistant.client.data.roomcorrection.TAKEN_OVER_FAILURE
import io.music_assistant.client.data.roomcorrection.commandError
import io.music_assistant.client.data.roomcorrection.measuring
import io.music_assistant.client.data.roomcorrection.needsMicrophone
import io.music_assistant.client.utils.HasConnectionData
import io.music_assistant.client.utils.SessionState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Measures the room of [playerId] in a server session, and holds the microphone only while a page records. A link
 * [opening] opens the setup of a new measurement, or joins the measurement it names.
 */
internal class RoomCorrectionViewModel(
    val playerId: String,
    private val apiClient: ServiceClient,
    opening: RoomCorrectionLink? = null,
    capture: (CoroutineScope) -> RoomCorrectionCapture,
) : ViewModel() {
    // Leaving sends commands that are answered after the page clears its view models, so the work outlives them.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** [interrupted]: a step ended as the app left the front. [yielded]: another phone took the microphone over. */
    data class State(
        val mode: String = MODE_SEAT,
        val session: RoomCorrectionSession? = null,
        val setup: Boolean = false,
        val settingVolume: Boolean = false,
        val naming: Boolean = false,
        val changingSound: Boolean = false,
        val intro: Boolean = false,
        val prepared: Boolean = false,
        val measuringWith: Microphone = Microphone.PHONE_BOTTOM,
        val mono: Boolean = false,
        val keepRecordings: Boolean = false,
        /** An older server ignores the choice to keep the recordings, so it shows only where it works. */
        val canKeepRecordings: Boolean = false,
        val busy: Boolean = false,
        val error: CommandError? = null,
        val open: RoomCorrectionSession? = null,
        val confirmReplace: Boolean = false,
        val countdown: Int? = null,
        val remote: Boolean = false,
        val foreground: Boolean = true,
        val interrupted: Boolean = false,
        val yielded: Boolean = false,
        /** Another phone recorded when the user went on with the measurement here, so this one takes over from it. */
        val takingOver: Boolean = false,
        /** Back in front, the microphone waits until the session shows that no other phone records. */
        val returning: Boolean = false,
        val microphone: CaptureState = CaptureState(),
        /** The volume the user chose last, when the server refused it. */
        val refusedVolume: Int? = null,
    ) {
        internal val page: Page
            get() = pageOf(
                session,
                setup,
                settingVolume,
                naming,
                intro,
                preparing = !prepared && measuringWith != Microphone.PHONE_ELSEWHERE,
                changingSound = changingSound,
                calibrated = measuringWith == Microphone.CALIBRATED,
            )

        /** The phone's own microphone at its bottom measures, so the phone is held upside down. */
        val phoneAtBottom: Boolean get() = measuringWith == Microphone.PHONE_BOTTOM

        /** The refused volume that the next step asks for again. */
        val volumeToRetry: Int? get() = refusedVolume?.takeIf { session?.canSetVolume == true }

        /** The session this screen records for: only on a page that records and while the app is in front. */
        val recordingFor: String?
            get() = session?.sessionId?.takeIf { page.microphone && foreground && !yielded && !remote && !returning }

        /** Coming from [before], leaves the microphone to another phone, unless the user chose to take it over. */
        internal fun keepingOtherMicrophone(before: State): State {
            val turnStepLeft = before.page == Page.PREPARE && page != Page.PREPARE
            val otherRecords = session?.capture?.connected == true
            return if (turnStepLeft && otherRecords && !takingOver) copy(yielded = true) else this
        }

        /** A session with a calibration, or one about to get it, records only from a connected microphone. */
        internal val recording: Recording?
            get() = recordingFor?.let { sessionId ->
                val calibrated = measuringWith == Microphone.CALIBRATED || session?.calibration != null
                Recording(sessionId, calibrated = calibrated)
            }
    }

    private val _state = MutableStateFlow(State(remote = apiClient.sessionState.value.remote == true))
    val state: StateFlow<State> = _state.asStateFlow()

    /** The phone's own microphone at its bottom or elsewhere, or a calibrated microphone connected to it. */
    enum class Microphone { PHONE_BOTTOM, PHONE_ELSEWHERE, CALIBRATED }

    private val microphone = capture(scope)

    /** What the player plays while a result shows. */
    val preview = ResultPreview(scope, apiClient)
    private var turning: Job? = null
    private val _spotRecorded = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits once the recording of a spot ended while this phone recorded it. */
    val spotRecorded: SharedFlow<Unit> = _spotRecorded.asSharedFlow()

    private var following: Job? = null
    private var counting: Job? = null
    private var returnCheck: Job? = null
    private var onCountdownCancel: () -> Unit = {}
    private var countdownGoesOn: CountdownRule = { _, _ -> true }
    private var closed = false
    private var routeRetries = 0
    private var adjustedFrom: RoomCorrectionSession.CorrectionResult? = null

    // The microphone that measured before another device set a calibration.
    private var replacedMicrophone: Microphone? = null

    // The session of another device that a link opened here.
    private var joined: String? = null

    // The setup or the intro was left while a start was on its way.
    private var startLeft = false

    // Sent one at a time and at most a few per second while the slider moves. Only the latest waiting one is sent.
    private var pendingVolume: Int? = null
    private var volumeSender: Job? = null
    private val volumeSending = Mutex()
    private val leaving = mutableListOf<Job>()

    init {
        scope.launch {
            apiClient.sessionState.collect { session ->
                _state.update { it.copy(remote = session.remote ?: it.remote) }
                (session as? HasConnectionData)?.serverInfo?.let { server ->
                    _state.update { it.copy(canKeepRecordings = supportsKeepRecordings(server.schemaVersion)) }
                }
            }
        }
        scope.launch {
            // Followed before the list below is sent.
            followEvents(
                apiClient.events
                    .filterIsInstance<RoomCorrectionSessionUpdatedEvent>()
                    .filter { it.data.playerId == playerId },
            ) { if (state.value.session == null) showOpen(it.data) }
            // Events sent while the connection was down are lost.
            apiClient.isReadyForCommands.filter { it }.collect { loadOpen() }
        }
        scope.launch {
            // The calibration step waits for a microphone to be connected.
            state.map { it.recording to (it.page == Page.CALIBRATION) }.distinctUntilChanged()
                .collect { (recording, waits) ->
                    recording?.let { microphone.open(it, waitForMicrophone = waits) } ?: microphone.close()
                }
        }
        scope.launch {
            microphone.state.collect { capture ->
                // Connecting the microphone is what the calibration step waits for.
                val calibrating = state.value.page == Page.CALIBRATION
                if (capture.failure == MIC_ROUTE_CHANGED_FAILURE && calibrating && routeRetries < ROUTE_RETRIES) {
                    routeRetries++
                    microphone.reconnect()
                    return@collect
                }
                val takenOver = capture.failure == TAKEN_OVER_FAILURE
                _state.update { it.copy(microphone = capture, yielded = it.yielded || takenOver) }
            }
        }
        scope.launch {
            // The other phone measures from here on. Noise that plays is for its reading now, so this one leaves it on.
            state.map { it.yielded }.distinctUntilChanged().filter { it }.collect { endCountdown() }
        }
        when (opening) {
            is RoomCorrectionLink.Player -> openSetup()
            // Joining only reads the measurement, so a screen that closed meanwhile leaves it running.
            is RoomCorrectionLink.Session -> {
                joined = opening.sessionId
                sendAndFollow(
                    Request.RoomCorrection.get(opening.sessionId),
                    onSuccess = { answer, started -> if (!closed) begin(answer, started) },
                )
            }

            null -> Unit
        }
    }

    fun openSetup() {
        _state.update { it.copy(setup = true) }
    }

    fun closeSetup() {
        startLeft = true
        _state.update { it.copy(setup = false) }
    }

    /** Shows how measuring works, or the setup again for false. */
    fun showIntro(shown: Boolean) {
        if (!shown) startLeft = true
        _state.update { it.copy(intro = shown) }
    }

    /** The phone was turned over, or back. Turned for a moment, it goes on to the volume step. */
    fun phoneTurned(turned: Boolean) {
        turning?.cancel()
        if (!turned) return
        turning = scope.launch {
            delay(TURNED_PAUSE_MS)
            _state.update {
                if (it.page == Page.PREPARE) it.copy(prepared = true).keepingOtherMicrophone(it) else it
            }
        }
    }

    /** The microphone that measures. Any other microphone takes the calibration off the session. */
    fun chooseMicrophone(microphone: Microphone) {
        replacedMicrophone = null
        turning?.cancel()
        _state.update { it.copy(measuringWith = microphone).keepingOtherMicrophone(it) }
        if (microphone == Microphone.CALIBRATED || state.value.session?.calibration == null) return
        scope.launch {
            // A command on its way would make this one a no-op.
            state.first { !it.busy }
            val session = state.value.session ?: return@launch
            send(Request.RoomCorrection.setCalibration(session.sessionId, null), onError = {
                // The session kept its calibration, which needs that microphone.
                _state.update {
                    if (it.session?.calibration != null) it.copy(measuringWith = Microphone.CALIBRATED) else it
                }
            })
        }
    }

    /** Goes on to the volume step once the session has a calibration file and a connected microphone records. */
    fun calibratedMicrophoneReady() {
        val current = state.value
        if (current.session?.calibration == null || !current.microphone.connectedRecords) return
        _state.update { it.copy(prepared = true) }
    }

    fun selectMode(mode: String) {
        _state.update { it.copy(mode = mode) }
    }

    fun setMono(mono: Boolean) {
        _state.update { it.copy(mono = mono) }
    }

    fun keepRecordings(keep: Boolean) {
        _state.update { it.copy(keepRecordings = keep) }
    }

    /** Starts a measurement, and asks first when the player already has one. Not on a remote connection. */
    fun start() {
        if (state.value.remote) return
        startNow(replace = false)
    }

    /** Starts after the question whether to end the player's measurement, when [confirmed]. */
    fun replace(confirmed: Boolean) {
        _state.update { it.copy(confirmReplace = false) }
        if (confirmed) startNow(replace = true)
    }

    /** Plays noise so the user can set the test volume, counting down the quiet the microphone hears before it. */
    fun startLevel() {
        val session = state.value.session ?: return
        if (counting?.isActive == true) return
        _state.update { it.copy(interrupted = false) }
        send(Request.RoomCorrection.startLevel(session.sessionId), onSuccess = {
            if (!state.value.foreground) {
                stopLevelAway(session.sessionId)
                return@send
            }
            countDown(QUIET_COUNTDOWN_SECONDS, goesOn = ::quietLasts, onCancel = ::stopLevel)
        })
    }

    /** Runs the next step: the microphone check, which also ends the noise of the volume step, then each spot. */
    fun measure() {
        val session = state.value.session ?: return
        _state.update { it.copy(interrupted = false) }
        // A refused volume or step stays on the volume step, which shows why.
        send(
            Request.RoomCorrection.measure(session.sessionId),
            onSuccess = { _state.update { it.copy(settingVolume = false) } },
        )
    }

    /** Measures the next spot once a countdown of a few seconds ends. */
    fun startCountdown() = countDown(SPOT_COUNTDOWN_SECONDS, goesOn = ::sameSpotNext, then = ::measure)

    /** Makes the kept spot [index] the next one to measure. */
    fun measureAgain(index: Int) = sessionCommand({ Request.RoomCorrection.measureAgain(it, index) })

    fun skipSpot() = sessionCommand(Request.RoomCorrection::skipSpot)

    fun finish() = sessionCommand(Request.RoomCorrection::finish)

    /** Asks for the name of the result, or goes back to the result for false. */
    fun nameResult(naming: Boolean) {
        _state.update { it.copy(naming = naming) }
    }

    /** Shows the sound of the result, or the result again for false. */
    fun changeSound(shown: Boolean) {
        _state.update { it.copy(changingSound = shown) }
    }

    /** Saves a change of a saved correction at once, and asks for the name of a new result. */
    fun saveResult() {
        if (state.value.session?.profileId != null) save(null) else nameResult(true)
    }

    /** Saves the selected version of the result as a profile named [name], which the player then plays. */
    fun save(name: String?) {
        val session = state.value.session ?: return
        // A version the player still switches to is not yet the one the user hears.
        if (preview.state.value.switching) return
        val variant = preview.state.value.variant
        // The save ends the session on the server, which answers no further command for it.
        send(
            Request.RoomCorrection.saveProfile(session.sessionId, variant, name),
            onSuccess = { showSession(session.copy(state = RoomCorrectionState.APPLIED)) },
        )
    }

    /** The server drops changes to another saved correction that were left open once [profileId] opens. */
    fun dropsOpenChanges(profileId: String): Boolean = state.value.open?.profileId.let { it != null && it != profileId }

    /** Opens the saved profile [profileId] to change its sound, version or advanced settings, or goes on with that. */
    fun adjust(profileId: String) {
        if (state.value.open?.profileId == profileId) {
            continueOpen()
            return
        }
        val opened = { answer: Answer, started: CompletableDeferred<String> ->
            begin(answer, started)
            adjustedFrom = state.value.session?.result
        }
        sendAndFollow(Request.RoomCorrection.editProfile(profileId), onSuccess = opened) { error ->
            // The player's open measurement shows with its choice to continue or stop it.
            if (error.code == UNSAVED_RESULT_ERROR || error.code == INVALID_STATE_ERROR) loadOpen()
            if (error.code == INVALID_STATE_ERROR) _state.update { it.copy(error = CommandError(MEASURING_ERROR)) }
        }
    }

    /** True while a saved correction being changed can be saved and may differ from how it was saved. */
    fun hasUnsavedChanges(): Boolean {
        val session = state.value.session
        if (session?.profileId == null || session.state != RoomCorrectionState.RESULT) return false
        // Changes continued from an earlier visit are not known here.
        val saved = adjustedFrom ?: return true
        val shown = preview.state.value
        return shown.variant != saved.selected || shown.sound != saved.design.sound || shown.options != saved.design.options
    }

    /** Not on a remote connection while the measurement still records. */
    fun continueOpen() {
        val open = state.value.open ?: return
        if (state.value.remote && open.needsMicrophone) return
        // Only reading it, so a screen that closed meanwhile leaves the measurement to the device that runs it.
        sendAndFollow(
            Request.RoomCorrection.get(open.sessionId),
            onSuccess = { answer, started -> if (!closed) resume(answer, started) },
            onError = ::forgetOpen,
        )
    }

    /** Ends the player's open measurement, and drops its result when it has one. */
    fun stopOpen() {
        val open = state.value.open ?: return
        send(
            Request.RoomCorrection.discard(open.sessionId),
            onSuccess = { _state.update { it.copy(open = null) } },
            onError = ::forgetOpen,
        )
    }

    /** Ends the volume step. A microphone check that still holds does not run again, and the spots go on. */
    fun volumeReady() {
        val session = state.value.session ?: return
        val volumeSent = pendingVolume == null && !volumeSending.isLocked && state.value.volumeToRetry == null
        if (session.phoneChecked && session.state != RoomCorrectionState.LEVEL && volumeSent) {
            _state.update { it.copy(settingVolume = false, interrupted = false) }
        } else {
            measure()
        }
    }

    /** Goes back to the volume step. */
    fun changeVolume() {
        _state.update { it.copy(settingVolume = true) }
    }

    /** Goes back to the volume step after a refused microphone check, with its noise playing. */
    fun retryFromVolume() {
        changeVolume()
        startLevel()
    }

    /** Goes past a microphone check that was refused. */
    fun continueAnyway() = sessionCommand(Request.RoomCorrection::continueAnyway)

    fun cancelCountdown() {
        if (counting?.isActive == true) onCountdownCancel()
        endCountdown()
    }

    /** Also after a refused volume, which must not keep the noise playing. */
    fun stopLevel() = sessionCommand(Request.RoomCorrection::stopLevel, needsVolume = false)

    /** Not gated on busy, so the volume slider stays usable while the change is sent. */
    fun setVolume(volume: Int) {
        if (state.value.session == null) return
        _state.update { it.copy(error = null, refusedVolume = null) }
        pendingVolume = volume
        if (volumeSender?.isActive != true) {
            volumeSender = scope.launch {
                while (sendPendingVolume()) delay(VOLUME_SEND_INTERVAL_MS)
            }
        }
    }

    /** Away from the front the microphone closes, and a step that was running loses its recording. */
    fun setForeground(foreground: Boolean) {
        val recording = state.value.recordingFor != null
        val running = recording && state.value.session?.state in RECORDING_STATES
        returnCheck?.cancel()
        _state.update {
            it.copy(
                foreground = foreground,
                interrupted = it.interrupted || (!foreground && running),
                returning = it.returning || (!foreground && recording),
            )
        }
        if (foreground && state.value.returning) checkCaptureOnReturn()
        if (foreground || !recording) return
        val session = state.value.session
        val noisePlaying = session?.state == RoomCorrectionState.LEVEL && counting?.isActive != true
        // A spot must not start while the microphone is off. The countdown of the noise stops the noise.
        cancelCountdown()
        if (noisePlaying) stopLevelAway(session.sessionId)
    }

    /** Opens the microphone again after it failed, also when that takes it back from another phone. */
    fun reconnectMicrophone() {
        routeRetries = 0
        when {
            state.value.yielded -> _state.update { it.copy(yielded = false) }
            state.value.returning -> checkCaptureOnReturn()
            else -> microphone.reconnect()
        }
    }

    /** Back to the setup, ending the measurement. */
    fun restart() {
        following?.cancel()
        returnCheck?.cancel()
        cancelCountdown()
        dropPendingVolume()
        state.value.session?.let(::release)
        _state.update {
            it.copy(
                session = null,
                error = null,
                settingVolume = false,
                naming = false,
                changingSound = false,
                interrupted = false,
                yielded = false,
                returning = false,
            )
        }
        // A result that was left stays on the server until it is saved or discarded.
        loadOpen()
    }

    /** Ends the measurement on every device. A session that a pending start returns later is cancelled too. */
    fun stop() {
        if (closed) return
        closed = true
        following?.cancel()
        counting?.cancel()
        returnCheck?.cancel()
        dropPendingVolume()
        microphone.close()
        state.value.session?.let(::release)
    }

    /** Leaves like [stop], then runs [then] once the commands that leaving sent are answered. */
    fun leave(then: () -> Unit) {
        stop()
        scope.launch {
            state.first { !it.busy }
            leaving.joinAll()
            then()
        }
    }

    override fun onCleared() = leave { scope.cancel() }

    /** The microphone stays closed when the check fails, because opening it takes the recording from another phone. */
    private fun checkCaptureOnReturn() {
        val sessionId = state.value.session?.sessionId ?: return
        _state.update { it.copy(microphone = microphone.state.value) }
        returnCheck?.cancel()
        returnCheck = scope.launch {
            microphone.capturing.first { !it }
            var taken = captureConnected(sessionId)
            if (taken == true) {
                // The server can still count this phone's own microphone as connected right after it closed.
                delay(CAPTURE_CLOSING_MS)
                taken = captureConnected(sessionId)
            }
            _state.update {
                when (taken) {
                    null -> it.copy(microphone = CaptureState(failed = true, failure = CommandError.CONNECTION))
                    else -> it.copy(returning = false, yielded = it.yielded || taken)
                }
            }
        }
    }

    /** Null when the server did not tell. */
    private suspend fun captureConnected(sessionId: String): Boolean? {
        repeat(CAPTURE_CHECK_ATTEMPTS) {
            apiClient.isReadyForCommands.first { it }
            apiClient.sendRequest(Request.RoomCorrection.get(sessionId)).getOrNull()?.let { answer ->
                return answer.resultAs<RoomCorrectionSession>()?.let { it.capture?.connected == true }
            }
            // The connection can turn out to be lost only once the app is back in front and asks.
            delay(CAPTURE_CHECK_RETRY_MS)
        }
        return null
    }

    private fun startNow(replace: Boolean) {
        if (state.value.busy) return
        startLeft = false
        _state.update { it.copy(busy = true, error = null) }
        val started = follow()
        scope.launch {
            val start = state.value.run { Request.RoomCorrection.start(playerId, mode, replace, mono, keepRecordings) }
            val answer = apiClient.sendRequest(start).getOrNull()
            val error = commandError(answer)
            if (startLeft || error != null) following?.cancel()
            if (startLeft) {
                if (error == null) answer?.resultAs<RoomCorrectionSession>()?.let(::release)
                _state.update { it.copy(busy = false) }
                return@launch
            }
            val exists = error?.code == SESSION_EXISTS_ERROR
            if (error == null) answer?.let { begin(it, started) }
            if (exists) loadOpen()
            _state.update {
                it.copy(busy = false, confirmReplace = exists, error = error.takeUnless { exists } ?: it.error)
            }
        }
    }

    private fun resume(answer: Answer, started: CompletableDeferred<String>) {
        begin(answer, started)
        // Leaving a result ends its preview, which the server then no longer starts on its own.
        val session = state.value.session ?: return
        val previewable = session.state == RoomCorrectionState.RESULT && session.error != GROUPED_PLAYER_ERROR
        if (previewable && session.preview == null) preview.select(true)
    }

    /** Shows the session of [answer]. [started] is what [follow] returned before the command was sent. */
    private fun begin(answer: Answer, started: CompletableDeferred<String>) {
        val session = answer.resultAs<RoomCorrectionSession>() ?: run {
            following?.cancel()
            _state.update { it.copy(error = CommandError("")) }
            return
        }
        if (closed) {
            release(session)
            return
        }
        adjustedFrom = null
        routeRetries = 0
        // A measurement on its way skips the choice, so it needs a microphone when the calibration goes.
        replacedMicrophone = Microphone.PHONE_BOTTOM.takeIf { session.calibration != null && session.underway }
        _state.update {
            it.copy(
                open = null,
                naming = false,
                changingSound = false,
                intro = false,
                prepared = false,
                mono = false,
                keepRecordings = false,
                // The server goes on with the calibration it has, which needs that microphone.
                measuringWith = if (session.calibration != null) Microphone.CALIBRATED else Microphone.PHONE_BOTTOM,
                settingVolume = false,
                interrupted = false,
                yielded = false,
                takingOver = session.capture?.connected == true,
                returning = false,
                // Not the failed check of the session before.
                microphone = microphone.state.value,
            )
        }
        showSession(session)
        started.complete(session.sessionId)
    }

    /**
     * Cancels a measurement that has not ended, which gives the player back its DSP and volume, and drops the changes
     * to a saved correction. A result stays on the server as unsaved and the player plays its own sound again.
     */
    private fun release(session: RoomCorrectionSession) {
        leaving += when {
            session.measuring || session.state == RoomCorrectionState.UNKNOWN ->
                scope.launch { apiClient.sendRequest(Request.RoomCorrection.cancel(session.sessionId)) }

            // Dropping the changes would also end a blind comparison that another device runs.
            session.profileId != null && !preview.state.value.comparingElsewhere ->
                scope.launch { apiClient.sendRequest(Request.RoomCorrection.discard(session.sessionId)) }

            // The device that this phone measured for can still listen.
            session.sessionId == joined && !preview.used -> return
            session.state == RoomCorrectionState.RESULT -> scope.launch { preview.end() }
            else -> return
        }
    }

    /**
     * Shows the updates of the session whose id completes the result. Listens before it returns, because an update that
     * the server sends right after the session's first answer is not sent again. Until then the updates wait.
     */
    private fun follow(): CompletableDeferred<String> {
        val started = CompletableDeferred<String>()
        following?.cancel()
        following = scope.launch {
            followEvents(apiClient.events.filterIsInstance<RoomCorrectionSessionUpdatedEvent>()) {
                if (it.objectId == started.await()) showSession(it.data)
            }
            val sessionId = started.await()
            // Events sent while the connection was down are lost.
            apiClient.isReadyForCommands.drop(1).filter { it }.collect {
                val answer = apiClient.sendRequest(Request.RoomCorrection.get(sessionId)).getOrNull()
                // The server forgets a session once it ends. One that ended before keeps its own reason.
                if (commandError(answer)?.code == UNKNOWN_SESSION_ERROR) {
                    state.value.session?.takeIf { state.value.page != Page.ENDED }?.let {
                        showSession(it.copy(state = RoomCorrectionState.CANCELLED, error = UNKNOWN_SESSION_ERROR))
                    }
                } else {
                    answer?.resultAs<RoomCorrectionSession>()?.let(::showSession)
                }
            }
        }
        return started
    }

    // The session events carry the new state. A command's answer can be older than an event.
    private fun showSession(session: RoomCorrectionSession) {
        // A saved session is done on every device that follows it, which then shows the profiles.
        if (session.state == RoomCorrectionState.APPLIED) {
            following?.cancel()
            _state.update { it.copy(session = null, setup = false, naming = false, changingSound = false) }
            return
        }
        val recording = state.value.recordingFor != null
        val before = state.value.session
        // The measured spot turns analyzing once its recording is kept, also when it is measured again.
        val recorded = before?.state == RoomCorrectionState.MEASURING && session.state in SPOT_ENDED_STATES &&
            session.spots.any { it.index == before.nextSpot && it.status == SpotStatus.ANALYZING }
        if (recording && recorded) {
            _spotRecorded.tryEmit(Unit)
        }
        val sameSession = before?.sessionId == session.sessionId
        val measuringWith = when {
            // Another device set a calibration, which needs its microphone here too.
            sameSession && before?.calibration == null && session.calibration != null -> {
                if (state.value.measuringWith != Microphone.CALIBRATED) replacedMicrophone = state.value.measuringWith
                Microphone.CALIBRATED
            }
            // It took the calibration off again, so the microphone from before measures.
            sameSession && before?.calibration != null && session.calibration == null ->
                replacedMicrophone.also { replacedMicrophone = null } ?: state.value.measuringWith
            else -> state.value.measuringWith
        }
        // A calibrated microphone without a calibration is still a choice to finish.
        val choosing = measuringWith == Microphone.CALIBRATED && session.calibration == null
        _state.update { current ->
            current.copy(
                session = session,
                measuringWith = measuringWith,
                settingVolume = current.settingVolume && session.canSetVolume,
                prepared = !choosing && (current.prepared || session.underway),
                countdown = current.countdown?.takeIf { current.session?.let { countdownGoesOn(it, session) } == true },
            ).keepingOtherMicrophone(current)
        }
        if (state.value.countdown == null) counting?.cancel()
        session.takeIf { it.result != null }?.let(preview::show)
    }

    /** Counts down until a session follows that [goesOn] refuses, [onCancel] being for the user who cancels. */
    private fun countDown(
        from: Int,
        goesOn: CountdownRule,
        onCancel: () -> Unit = {},
        then: () -> Unit = {},
    ) {
        if (counting?.isActive == true) return
        countdownGoesOn = goesOn
        onCountdownCancel = onCancel
        counting = scope.launch {
            for (seconds in from downTo 1) {
                _state.update { it.copy(countdown = seconds) }
                delay(SECOND_MS)
            }
            // A command still on its way would make the next one a no-op.
            state.first { !it.busy }
            _state.update { it.copy(countdown = null) }
            then()
        }
    }

    private fun endCountdown() {
        counting?.cancel()
        _state.update { it.copy(countdown = null) }
    }

    private fun loadOpen() {
        scope.launch {
            val answer = apiClient.sendRequest(Request.RoomCorrection.listSessions(playerId)).getOrNull()
            if (commandError(answer) != null) return@launch
            val sessions = answer?.resultAsEach<RoomCorrectionSession>() ?: return@launch
            _state.update { current ->
                if (current.session != null) return@update current
                current.copy(open = sessions.firstOrNull { session -> session.reopens })
            }
        }
    }

    private fun showOpen(session: RoomCorrectionSession) {
        _state.update { current ->
            when {
                session.reopens -> current.copy(open = session)
                current.open?.sessionId == session.sessionId -> current.copy(open = null)
                else -> current
            }
        }
    }

    // The server forgets a session once it ends.
    private fun forgetOpen(error: CommandError) {
        if (error.code == UNKNOWN_SESSION_ERROR) _state.update { it.copy(open = null, error = null) }
    }

    private fun sessionCommand(request: (String) -> Request, needsVolume: Boolean = true) {
        state.value.session?.let { send(request(it.sessionId), needsVolume) }
    }

    /** Sends a [request] that is answered with the session to show, and passes on what [follow] returned before it. */
    private fun sendAndFollow(
        request: Request,
        onSuccess: (Answer, CompletableDeferred<String>) -> Unit,
        onError: (CommandError) -> Unit = {},
    ) {
        if (state.value.busy) return
        val started = follow()
        send(request, onSuccess = { onSuccess(it, started) }) {
            following?.cancel()
            onError(it)
        }
    }

    private fun send(
        request: Request,
        needsVolume: Boolean = true,
        onSuccess: (Answer) -> Unit = {},
        onError: (CommandError) -> Unit = {},
    ) {
        if (state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        val stateBefore = state.value.session?.state
        scope.launch {
            // A step runs at the volume the slider shows, so it does not start while that volume is refused.
            if (needsVolume) {
                pendingVolume = pendingVolume ?: state.value.volumeToRetry
                sendPendingVolume()
                if (state.value.error != null) {
                    _state.update { it.copy(busy = false) }
                    return@launch
                }
            }
            val answer = apiClient.sendRequest(request).getOrNull()
            val error = commandError(answer)
            // Another device moved the session on first, and its event shows where to.
            val overtaken = error?.code == INVALID_STATE_ERROR && state.value.session?.state != stateBefore
            _state.update { it.copy(busy = false, error = error.takeUnless { overtaken } ?: it.error) }
            if (error == null) answer?.let(onSuccess) else onError(error)
        }
    }

    /** Not gated on busy, so the noise stops also while another command is on its way. */
    private fun stopLevelAway(sessionId: String) {
        scope.launch { apiClient.sendRequest(Request.RoomCorrection.stopLevel(sessionId)) }
    }

    private fun dropPendingVolume() {
        volumeSender?.cancel()
        pendingVolume = null
        _state.update { it.copy(refusedVolume = null) }
    }

    /** Sends the volume still waiting once the one on its way is answered. False when none was waiting. */
    private suspend fun sendPendingVolume(): Boolean = volumeSending.withLock {
        val volume = pendingVolume ?: return false
        val sessionId = state.value.session?.sessionId ?: return false
        pendingVolume = null
        val answer = apiClient.sendRequest(Request.RoomCorrection.setVolume(sessionId, volume)).getOrNull()
        val error = commandError(answer)
        _state.update {
            val refused = error != null && it.session?.sessionId == sessionId
            // An error shown while a volume counts as refused is the one of that volume.
            val shown = it.error.takeIf { _ -> it.refusedVolume == null }
            it.copy(refusedVolume = volume.takeIf { refused }, error = error ?: shown)
        }
        true
    }

    companion object {
        const val MODE_SEAT = "seat"
        const val MODE_ROOM = "room"
        private const val UNKNOWN_SESSION_ERROR = "unknown_session"
        private const val INVALID_STATE_ERROR = "invalid_state"
        private const val SESSION_EXISTS_ERROR = "session_exists"
        private const val GROUPED_PLAYER_ERROR = "grouped_player"
        private const val UNSAVED_RESULT_ERROR = "unsaved_result"

        /** The player measures, so a saved correction cannot be changed now. */
        const val MEASURING_ERROR = "invalid_state_adjust"
        private const val VOLUME_SEND_INTERVAL_MS = 250L
        private const val QUIET_COUNTDOWN_SECONDS = 3
        private const val SPOT_COUNTDOWN_SECONDS = 3

        // A moment to see that the turn was noticed before the next step shows.
        private const val TURNED_PAUSE_MS = 800L
        private const val SECOND_MS = 1000L
        private const val CAPTURE_CLOSING_MS = 1000L
        private const val CAPTURE_CHECK_ATTEMPTS = 3
        private const val CAPTURE_CHECK_RETRY_MS = 1000L
        private const val ROUTE_RETRIES = 3

        /** The states in which the server records what the microphone sends. */
        private val RECORDING_STATES =
            setOf(RoomCorrectionState.LEVEL, RoomCorrectionState.PHONE_CHECK, RoomCorrectionState.MEASURING)
        private val SPOT_ENDED_STATES = setOf(RoomCorrectionState.SPOT_DONE, RoomCorrectionState.COMPUTING)
    }
}

/** True on a remote connection, false on a direct one and null while there is none. */
internal val SessionState.remote: Boolean?
    get() = when (this) {
        is SessionState.Connected.WebRTC, is SessionState.Reconnecting.WebRTC -> true
        is SessionState.Connected.Direct, is SessionState.Reconnecting.Direct -> false
        else -> null
    }

/** The volume step was reached, also on another device. */
private val RoomCorrectionSession.underway: Boolean
    get() = (state != RoomCorrectionState.WAITING_FOR_MIC && state != RoomCorrectionState.READY) || phoneChecked ||
        liveLevel != null || checks.quiet != null || checks.level != null || spots.isNotEmpty()

/** Whether a countdown goes on once the session changes. */
private typealias CountdownRule = (before: RoomCorrectionSession, now: RoomCorrectionSession) -> Boolean

/** The noise of the volume step has given no reading yet. A session from before the noise can still arrive. */
private fun quietLasts(before: RoomCorrectionSession, now: RoomCorrectionSession): Boolean =
    if (now.state == RoomCorrectionState.LEVEL) {
        now.liveLevel == null
    } else {
        now.canMeasure && before.state != RoomCorrectionState.LEVEL
    }

/**
 * The spot counted down to can still start. A spot the analysis asks for again comes first, and the noise of the
 * volume step or a new volume needs the microphone check first.
 */
private fun sameSpotNext(before: RoomCorrectionSession, now: RoomCorrectionSession): Boolean =
    now.canMeasure && now.state != RoomCorrectionState.LEVEL && now.nextSpot == before.nextSpot &&
        (now.phoneChecked || !before.phoneChecked)

/** A measurement, or a result or a change of a saved correction not saved yet, which the screen offers to continue. */
private val RoomCorrectionSession.reopens: Boolean
    get() = measuring || state == RoomCorrectionState.RESULT
