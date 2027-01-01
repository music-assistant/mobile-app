package io.music_assistant.sendspin.audio

import co.touchlab.kermit.Logger
import io.music_assistant.sendspin.api.AudioPhase
import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.AudioStatus
import io.music_assistant.sendspin.api.MonotonicClock
import io.music_assistant.sendspin.api.SinkEvent
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import io.music_assistant.sendspin.api.SinkPosition
import io.music_assistant.sendspin.clock.ClockSync
import io.music_assistant.sendspin.wire.AudioChunk
import io.music_assistant.sendspin.wire.StreamStartPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlin.math.abs

/**
 * The audio thread: decodes chunks and feeds the sink so that each chunk plays
 * at `serverTime -> localTime + userDelay`.
 *
 * With sink position feedback, the chunk's expected play time is `now + audio
 * queued in the sink + output latency`. The difference to its target is
 * corrected by inserting silence (early), trimming or dropping (late), or a
 * gentle resample inside the tolerance band. The sink's own buffer is the
 * write-ahead cushion: writes block at the hardware rate, which paces the loop.
 * Without feedback (iOS), scheduling is open loop: wait until due, write even when
 * late. The native queue holds far more than any stall, and the local player is never
 * grouped, so a late drop would only cut audio that still plays in sequence.
 * A pass-through decoder (`outputCodec != PCM`, the sink decodes) forces open
 * loop too: the bytes are opaque, so they cannot be trimmed, padded or resampled.
 *
 * An in-place `stream/start` changes the format at a chunk boundary: the decoder
 * switches at the first chunk tagged with the new format. A switch that keeps the
 * sink format is gapless. Another sink format rebuilds the sink after the old audio
 * was heard, so the gap is the sink build time.
 *
 * Only this coroutine touches the sink handle and the decoder.
 */
