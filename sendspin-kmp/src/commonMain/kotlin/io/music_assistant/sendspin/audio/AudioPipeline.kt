package io.music_assistant.sendspin.audio

import co.touchlab.kermit.Logger
import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.AudioStatus
import io.music_assistant.sendspin.api.DecoderFactory
import io.music_assistant.sendspin.api.MonotonicClock
import io.music_assistant.sendspin.clock.ClockSync
import io.music_assistant.sendspin.wire.AudioChunk
import io.music_assistant.sendspin.wire.StreamStartPlayer
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlin.concurrent.Volatile

/** What the pipeline reports upward; the player maps these to [io.music_assistant.sendspin.api.PlayerEvent]. */
internal sealed interface AudioEvent {
    data object Started : AudioEvent
    data object Ended : AudioEvent
    data object Cleared : AudioEvent
    data object SinkDied : AudioEvent
    data object FocusLost : AudioEvent
    data object FocusRegained : AudioEvent
    data class DecoderFailed(val codec: String) : AudioEvent
    data class UnsupportedFormat(val codec: String) : AudioEvent
}

/** Whether the app silences the output. */
internal enum class Hold {
    Off,
    On,

    /** Still silent, and [Off] as soon as the stream that plays now is over. */
    UntilStreamEnds,
}

/**
 * The audio pipeline's control surface, driven from the session reader, plus
 * the state the [Scheduler] consumes on the audio thread.
 *
 * Reader-side calls never block: they update [stream], the [buffer], and wake
 * the scheduler. Rebuilds and sink work happen on the audio thread when it
 * sees a new [StreamState.generation]. The pipeline outlives connections: only
 * the player's teardown cancels [run].
 */
