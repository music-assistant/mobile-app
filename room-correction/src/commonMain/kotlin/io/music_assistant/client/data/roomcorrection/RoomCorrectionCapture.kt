package io.music_assistant.client.data.roomcorrection

import co.touchlab.kermit.Logger
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.authenticatedToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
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

/** [failure] is the server's error code or close reason, or one of this client's `*_FAILURE` codes. */
internal data class CaptureState(val failed: Boolean = false, val failure: String? = null)

/** Streams the microphone to the server for one session at a time, and only between [open] and [close]. */
internal class RoomCorrectionCapture(
    scope: CoroutineScope,
    private val apiClient: ServiceClient,
    private val microphone: MeasurementMicrophone,
    private val connect: suspend (url: String) -> CaptureLink,
) {
    private data class Target(val sessionId: String, val attempt: Int)

    private val log = Logger.withTag("RoomCorrection")
    private val target = MutableStateFlow<Target?>(null)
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
                    val outcome = capture(wanted.sessionId)
                    if (outcome is CaptureOutcome.Failed) {
                        _state.value = CaptureState(failed = true, failure = outcome.code)
                    }
                } finally {
                    _capturing.value = false
                }
            }
        }
    }

    fun open(sessionId: String) {
        target.update { current -> current?.takeIf { it.sessionId == sessionId } ?: Target(sessionId, 0) }
    }

    /** Starts the capture again after it failed. */
    fun reconnect() {
        target.update { it?.copy(attempt = it.attempt + 1) }
    }

    fun close() {
        target.value = null
    }

    private suspend fun capture(sessionId: String): CaptureOutcome {
        val (session, token) = apiClient.sessionState
            .mapNotNull { state -> state.authenticatedToken()?.let { state to it } }
            .first()
        val url = (session as? SessionState.Connected.Direct)?.connectionInfo?.let { "${it.wsUrl}$CAPTURE_PATH" }
            ?: return CaptureOutcome.Failed(NO_SERVER_FAILURE)
        return try {
            coroutineScope {
                val samples = Channel<MeasurementCapture.Samples>(Channel.UNLIMITED)
                val started = CompletableDeferred<Unit>()
                val recorder = launch {
                    try {
                        microphone.record().collect { capture ->
                            when (capture) {
                                MeasurementCapture.Started -> started.complete(Unit)
                                is MeasurementCapture.Samples -> samples.send(capture)
                            }
                        }
                        samples.close()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        samples.close(e)
                        started.completeExceptionally(e)
                    }
                }
                try {
                    started.await()
                    val hello = captureHelloMessage(sessionId, microphone.platform, microphone.model)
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
    }
}
