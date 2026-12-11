package io.music_assistant.sendspin.clock

import io.music_assistant.sendspin.api.MonotonicClock
import io.music_assistant.sendspin.connection.ServerSilentException
import io.music_assistant.sendspin.wire.SendspinJson
import io.music_assistant.sendspin.wire.ServerTimePayload
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ClockProbeTest {
    private fun clientTransmitted(probeJson: String): Long {
        val root = SendspinJson.parseToJsonElement(probeJson).jsonObject
        assertEquals("client/time", root.getValue("type").jsonPrimitive.content)
        return root.getValue("payload").jsonObject.getValue("client_transmitted").jsonPrimitive.long
    }

    @Test
    fun threeSilentBurstsEndTheAttempt() = runTest {
        val clock = MonotonicClock { currentTime * 1_000 }
        val sync = ClockSync(clock)
        val sent = mutableListOf<String>()
        val probe = ClockProbe(sync, clock) { sent += it }
        val run = async { runCatching { probe.run() } }

        advanceTimeBy(100_000)
        runCurrent()
        assertIs<ServerSilentException>(run.await().exceptionOrNull())
        // Spec: a burst has at least 8 probes, also when no probe is answered.
        assertEquals(ClockProbe.SILENT_BURSTS_LIMIT * ClockProbe.PROBES_PER_BURST, sent.size)
        assertEquals(0L, clientTransmitted(sent.first()))
    }

    @Test
    fun eachProbeWaitsForTheLastReplyAndBurstsStartWithinTheSpecBound() = runTest {
        val clock = MonotonicClock { currentTime * 1_000 }
        val sync = ClockSync(clock)
        val sendTimes = mutableListOf<Long>()
        val probe = ClockProbe(sync, clock) { json ->
            sendTimes += currentTime
            val t1 = clientTransmitted(json)
            backgroundScope.launch {
                delay(REPLY_MILLIS)
                sync.onReply(ServerTimePayload(t1, t1 + 2_500, t1 + 2_500))
            }
        }
        val run = async { runCatching { probe.run() } }

        advanceTimeBy(120_000)
        assertTrue(run.isActive, "answered probes never trip liveness")
        assertTrue(sync.isSynced)
        val bursts = sendTimes.chunked(ClockProbe.PROBES_PER_BURST)
        assertTrue(bursts.dropLast(1).all { it.size == ClockProbe.PROBES_PER_BURST }, "burst sizes")
        assertTrue(
            bursts.dropLast(1).all { burst -> burst.zipWithNext { a, b -> b - a }.all { it == REPLY_MILLIS } },
            "each probe goes out when the previous reply lands",
        )
        val gaps = bursts.map { it.first() }.zipWithNext { a, b -> b - a }
        assertTrue(gaps.take(6).all { it == ClockProbe.WARMUP_BURST_INTERVAL_MILLIS }, "warm-up gaps $gaps")
        assertTrue(gaps.drop(16).all { it == ClockProbe.BURST_INTERVAL_MILLIS }, "steady gaps $gaps")
        assertTrue(gaps.all { it <= 10_000 }, "spec: bursts start at most 10 s apart: $gaps")
        run.cancel()
    }

    @Test
    fun aBurstKeepsEightProbesAfterAnUnansweredProbeAndFeedsNothing() = runTest {
        val clock = MonotonicClock { currentTime * 1_000 }
        val sync = ClockSync(clock)
        val sendTimes = mutableListOf<Long>()
        val probe = ClockProbe(sync, clock) { json ->
            sendTimes += currentTime
            // The server answers only the first three probes of the first burst.
            if (sendTimes.size <= 3) {
                val t1 = clientTransmitted(json)
                backgroundScope.launch {
                    delay(REPLY_MILLIS)
                    sync.onReply(ServerTimePayload(t1, t1 + 2_500, t1 + 2_500))
                }
            }
        }
        val run = async { runCatching { probe.run() } }

        advanceTimeBy(1_950)
        assertEquals(ClockProbe.PROBES_PER_BURST, sendTimes.size, "the burst sends all its probes")
        val gaps = sendTimes.zipWithNext { a, b -> b - a }
        assertEquals(ClockProbe.PROBE_TIMEOUT_MILLIS, gaps[3], "the first unanswered probe waits the full timeout")
        assertTrue(gaps.drop(4).all { it == ClockProbe.STALLED_PROBE_TIMEOUT_MILLIS }, "stalled gaps $gaps")
        assertFalse(sync.isSynced, "spec: a burst with a timed-out reply feeds the filter nothing")
        advanceTimeBy(100)
        assertEquals(ClockProbe.PROBES_PER_BURST + 1, sendTimes.size, "the next burst starts on the warm-up cadence")
        assertEquals(ClockProbe.WARMUP_BURST_INTERVAL_MILLIS, sendTimes.last() - sendTimes.first())
        run.cancel()
    }

    @Test
    fun framesFromTheServerKeepALinkWithoutRepliesAlive() = runTest {
        val clock = MonotonicClock { currentTime * 1_000 }
        val sync = ClockSync(clock)
        val frames = MutableStateFlow(0L)
        val probe = ClockProbe(sync, clock, MutableStateFlow(0), frames) {}
        val run = async { runCatching { probe.run() } }
        // Audio arrives while no probe is answered, as behind the send-ahead burst of a stream start.
        val audio = backgroundScope.launch {
            while (true) {
                delay(1_000)
                frames.update { it + 1 }
            }
        }

        advanceTimeBy(60_000)
        assertTrue(run.isActive, "a link that delivers frames is alive")
        assertFalse(sync.isSynced, "no reply feeds the filter")

        audio.cancel()
        val quietAt = currentTime
        while (run.isActive) advanceTimeBy(100)
        assertIs<ServerSilentException>(run.await().exceptionOrNull())
        val silence = currentTime - quietAt
        assertTrue(silence <= QUIET_LINK_SILENCE_MILLIS, "ended ${silence}ms after the last frame")
    }

    @Test
    fun aConnectionCheckEndsASilentLinkInThreeSilentBursts() = runTest {
        val silentAfterCheck = silentLink(check = true)
        val silentWithoutCheck = silentLink(check = false)

        assertTrue(silentAfterCheck <= CHECKED_SILENCE_MILLIS, "ended ${silentAfterCheck}ms after the check")
        assertTrue(silentWithoutCheck > CHECKED_SILENCE_MILLIS, "no check keeps the tolerance: ${silentWithoutCheck}ms")
    }

    /** Milliseconds from the moment the server stops answering to the [ServerSilentException]. */
    private suspend fun TestScope.silentLink(check: Boolean): Long {
        val clock = MonotonicClock { currentTime * 1_000 }
        val sync = ClockSync(clock)
        val checks = MutableStateFlow(0)
        var answering = true
        val probe = ClockProbe(sync, clock, checks) { json ->
            if (answering) {
                val t1 = clientTransmitted(json)
                backgroundScope.launch {
                    delay(REPLY_MILLIS)
                    sync.onReply(ServerTimePayload(t1, t1 + 2_500, t1 + 2_500))
                }
            }
        }
        val run = async { runCatching { probe.run() } }
        advanceTimeBy(40_000) // past the warm-up, mid-way through a 9 s wait
        answering = false
        val silentAt = currentTime
        if (check) checks.value++
        while (run.isActive) advanceTimeBy(100)
        assertIs<ServerSilentException>(run.await().exceptionOrNull())
        return currentTime - silentAt
    }

    private companion object {
        const val CHECKED_SILENCE_MILLIS = ClockProbe.SILENT_BURSTS_LIMIT * ClockProbe.SILENT_BURST_MILLIS + 200

        /** The burst under way at the last frame is not silent, then three silent bursts on the steady cadence. */
        const val QUIET_LINK_SILENCE_MILLIS =
            ClockProbe.SILENT_BURSTS_LIMIT * ClockProbe.BURST_INTERVAL_MILLIS + ClockProbe.SILENT_BURST_MILLIS + 200
        const val REPLY_MILLIS = 5L
    }
}
