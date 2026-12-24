package io.music_assistant.client.data.roomcorrection

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

internal sealed interface CaptureOutcome {
    data object Done : CaptureOutcome

    /** [code] is the server's error code or close reason, or one of this client's `*_FAILURE` codes. */
    data class Failed(val code: String?) : CaptureOutcome
}

internal const val NO_READY_FAILURE = "no_ready"
internal const val MICROPHONE_STOPPED_FAILURE = "microphone_stopped"
internal const val LINK_FAILURE = "link_failed"

/** Another capture client connected to the session, which makes the server close this one without a word. */
internal const val TAKEN_OVER_FAILURE = "taken_over"

/** The server's close reasons that have a text of their own. */
internal const val TOO_MANY_CLIENTS_REASON = "Too many capture clients"
internal const val NOT_ALLOWED_REASON = "Not allowed to change player settings"

/** Sends auth, [hello] and then [samples] from `ready` on over [link] until the capture ends, and closes it. */
internal suspend fun runCapture(
    link: CaptureLink,
    token: String,
    hello: String,
    samples: ReceiveChannel<MeasurementCapture.Samples>,
): CaptureOutcome = coroutineScope {
    val ready = CompletableDeferred<Unit>()
    val outcome = CompletableDeferred<CaptureOutcome>()
    val heard = Channel<Unit>(Channel.CONFLATED)

    val receiving = launch {
        try {
            link.inbound.collect { message ->
                heard.trySend(Unit)
                when (message) {
                    is CaptureInbound.Text -> when (val parsed = parseCaptureMessage(message.text)) {
                        CaptureServerMessage.Ready -> ready.complete(Unit)
                        CaptureServerMessage.Done -> outcome.complete(CaptureOutcome.Done)
                        is CaptureServerMessage.Error -> outcome.complete(CaptureOutcome.Failed(parsed.code))
                        null -> Unit
                    }

                    is CaptureInbound.Closed -> {
                        val reason = message.reason?.takeIf { it.isNotBlank() }
                        val takenOver = reason == null && ready.isCompleted && message.code == NORMAL_CLOSE
                        outcome.complete(CaptureOutcome.Failed(if (takenOver) TAKEN_OVER_FAILURE else reason))
                    }
                }
            }
        } catch (e: Exception) {
            // Ktor ends a dead Darwin socket with a CancellationException, here and in a send. Only the cancellation of
            // this job ends it, any other one is a lost connection.
            if (e is CancellationException) ensureActive()
            log.w(e) { "Capture link broke" }
            outcome.complete(CaptureOutcome.Failed(LINK_FAILURE))
        }
        outcome.complete(CaptureOutcome.Failed(LINK_FAILURE))
    }
    launch {
        ready.await()
        // The server answers the audio with level messages, so a silent server is one the connection lost.
        do {
            val heardAgain = withTimeoutOrNull(SILENT_LINK_TIMEOUT) { heard.receive() }
        } while (heardAgain != null)
        outcome.complete(CaptureOutcome.Failed(LINK_FAILURE))
    }
    launch {
        suspend fun fail(code: String) {
            link.sendText(captureErrorMessage(code))
            outcome.complete(CaptureOutcome.Failed(code))
        }
        try {
            link.sendText(captureAuthMessage(token))
            link.sendText(hello)
            withTimeoutOrNull(HANDSHAKE_TIMEOUT) { ready.await() } ?: run {
                fail(NO_READY_FAILURE)
                return@launch
            }
            // The server's timeline starts at ready, so audio recorded before it is dropped.
            do {
                val dropped = samples.tryReceive()
            } while (dropped.isSuccess)
            while (true) {
                val received = samples.receiveCatching()
                val chunk = received.getOrNull() ?: run {
                    val cause = received.exceptionOrNull()
                    cause?.let { log.w(it) { "Microphone failed" } }
                    fail((cause as? MicrophoneFailure)?.code ?: MICROPHONE_STOPPED_FAILURE)
                    return@launch
                }
                link.sendBinary(chunk.toFrame())
            }
        } catch (e: Exception) {
            if (e is CancellationException) ensureActive()
            log.w(e) { "Capture link failed" }
            // A send fails once the server closed the link, and the close that follows carries the reason.
            withTimeoutOrNull(CLOSE_REASON_TIMEOUT) { receiving.join() }
            outcome.complete(CaptureOutcome.Failed(LINK_FAILURE))
        }
    }

    try {
        outcome.await()
    } finally {
        coroutineContext.cancelChildren()
        // A lost connection can keep the close from ever returning.
        withContext(NonCancellable) { withTimeoutOrNull(CLOSE_TIMEOUT) { runCatching { link.close() } } }
    }
}

private val HANDSHAKE_TIMEOUT = 15.seconds
private val CLOSE_REASON_TIMEOUT = 2.seconds
private val CLOSE_TIMEOUT = 2.seconds

// Longer than the 10 s the server waits for audio before it gives a recording up.
private val SILENT_LINK_TIMEOUT = 12.seconds
private const val NORMAL_CLOSE: Short = 1000
private val log = Logger.withTag("RoomCorrection")