internal class Scheduler(
    private val pipeline: AudioPipeline,
    private val sink: AudioSink,
    private val decoder: DecoderStage,
    private val clockSync: ClockSync,
    private val clock: MonotonicClock,
) {
    private val logger = Logger.withTag("Sendspin.AudioScheduler")

    /** The periodic drift summary only, so one tag filters a long session down to it. */
    private val driftLogger = Logger.withTag("Sendspin.Drift")
    private val _status = MutableStateFlow(AudioStatus.IDLE)
    val status: StateFlow<AudioStatus> = _status

    private var handle: SinkHandle? = null
    private var handleEvents: Job? = null
    private var format: SinkFormat? = null

    /** The stream format the open decoder decodes. */
    private var decoderFormat: StreamStartPlayer? = null

    /** The sink format to switch to once the open sink has played out. */
    private var pendingSink: SinkFormat? = null
    private var corrector: DriftCorrector? = null

    /** Ramps up the audio that follows silence: a seek lands in the middle of a wave. */
    private var fadeIn: FadeIn? = null
    private var openGeneration = -1
    private var seenFlush = 0
    private var framesWritten = 0L
    private var played = false
    private var lateDrops = 0L
    private var lateMicros = 0L
    private var insertedSilenceMicros = 0L
    private var underruns = 0

    /** Audio content cut by late drops and trims: each microsecond moves playback ahead of the server timeline. */
    private var skippedMicros = 0L

    /** Net content the corrector removed (negative: added); same direction as [skippedMicros]. */
    private var resampledMicros = 0L
    private var flushes = 0
    private var driftReportAtMicros = 0L

    /** [JitterBuffer.evicted] when this stream's sink opened; the stats report the difference. */
    private var evictedAtOpen = 0L
    private var correctionLogs = 0
    private var lastWriteMicros = 0L
    private var clockWaitSinceMicros: Long? = null

    /** Lead of the chunk being written, for the first-audio report. */
    private var lastLeadMicros = 0L

    /** The lead averaged over [LEAD_SMOOTHING_MICROS]; null at the start of a continuous run. */
    private var smoothedLeadMicros: Double? = null

    suspend fun run(): Nothing = coroutineScope {
        try {
            // The sink-event collectors share this thread. While the device keeps accepting audio,
            // a step never suspends, so it yields to let a focus loss end the stream.
            while (true) {
                step(this)
                yield()
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        } finally {
            closeSink()
            decoder.close()
        }
    }

    private suspend fun step(scope: kotlinx.coroutines.CoroutineScope) {
        val state = pipeline.stream.value
        if (state.flushGeneration != seenFlush) {
            seenFlush = state.flushGeneration
            handle?.let {
                it.pause()
                it.flush()
                if (state.phase == StreamPhase.Playing && !state.held) it.resume()
            }
            // Queued codec frames belong to the discarded timeline.
            decoder.reset()
            framesWritten = 0
            played = false // the next write is a new start: the app must be told again
            flushes++
            fadeIn?.start()
            restartCorrection()
        }
        when {
            state.phase != StreamPhase.Playing || state.held -> {
                publish(AudioPhase.Idle, starved = false)
                pipeline.wakeups.receive()
            }

            else -> {
                if (state.generation != openGeneration) reopen(state, scope)
                if (handle == null) {
                    pipeline.wakeups.receive()
                    return
                }
                val head = pipeline.buffer.peek()
                val phase = if (played) AudioPhase.Playing else AudioPhase.Buffering
                if (head == null) {
                    publish(phase, starved = played)
                    pipeline.wakeups.receive()
                    return
                }
                // Audio is queued (even if not due yet): a stale starved flag must not survive.
                if (_status.value.starved) publish(phase, starved = false)
                if (!switchFormat(head, scope)) return
                if (play(head.chunk)) pipeline.buffer.pollIf(head)
            }
        }
    }

    private fun reopen(state: AudioPipeline.StreamState, scope: kotlinx.coroutines.CoroutineScope) {
        closeSink()
        pendingSink = null
        val streamFormat = state.format ?: return
        val pcmFormat = openDecoder(streamFormat) ?: return
        if (!openSink(pcmFormat, state.generation, scope)) return
        openGeneration = state.generation
        played = false
        lateDrops = 0
        lateMicros = 0
        insertedSilenceMicros = 0
        underruns = 0
        skippedMicros = 0
        resampledMicros = 0
        flushes = 0
        driftReportAtMicros = clock.nowMicros()
        evictedAtOpen = pipeline.buffer.evicted
        correctionLogs = 0
        lastWriteMicros = 0L
        publish(AudioPhase.Buffering, starved = false)
    }

    /**
     * Prepares the decoder and the sink for [head]. Returns false while the open sink still
     * plays the previous format: the chunk waits, undecoded. The switch keeps `played`, so
     * the app sees no new start for a track change inside the stream.
     */
    private suspend fun switchFormat(head: QueuedChunk, scope: kotlinx.coroutines.CoroutineScope): Boolean {
        if (head.format != decoderFormat) {
            val current = format ?: return false
            val next = openDecoder(head.format) ?: return false
            pendingSink = next.takeUnless { it.feedsSameSinkAs(current) }
            logger.i { "Format switch to ${head.format}: sinkRebuild=${pendingSink != null}" }
        }
        val pending = pendingSink ?: return true
        // The chunks before [head] end where it starts: closing the sink earlier cuts them.
        val untilHeard = clockSync.toLocalMicros(head.chunk.timestampMicros)
            ?.plus(pipeline.userDelayMicros)
            ?.minus(clock.nowMicros())
            ?: 0L
        if (played && untilHeard > 0) {
            waitOrWake(untilHeard)
            return false
        }
        val startedAt = clock.nowMicros()
        closeSink()
        pendingSink = null
        if (!openSink(pending, openGeneration, scope)) return false
        logger.i { "Format switch: sink rebuilt in ${(clock.nowMicros() - startedAt) / MICROS_PER_MILLI} ms" }
        return true
    }

    /** Opens the decoder for [streamFormat] and returns the format it gives the sink; null ends the stream. */
    private fun openDecoder(streamFormat: StreamStartPlayer): SinkFormat? = try {
        decoder.open(streamFormat).also { decoderFormat = streamFormat }
    } catch (e: Exception) {
        logger.e(e) { "Decoder open failed for ${streamFormat.codec}" }
        decoderFormat = null
        pipeline.onSinkFailure(AudioEvent.DecoderFailed(streamFormat.codec))
        null
    }

    /** Opens a sink for [pcmFormat]; false ends the stream. The sink's events belong to [generation]. */
    private fun openSink(pcmFormat: SinkFormat, generation: Int, scope: kotlinx.coroutines.CoroutineScope): Boolean {
        val opened = try {
            sink.open(pcmFormat)
        } catch (e: Exception) {
            logger.e(e) { "Sink open failed" }
            decoder.close()
            decoderFormat = null
            pipeline.onSinkFailure(AudioEvent.SinkDied)
            return false
        }
        handle = opened
        format = pcmFormat
        corrector = if (pcmFormat.isPcm) DriftCorrector(pcmFormat.channels, pcmFormat.bitDepth / BITS_PER_BYTE) else null
        fadeIn = if (pcmFormat.isPcm) FadeIn(pcmFormat).apply { start() } else null
        restartCorrection()
        framesWritten = 0
        // The collector lives with this handle, not with the scheduler, and an event that
        // belongs to this stream must never end a later one. A regain ends nothing: it passes,
        // because a stream/start while held moves the generation before this handle closes.
        handleEvents = scope.launch {
            opened.events.collect { event ->
                val stale = pipeline.stream.value.generation != generation
                if (stale && event != SinkEvent.FocusRegained) return@collect
                when (event) {
                    SinkEvent.FocusLost -> pipeline.onSinkFailure(AudioEvent.FocusLost)
                    SinkEvent.FocusRegained -> pipeline.emit(AudioEvent.FocusRegained)
                    SinkEvent.Died -> pipeline.onSinkFailure(AudioEvent.SinkDied)
                    SinkEvent.RouteChanged -> logger.i { "Audio route changed" }
                }
                pipeline.wakeups.trySend(Unit)
            }
        }
        return true
    }

    /** A decoded PCM stream goes into the same sink whatever its codec header; opaque bytes need theirs. */
    private fun SinkFormat.feedsSameSinkAs(other: SinkFormat): Boolean = if (isPcm && other.isPcm) {
        copy(codecHeaderBase64 = null) == other.copy(codecHeaderBase64 = null)
    } else {
        this == other
    }

    /**
     * Returns true when [chunk] was consumed (played or dropped); false to retry later.
     *
     * Every "retry later" exit happens before the decode: decoders are stateful
     * (Opus advances per call, MediaCodec queues the frame), so a chunk is decoded
     * exactly once, on the iteration that consumes it.
     */
    private suspend fun play(chunk: AudioChunk): Boolean {
        val out = handle ?: return false
        val fmt = format ?: return false
        checkUnderruns(out)
        val target = clockSync.toLocalMicros(chunk.timestampMicros)?.plus(pipeline.userDelayMicros)
        lastLeadMicros = 0L
        if (target == null) {
            // No clock estimate yet (first probe burst pending): hold the chunk briefly
            // rather than dump the server's lead-in into the sink; give up after a bound.
            val since = clockWaitSinceMicros ?: clock.nowMicros().also { clockWaitSinceMicros = it }
            if (clock.nowMicros() - since < CLOCK_WAIT_MICROS) {
                waitOrWake(CLOCK_POLL_MICROS)
                return false
            }
            return decodeAndWrite(out, chunk)
        }
        clockWaitSinceMicros = null
        // Opaque (natively decoded) bytes cannot be trimmed, padded, or resampled: open loop only.
        val opaque = !fmt.isPcm
        val position = if (opaque) null else out.position()
        val latency = out.latencyMicros ?: 0L
        val queuedMicros = position?.let { queuedMicros(it, fmt) } ?: 0L
        val lead = target - (clock.nowMicros() + queuedMicros + latency)
        lastLeadMicros = lead

        if (position == null) {
            // Open loop: no feedback, so the wall clock is the only reference.
            if (lead > SOFT_TOLERANCE_MICROS) {
                waitOrWake(lead)
                return false
            }
            if (lead < -HARD_TOLERANCE_MICROS) logCorrection("late", lead, queuedMicros, position)
            return decodeAndWrite(out, chunk)
        }
        if (lead < -HARD_TOLERANCE_MICROS) {
            val late = -lead
            lateDrops++
            lateMicros += late
            logCorrection("late", lead, queuedMicros, position)
            val pcm = decode(chunk) ?: return true
            val blockMicros = framesToMicros((pcm.size / fmt.bytesPerFrame).toLong(), fmt)
            if (late >= blockMicros) {
                skippedMicros += blockMicros
                return true // whole chunk is in the past
            }
            skippedMicros += late
            val skip = microsToBytes(late, fmt)
            restartCorrection() // the trim is a deliberate gap: no interpolation across it
            return write(out, pcm, skip, pcm.size - skip)
        }
        if (lead > MAX_SILENCE_MICROS) {
            waitOrWake(lead - MAX_SILENCE_MICROS)
            return false
        }
        val pcm = decode(chunk) ?: return true
        return when {
            lead > HARD_TOLERANCE_MICROS -> {
                // The first write after an open or a flush is the alignment, not a correction.
                if (played) {
                    insertedSilenceMicros += lead
                    logCorrection("early", lead, queuedMicros, position)
                }
                restartCorrection() // the silence is a deliberate gap: no interpolation across it
                val padded = write(out, ByteArray(microsToBytes(lead, fmt)))
                fadeIn?.start() // after the silence, which would use up the ramp
                padded && write(out, pcm)
            }

            else -> {
                // Inside the tolerance band too: the corrector carries the last frame of the previous
                // block, so every block of a continuous run goes through it, even with nothing to correct.
                val blockMicros = framesToMicros((pcm.size / fmt.bytesPerFrame).toLong(), fmt)
                val drift = correctionMicros(lead, blockMicros)
                val corrected = corrector?.correct(pcm, driftMicros = drift, blockMicros = blockMicros) ?: pcm
                resampledMicros += framesToMicros(((pcm.size - corrected.size) / fmt.bytesPerFrame).toLong(), fmt)
                write(out, corrected)
            }
        }
    }

    /**
     * The share of [lead] to correct in this block. One lead reading is noisy by several ms (the head
     * moves in mixer-period steps, the clock estimate jumps on each probe burst), while the drift to
     * correct changes over seconds. So the decision uses the smoothed lead, and the correction is
     * proportional to it: a full correction takes [CORRECTION_HORIZON_MICROS], at four smoothing time
     * constants so that the loop settles without overshoot.
     */
    private fun correctionMicros(lead: Long, blockMicros: Long): Long {
        val previous = smoothedLeadMicros ?: lead.toDouble()
        val smoothed = previous + (lead - previous) * blockMicros / (LEAD_SMOOTHING_MICROS + blockMicros)
        smoothedLeadMicros = smoothed
        if (abs(smoothed) <= SOFT_TOLERANCE_MICROS) return 0L
        return (-smoothed * blockMicros / CORRECTION_HORIZON_MICROS).toLong()
    }

    private fun restartCorrection() {
        corrector?.reset()
        smoothedLeadMicros = null
    }

    private suspend fun decodeAndWrite(out: SinkHandle, chunk: AudioChunk): Boolean {
        val pcm = decode(chunk) ?: return true
        return write(out, pcm)
    }

    /** PCM for [chunk], or null when the chunk is dropped for a decode failure (the stream ends at the limit). */
    private fun decode(chunk: AudioChunk): ByteArray? {
        val pcm = decoder.decode(chunk)
        if (pcm == null && decoder.consecutiveFailures >= DECODER_FAILURE_LIMIT) {
            pipeline.onSinkFailure(AudioEvent.DecoderFailed(pipeline.stream.value.format?.codec ?: "?"))
        }
        return pcm
    }

    /** Waits up to [micros], but wakes early on any stream change or new chunk. */
    private suspend fun waitOrWake(micros: Long) {
        withTimeoutOrNull((micros / MICROS_PER_MILLI).coerceAtLeast(1)) { pipeline.wakeups.receive() }
    }

    private fun write(out: SinkHandle, pcm: ByteArray, offset: Int = 0, length: Int = pcm.size): Boolean {
        val fmt = format ?: return false
        checkLoopGap()
        fadeIn?.apply(pcm, offset, length)
        var at = offset
        val end = offset + length
        while (at < end) {
            // The contract has no zero: a sink that accepts nothing is dead.
            val written = out.write(pcm, at, end - at)
            if (written <= 0) {
                logger.w { "Sink write returned $written" }
                pipeline.onSinkFailure(AudioEvent.SinkDied)
                return true
            }
            at += written
        }
        if (fmt.isPcm) framesWritten += length / fmt.bytesPerFrame
        lastWriteMicros = clock.nowMicros()
        if (!played && length > 0) {
            played = true
            reportFirstAudio()
            pipeline.emit(AudioEvent.Started)
        }
        publish(AudioPhase.Playing, starved = false)
        reportDrift()
        return true
    }

    /**
     * Once a minute while audio flows: the totals since the sink opened that move playback against the
     * server timeline. `aheadMs` is content cut minus silence added; a value that grows over a long
     * session means the client skipped audio. A flat `aheadMs` with a moving `offsetUs` points at the clock.
     */
    private fun reportDrift() {
        val now = clock.nowMicros()
        if (now - driftReportAtMicros < DRIFT_REPORT_INTERVAL_MICROS) return
        driftReportAtMicros = now
        val estimate = clockSync.snapshot()
        val aheadMicros = skippedMicros + resampledMicros - insertedSilenceMicros
        driftLogger.i {
            "gen=$openGeneration aheadMs=${aheadMicros / MICROS_PER_MILLI} " +
                "skippedMs=${skippedMicros / MICROS_PER_MILLI} lateDrops=$lateDrops " +
                "resampledMs=${resampledMicros / MICROS_PER_MILLI} " +
                "silenceMs=${insertedSilenceMicros / MICROS_PER_MILLI} " +
                "smoothedLeadMs=${smoothedLeadMicros?.let { (it / MICROS_PER_MILLI).toLong() }} " +
                "flushes=$flushes underruns=$underruns evictions=${pipeline.buffer.evicted - evictedAtOpen} " +
                "offsetUs=${estimate?.offsetMicros?.toLong()} " +
                "driftPpm=${estimate?.driftPerMicro?.times(MICROS_PER_SECOND)} clock=${clockSync.quality()}"
        }
    }

    /** One line per hard correction, capped per stream: every input of the lead it acted on. */
    private fun logCorrection(kind: String, lead: Long, queuedMicros: Long, position: SinkPosition?) {
        if (correctionLogs++ >= MAX_CORRECTION_LOGS) return
        val estimate = clockSync.snapshot()
        logger.w {
            "Correction $kind: leadMs=${lead / MICROS_PER_MILLI} queuedMs=${queuedMicros / MICROS_PER_MILLI} " +
                "head=${position?.framesPlayed} written=$framesWritten sinceWriteMs=${sinceWriteMillis()} " +
                "underruns=$underruns offsetUs=${estimate?.offsetMicros?.toLong()} " +
                "driftPpm=${estimate?.driftPerMicro?.times(MICROS_PER_SECOND)} clockSamples=${estimate?.samples} " +
                "clock=${clockSync.quality()}"
        }
    }

    /** A sink underrun is audible by itself; the gap since the last write tells a stalled feeder from a slow sink. */
    private fun checkUnderruns(out: SinkHandle) {
        val count = out.underrunCount()
        if (count <= underruns) return
        if (correctionLogs++ < MAX_CORRECTION_LOGS) {
            logger.w { "Sink underrun: +${count - underruns} total=$count sinceWriteMs=${sinceWriteMillis()}" }
        }
        underruns = count
    }

    /**
     * A long gap between writes while playing means the feeder stalled (thread starved,
     * decoder or data late), as opposed to a glitch below the sink that the loop cannot see.
     */
    private fun checkLoopGap() {
        val gapMillis = sinceWriteMillis()
        if (!played || gapMillis < LOOP_GAP_LOG_MILLIS) return
        if (correctionLogs++ < MAX_CORRECTION_LOGS) {
            logger.w { "Audio loop gap: sinceWriteMs=$gapMillis bufferedMs=${pipeline.buffer.spanMicros / MICROS_PER_MILLI}" }
        }
    }

    private fun sinceWriteMillis(): Long =
        if (lastWriteMicros == 0L) -1L else (clock.nowMicros() - lastWriteMicros) / MICROS_PER_MILLI

    /** One line per stream start: what the sink build and the first chunk cost. */
    private fun reportFirstAudio() {
        val state = pipeline.stream.value
        val setupMillis = if (state.changedAtMicros == 0L) {
            -1L
        } else {
            (clock.nowMicros() - state.changedAtMicros) / MICROS_PER_MILLI
        }
        logger.i {
            "First audio: gen=${state.generation} setupMs=$setupMillis " +
                "leadMs=${lastLeadMicros / MICROS_PER_MILLI} lateDrops=$lateDrops " +
                "lateMs=${lateMicros / MICROS_PER_MILLI} clock=${clockSync.quality()}"
        }
    }

    private fun queuedMicros(position: io.music_assistant.sendspin.api.SinkPosition, fmt: SinkFormat): Long {
        val playedByNow = position.framesPlayed + microsToFrames(clock.nowMicros() - position.atMicros, fmt)
        return framesToMicros((framesWritten - playedByNow).coerceAtLeast(0L), fmt)
    }

    private fun publish(phase: AudioPhase, starved: Boolean) {
        val bufferedMs = (pipeline.buffer.spanMicros / MICROS_PER_MILLI).toInt()
        _status.update { AudioStatus(phase, bufferedMs, starved) }
    }

    private fun closeSink() {
        handleEvents?.cancel()
        handleEvents = null
        try {
            handle?.close()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.w { "Sink close failed: ${e.message}" }
        }
        handle = null
        val evictions = pipeline.buffer.evicted - evictedAtOpen
        if (lateDrops > 0 || insertedSilenceMicros > 0 || underruns > 0 || evictions > 0) {
            logger.w {
                "Stream stats: lateDrops=$lateDrops lateMs=${lateMicros / MICROS_PER_MILLI} " +
                    "insertedSilenceMs=${insertedSilenceMicros / MICROS_PER_MILLI} underruns=$underruns " +
                    "evictions=$evictions"
            }
        }
    }

    private fun framesToMicros(frames: Long, fmt: SinkFormat): Long = frames * MICROS_PER_SECOND / fmt.sampleRate

    private fun microsToFrames(micros: Long, fmt: SinkFormat): Long = micros * fmt.sampleRate / MICROS_PER_SECOND

    private fun microsToBytes(micros: Long, fmt: SinkFormat): Int = (microsToFrames(micros, fmt) * fmt.bytesPerFrame).toInt()

    private companion object {
        /** Below this smoothed lead, do nothing. */
        const val SOFT_TOLERANCE_MICROS = 2_000L

        /** Time constant of the lead average: well above the reading noise, well below the drift. */
        const val LEAD_SMOOTHING_MICROS = 1_000_000L

        /** Time to correct the whole smoothed lead; four time constants is critical damping. */
        const val CORRECTION_HORIZON_MICROS = 4 * LEAD_SMOOTHING_MICROS

        /** Between soft and hard, resample; beyond, insert silence or drop. */
        const val HARD_TOLERANCE_MICROS = 40_000L

        /** Largest silence written in one go; larger leads wait instead. */
        const val MAX_SILENCE_MICROS = 200_000L

        const val DECODER_FAILURE_LIMIT = 5

        /** Correction and underrun lines per stream; the stream stats line keeps the totals. */
        const val MAX_CORRECTION_LOGS = 30

        /** Writes normally return a block (~100 ms) apart; well beyond that the feeder stalled. */
        const val LOOP_GAP_LOG_MILLIS = 150L

        /** One drift summary a minute: a long session stays readable. */
        const val DRIFT_REPORT_INTERVAL_MICROS = 60_000_000L
        const val BITS_PER_BYTE = 8
        const val MICROS_PER_SECOND = 1_000_000L
        const val MICROS_PER_MILLI = 1_000L

        /** How long a chunk may wait for the first clock estimate. */
        const val CLOCK_WAIT_MICROS = 3_000_000L
        const val CLOCK_POLL_MICROS = 50_000L

        /** How long a dead write waits for the sink's own event to explain it. */
    }
}
