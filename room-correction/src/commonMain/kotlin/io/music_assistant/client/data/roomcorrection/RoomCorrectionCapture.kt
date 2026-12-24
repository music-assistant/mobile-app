package io.music_assistant.client.data.roomcorrection

import co.touchlab.kermit.Logger
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.authenticatedToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [failure] is the server's error code or close reason, or one of this client's `*_FAILURE` codes. [input] is the
 * input the latest recording runs on, null until it starts or where the platform does not tell it.
 */
internal data class CaptureState(
    val failed: Boolean = false,
    val failure: String? = null,
    val input: CaptureInput? = null,
) {
    /** A microphone connected to the phone records. */
    val connectedRecords: Boolean get() = !failed && input?.builtIn == false
}

/** A recording for [sessionId]. A [calibrated] one records from a microphone connected to the phone and never from its own. */
internal data class Recording(val sessionId: String, val calibrated: Boolean = false)

/** Streams the microphone to the server for one session at a time, and only between [open] and [close]. */
internal class RoomCorrectionCapture(
    scope: CoroutineScope,
    private val apiClient: ServiceClient,
    private val microphone: MeasurementMicrophone,
    private val connect: suspend (url: String) -> CaptureLink,
) {
    private data class Target(val recording: Recording, val attempt: Int)

    private val log = Logger.withTag("RoomCorrection")
    private val target = MutableStateFlow<Target?>(null)
    private val waiting = MutableStateFlow(false)
    private val _state = MutableStateFlow(CaptureState())
    val state: StateFlow<CaptureState> = _state.asStateFlow()
    private val _capturing = MutableStateFlow(false)

    /** True from the start of a capture until its microphone and its link are closed. */
    val capturing: StateFlow<Boolean> = _capturing.asStateFlow()

    init {
        scope.launch {
            // A capture ends with its cleanup done before the next one starts.
            target.collectLatest { wanted ->
                _state.value = CaptureState()
                wanted ?: return@collectLatest
                _capturing.value = true
                try {
                    val outcome = capture(wanted.recording)
                    if (outcome is CaptureOutcome.Failed) {
                        _state.update { it.copy(failed = true, failure = outcome.code) }
                    }
                } finally {
                    _capturing.value = false
                }
            }
        }
    }

    /**
     * With [waitForMicrophone], a calibrated recording that the phone's own microphone would make stays open unsent
     * until a microphone is connected. Without it, the recording ends with [BUILT_IN_MIC_FAILURE].
     */
    fun open(recording: Recording, waitForMicrophone: Boolean = false) {
        waiting.value = waitForMicrophone
        target.update { current -> current?.takeIf { it.recording == recording } ?: Target(recording, 0) }
    }

    /** Starts the capture again after it failed. */
    fun reconnect() {
        target.update { it?.copy(attempt = it.attempt + 1) }
    }

    fun close() {
        target.value = null
    }

    private suspend fun capture(wanted: Recording): CaptureOutcome {
        val (session, token) = apiClient.sessionState
            .mapNotNull { state -> state.authenticatedToken()?.let { state to it } }
            .first()
        val url = (session as? SessionState.Connected.Direct)?.connectionInfo?.let { "${it.wsUrl}$CAPTURE_PATH" }
            ?: return CaptureOutcome.Failed(NO_SERVER_FAILURE)
        return try {
            coroutineScope {
                val samples = Channel<MeasurementCapture.Samples>(Channel.UNLIMITED)
                val started = CompletableDeferred<Unit>()
                // The platform can need a moment to tell the input.
                val input = CompletableDeferred<CaptureInput>()
                val recorder = launch {
                    try {
                        microphone.record(wanted.calibrated).collect { capture ->
                            when (capture) {
                                is MeasurementCapture.Started -> {
                                    _state.update { it.copy(input = capture.input) }
                                    capture.input?.let(input::complete)
                                    started.complete(Unit)
                                }

                                is MeasurementCapture.InputKnown -> {
                                    _state.update { it.copy(input = capture.input) }
                                    input.complete(capture.input)
                                }

                                is MeasurementCapture.Samples -> samples.send(capture)
                            }
                        }
                        samples.close()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        samples.close(e)
                        started.completeExceptionally(e)
                        input.completeExceptionally(e)
                    }
                }
                try {
                    started.await()
                    if (wanted.calibrated && withTimeoutOrNull(INPUT_WAIT_MS) { input.await() }?.builtIn != false) {
                        _state.update { it.copy(failed = true, failure = BUILT_IN_MIC_FAILURE) }
                        // Connecting a microphone ends the unsent recording with a route change.
                        if (waiting.value) samples.consumeEach { }
                        return@coroutineScope CaptureOutcome.Failed(BUILT_IN_MIC_FAILURE)
                    }
                    val hello = captureHelloMessage(wanted.sessionId, microphone.platform, microphone.model)
                    val link = try {
                        connect(url)
                    } catch (e: Exception) {
                        // As in runCapture: a cancellation that is not ours is a lost connection.
                        if (e is CancellationException) ensureActive()
                        log.e(e) { "Capture link did not open" }
                        return@coroutineScope CaptureOutcome.Failed(LINK_FAILURE)
                    }
                    runCapture(link, token, hello, samples)
                } finally {
                    recorder.cancel()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.e(e) { "Capture failed" }
            CaptureOutcome.Failed((e as? MicrophoneFailure)?.code ?: MICROPHONE_STOPPED_FAILURE)
        }
    }

    companion object {
        /** The app reaches the server over a remote connection, which cannot carry the microphone. */
        const val NO_SERVER_FAILURE = "no_server"
        private const val CAPTURE_PATH = "/room_correction/capture"
        private const val INPUT_WAIT_MS = 2_000L
    }
}