internal class AudioPipeline(
    sink: AudioSink,
    decoders: DecoderFactory,
    clockSync: ClockSync,
    private val clock: MonotonicClock,
    capacityBytes: Int,
) {
    internal data class StreamState(
        val phase: StreamPhase,
        /** The format of the chunks that arrive now; each buffered chunk keeps its own. */
        val format: StreamStartPlayer?,
        /** Bumped on every fresh start: the scheduler rebuilds decoder and sink. */
        val generation: Int,
        /** Bumped on every discontinuity: the scheduler flushes the sink and resets the decoder. */
        val flushGeneration: Int,
        /** Local time of the last discontinuity; the scheduler reports its setup cost against it. */
        val changedAtMicros: Long = 0L,
        val hold: Hold = Hold.Off,
    ) {
        /** The app holds the output: the sink stays paused and audio is discarded. */
        val held: Boolean get() = hold != Hold.Off

        /** Every change between silent and audible is a discontinuity, so it flushes. */
        fun withHold(next: Hold): StreamState {
            val hold = if (next == Hold.UntilStreamEnds && phase != StreamPhase.Playing) Hold.Off else next
            val flushes = if (held == (hold != Hold.Off)) 0 else 1
            return copy(hold = hold, flushGeneration = flushGeneration + flushes)
        }

        /** The stream that [Hold.UntilStreamEnds] waits for is over. */
        fun streamOver(): StreamState = if (hold == Hold.UntilStreamEnds) withHold(Hold.Off) else this
    }

    private val logger = Logger.withTag("Sendspin.AudioPipeline")
    internal val buffer = JitterBuffer(capacityBytes)
    internal val stream = MutableStateFlow(StreamState(StreamPhase.Idle, null, 0, 0))
    internal val wakeups = Channel<Unit>(Channel.CONFLATED)
    private val eventChannel = Channel<AudioEvent>(Channel.BUFFERED)
    private val decoderStage = DecoderStage(decoders)
    private val scheduler = Scheduler(this, sink, decoderStage, clockSync, clock)

    val events: Flow<AudioEvent> = eventChannel.receiveAsFlow()
    val status: StateFlow<AudioStatus> get() = scheduler.status

    val phase: StreamPhase get() = stream.value.phase

    @Volatile
    var userDelayMicros: Long = 0L

    var capacityBytes: Int
        get() = buffer.capacityBytes
        set(value) {
            buffer.capacityBytes = value
        }

    /** The audio loop. Run it on the audio dispatcher for the pipeline's whole life. */
    suspend fun run(): Nothing = scheduler.run()

    // --- Reader side ---

    fun onAudio(chunk: AudioChunk) {
        val state = stream.value
        if (state.phase != StreamPhase.Playing || state.held) return
        val format = state.format ?: return
        if (buffer.offer(chunk, format) != JitterBuffer.Offer.Stale) wakeups.trySend(Unit)
    }

    fun apply(action: StreamAction) {
        when (action) {
            is StreamAction.StartFresh -> startFresh(action.format)
            StreamAction.ResumeKeepBuffer -> {
                logger.i {
                    "Stream resume: gen=${stream.value.generation} " +
                        "kept=${buffer.size} chunks / ${buffer.byteCount / BYTES_PER_KB} KB"
                }
                stream.update { it.streamOver() }
                wakeups.trySend(Unit)
            }
            is StreamAction.Continue -> continueWith(action.format)

            StreamAction.End, StreamAction.Abort -> {
                stream.update {
                    it.streamOver().copy(phase = StreamPhase.Ended, flushGeneration = it.flushGeneration + 1)
                }
                buffer.clear(resetDedup = false)
                if (action == StreamAction.End) emit(AudioEvent.Ended)
                wakeups.trySend(Unit)
            }

            StreamAction.Clear -> {
                logDiscontinuity("clear")
                buffer.clear(resetDedup = true)
                stream.update { it.copy(flushGeneration = it.flushGeneration + 1, changedAtMicros = clock.nowMicros()) }
                emit(AudioEvent.Cleared)
                wakeups.trySend(Unit)
            }

            is StreamAction.ClearFrom -> {
                // The timeline continues: no flush, no decoder reset, and no stop for the app.
                val dropped = buffer.clearFrom(action.fromTimestampMicros)
                logger.i { "Stream clear from ${action.fromTimestampMicros}: discarded=$dropped chunks" }
                wakeups.trySend(Unit)
            }

            StreamAction.Ignore -> Unit
        }
    }

    /** The scheduler switches decoder, and sink if needed, at the first chunk in [format]. */
    private fun continueWith(format: StreamStartPlayer) {
        val previous = stream.value.format
        if (format == previous) return
        if (!decoderStage.supports(format.codec)) {
            // The spec forbids an unlisted format; the chunks that follow cannot be decoded.
            logger.w { "Ignoring in-place switch to unsupported codec ${format.codec}" }
            emit(AudioEvent.UnsupportedFormat(format.codec))
            return
        }
        logger.i { "Stream continue: $previous -> $format kept=${buffer.size} chunks" }
        stream.update { it.copy(format = format) }
        wakeups.trySend(Unit)
    }

    /**
     * Silences the output at once, without a server message. Both transitions
     * flush: on hold the queued audio is the timeline the app stopped, and on
     * release the decoder state is stale. The lifecycle runs on while held, so a
     * release plays the next audio the server sends.
     */
    fun hold(hold: Hold) {
        val before = stream.getAndUpdate { it.withHold(hold) }
        val after = before.withHold(hold)
        if (after.hold == before.hold) return
        logger.i { "Output hold: ${before.hold} -> ${after.hold}" }
        if (after.held == before.held) return
        buffer.clear(resetDedup = false)
        wakeups.trySend(Unit)
    }

    private fun startFresh(format: StreamStartPlayer) {
        if (!decoderStage.supports(format.codec)) {
            logger.w { "Ignoring stream with unsupported codec ${format.codec}" }
            emit(AudioEvent.UnsupportedFormat(format.codec))
            return
        }
        logDiscontinuity("start")
        // Admission opens here, before the sink and decoder exist: the server
        // front-loads the stream at ~25x realtime and those chunks are future audio.
        buffer.clear(resetDedup = true)
        stream.update {
            it.streamOver().copy(
                phase = StreamPhase.Playing,
                format = format,
                generation = it.generation + 1,
                changedAtMicros = clock.nowMicros(),
            )
        }
        wakeups.trySend(Unit)
    }

    /**
     * One line per discontinuity. The discarded count is audio the server sent
     * for the superseded timeline: on a skip burst it measures how much of the
     * pipe must drain before the next stream is heard.
     */
    private fun logDiscontinuity(kind: String) {
        val previous = stream.value
        val sinceMillis = if (previous.changedAtMicros == 0L) {
            -1L
        } else {
            (clock.nowMicros() - previous.changedAtMicros) / MICROS_PER_MILLI
        }
        logger.i {
            "Stream $kind: gen=${previous.generation} sincePreviousMs=$sinceMillis " +
                "discarded=${buffer.size} chunks / ${buffer.byteCount / BYTES_PER_KB} KB"
        }
    }

    /**
     * Sink-side failure reported by the scheduler: the stream is over. The first
     * report names the cause; a later one for the same stream (a call and a focus
     * loss, a native error and its dead write) changes nothing.
     */
    internal fun onSinkFailure(event: AudioEvent) {
        if (stream.value.phase != StreamPhase.Playing) return
        stream.update { it.streamOver().copy(phase = StreamPhase.Ended) }
        buffer.clear(resetDedup = false)
        emit(event)
    }

    internal fun emit(event: AudioEvent) {
        if (eventChannel.trySend(event).isFailure) logger.w { "Dropped audio event $event" }
    }

    private companion object {
        const val MICROS_PER_MILLI = 1_000L
        const val BYTES_PER_KB = 1_024
    }
}
