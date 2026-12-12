package io.music_assistant.sendspin.clock

import io.music_assistant.sendspin.api.MonotonicClock
import io.music_assistant.sendspin.connection.ServerSilentException
import io.music_assistant.sendspin.wire.ClientTimeMessage
import io.music_assistant.sendspin.wire.ClientTimePayload
import io.music_assistant.sendspin.wire.WireCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Sends `client/time` probe bursts for the life of a connection attempt and
 * doubles as the liveness watchdog: a server that sends nothing for
 * [SILENT_BURSTS_LIMIT] consecutive bursts is declared silent, which ends the
 * attempt. A burst is silent when it got no reply and no other frame
 * ([serverFrames] did not move): a link that delivers audio is alive, also while
 * the replies wait behind the send-ahead burst of a stream start on a slow link.
 * Works over any transport, since it needs only the protocol.
 *
 * Spec burst rules: each probe goes out after the reply to the previous one,
 * a burst always has [PROBES_PER_BURST] probes, and bursts start at most 10 s
 * apart. A probe unanswered for [PROBE_TIMEOUT_MILLIS] means a stalled link, so
 * the probes after it wait only [STALLED_PROBE_TIMEOUT_MILLIS] until a reply
 * arrives again. A silent burst therefore lasts [SILENT_BURST_MILLIS]. A burst
 * with an unanswered probe is not valid: it feeds the filter nothing, because
 * its samples were taken through a stall.
 *
 * A connection check (an increment of [connectionChecks]) starts a burst at once,
 * and the bursts after it repeat with no wait while they stay silent. So a dead
 * link ends in [SILENT_BURSTS_LIMIT] silent bursts, and the stall tolerance
 * without a check does not change.
 *
 * [send] is the session's gated send, so probing starts once activated.
 */
internal class ClockProbe(
    private val sync: ClockSync,
    private val clock: MonotonicClock,
    private val connectionChecks: StateFlow<Int> = MutableStateFlow(0),
    /** Counts every frame from the server, audio included. */
    private val serverFrames: StateFlow<Long> = MutableStateFlow(0L),
    private val send: suspend (json: String) -> Unit,
) {
    suspend fun run(): Nothing {
        val startMicros = clock.nowMicros()
        var silentBursts = 0
        var seenChecks = connectionChecks.value
        var checking = false
        while (true) {
            val burstStartMicros = clock.nowMicros()
            val framesBefore = serverFrames.value
            var timeoutMillis = PROBE_TIMEOUT_MILLIS
            var valid = true
            repeat(PROBES_PER_BURST) {
                val answered = probe(timeoutMillis)
                valid = valid && answered
                timeoutMillis = if (answered) PROBE_TIMEOUT_MILLIS else STALLED_PROBE_TIMEOUT_MILLIS
            }
            val silent = sync.endBurst(valid) == 0 && serverFrames.value == framesBefore
            silentBursts = if (silent) silentBursts + 1 else 0
            if (silentBursts >= SILENT_BURSTS_LIMIT) throw ServerSilentException()
            checking = checking && silentBursts > 0
            if (checking) continue
            val warmingUp = clock.nowMicros() - startMicros < WARMUP_MICROS
            val intervalMillis = if (warmingUp) WARMUP_BURST_INTERVAL_MILLIS else BURST_INTERVAL_MILLIS
            val waitMillis = intervalMillis - (clock.nowMicros() - burstStartMicros) / MICROS_PER_MILLI
            checking = withTimeoutOrNull(waitMillis) { connectionChecks.first { it != seenChecks } } != null
            seenChecks = connectionChecks.value
        }
    }

    /** Sends one probe and waits for a reply; false on timeout. */
    private suspend fun probe(timeoutMillis: Long): Boolean {
        val before = sync.replies.value
        send(WireCodec.encode(ClientTimeMessage(payload = ClientTimePayload(clock.nowMicros()))))
        return withTimeoutOrNull(timeoutMillis) { sync.replies.first { it > before } } != null
    }

    companion object {
        const val PROBES_PER_BURST = 8

        /** Only a stalled link takes longer; a slow remote link (WebRTC over cellular) stays alive. */
        const val PROBE_TIMEOUT_MILLIS = 1_500L

        /** After a probe timed out; a late reply still counts, so a recovering link is not lost. */
        const val STALLED_PROBE_TIMEOUT_MILLIS = 100L
        const val SILENT_BURST_MILLIS = PROBE_TIMEOUT_MILLIS + (PROBES_PER_BURST - 1) * STALLED_PROBE_TIMEOUT_MILLIS

        /** Start to start; a margin under the spec's 10 s bound absorbs timer lateness. */
        const val BURST_INTERVAL_MILLIS = 9_000L
        const val WARMUP_BURST_INTERVAL_MILLIS = 2_000L
        const val WARMUP_MICROS = 30_000_000L
        const val SILENT_BURSTS_LIMIT = 3
        private const val MICROS_PER_MILLI = 1_000L
    }
}
