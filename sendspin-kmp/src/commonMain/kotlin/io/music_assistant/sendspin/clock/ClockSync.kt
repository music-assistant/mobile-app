package io.music_assistant.sendspin.clock

import co.touchlab.kermit.Logger
import io.music_assistant.sendspin.api.ClockQuality
import io.music_assistant.sendspin.api.MonotonicClock
import io.music_assistant.sendspin.wire.ServerTimePayload
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Server-time estimate shared between the session reader (replies), the probe
 * loop (bursts), and the audio thread (conversions). Replies of one burst are
 * collected, and a valid burst feeds the filter with the one that has the lowest
 * `max_error`; the audio thread reads an immutable snapshot without taking the lock.
 */
internal class ClockSync(private val clock: MonotonicClock) {
    private val logger = Logger.withTag("Sendspin.ClockSync")
    private val lock = SynchronizedObject()
    private val filter = ClockFilter()
    private val burst = ArrayList<ClockSample>()
    private val _replies = MutableStateFlow(0)

    /** Replies received so far; the probe loop waits on it before sending the next probe. */
    val replies: StateFlow<Int> = _replies.asStateFlow()

    @Volatile
    private var estimate: ClockFilter.Estimate? = null

    @Volatile
    private var lastAcceptedMicros = 0L

    /** A `server/time` reply. [receivedAtMicros] is its transport receive time; null takes the time now. */
    fun onReply(payload: ServerTimePayload, receivedAtMicros: Long? = null) {
        val t4 = receivedAtMicros ?: clock.nowMicros()
        val sample = ClockSample(payload.clientTransmitted, payload.serverReceived, payload.serverTransmitted, t4)
        synchronized(lock) { burst += sample }
        _replies.update { it + 1 }
    }

    /**
     * Closes the current burst. A [valid] burst (every probe answered in time) feeds its best
     * sample; the spec lets only such a burst feed the filter. A reply the filter would discard
     * (`max_error <= 0`) cannot be the best one. Returns the reply count, for the liveness watchdog.
     */
    fun endBurst(valid: Boolean): Int = synchronized(lock) {
        val best = burst.filter { it.maxError > 0 }.minByOrNull { it.maxError }.takeIf { valid }
        val count = burst.size
        burst.clear()
        if (best != null) {
            val before = estimate
            if (filter.update(best)) {
                val after = filter.estimate()
                estimate = after
                lastAcceptedMicros = best.t4
                logStep(before, after, best)
            } else {
                logger.i { "Clock sample discarded: rttUs=${best.rtt} t4=${best.t4}" }
            }
        }
        count
    }

    /** Re-seeds and large steps only: each moves every chunk target at once. */
    private fun logStep(before: ClockFilter.Estimate?, after: ClockFilter.Estimate?, sample: ClockSample) {
        if (before == null || after == null) return
        val stepMicros = (after.offsetAt(sample.t4) - before.offsetAt(sample.t4)).toLong()
        val reseeded = after.samples == 1
        if (!reseeded && abs(stepMicros) < STEP_LOG_MICROS) return
        logger.w {
            "Clock ${if (reseeded) "re-seeded" else "step"}: stepUs=$stepMicros rttMs=${sample.rtt / MICROS_PER_MILLI} " +
                "rttMinMs=${after.rttMinMicros / MICROS_PER_MILLI} samples=${before.samples}"
        }
    }

    /** One accepted sample. The spec needs a filter count of at least 1 before the initial `client/state`. */
    val isSynced: Boolean get() = estimate != null

    /** Converts a server timestamp to local time, or null before the first burst. */
    fun toLocalMicros(serverMicros: Long): Long? = estimate?.toLocalMicros(serverMicros)

    /** Converts a local time to server time (the spec's `compute_server_time`), or null before the first burst. */
    fun toServerMicros(localMicros: Long): Long? =
        estimate?.let { localMicros + it.offsetAt(localMicros).roundToLong() }

    fun quality(nowMicros: Long = clock.nowMicros()): ClockQuality {
        val current = estimate ?: return ClockQuality.Lost
        return when {
            nowMicros - lastAcceptedMicros > LOST_AFTER_MICROS -> ClockQuality.Lost
            current.rttMinMicros > DEGRADED_RTT_MICROS -> ClockQuality.Degraded
            else -> ClockQuality.Good
        }
    }

    /** Diagnostics only. */
    fun snapshot(): ClockFilter.Estimate? = estimate

    private companion object {
        const val DEGRADED_RTT_MICROS = 50_000L
        const val LOST_AFTER_MICROS = 60_000_000L
        const val STEP_LOG_MICROS = 5_000L
        const val MICROS_PER_MILLI = 1_000L
    }
}
