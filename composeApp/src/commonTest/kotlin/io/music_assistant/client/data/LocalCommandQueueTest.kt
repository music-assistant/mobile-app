package io.music_assistant.client.data

import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.model.client.RepeatMode
import io.music_assistant.client.ui.compose.common.action.PlayerAction
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LocalCommandQueueTest {
    private val ready = MutableStateFlow(true)
    private val recovering = MutableStateFlow(false)
    private val sent = mutableListOf<String>()
    private var failSends = false
    private var answer = OK
    private val rejected = mutableListOf<PlayerAction>()
    private var recoveries = 0

    private fun queue(scope: CoroutineScope) =
        LocalCommandQueue(ready, recovering, ::record, scope, onRejected = { rejected += it }) { recoveries++ }

    private fun record(request: Request): Result<Answer> {
        sent += request.command
        return if (failSends) Result.failure(IllegalStateException("down")) else Result.success(answer)
    }

    private fun request(command: String) = Request(command = command)

    /** Runs the background collector and any replay spacing (advanceUntilIdle skips background-only work). */
    private fun TestScope.settle() = advanceTimeBy(1_000)

    @Test
    fun commandQueuedDuringAnMaOnlyOutageIsSentOnceWhenReadinessReturns() = runTest {
        // Sendspin stays connected throughout: no activation event ever fires here.
        val queue = queue(backgroundScope)
        ready.value = false
        queue.sendOrQueue(PlayerAction.Pause, request("pause"))
        settle()
        assertEquals(emptyList(), sent)
        ready.value = true
        settle()
        assertEquals(listOf("pause"), sent)
        ready.value = false
        ready.value = true
        settle()
        assertEquals(listOf("pause"), sent, "nothing left to replay")
    }

    @Test
    fun readyCommandsAreSentDirectlyAndFailuresAreQueued() = runTest {
        val queue = queue(backgroundScope)
        failSends = true
        queue.sendOrQueue(PlayerAction.ToggleShuffle(current = false), request("shuffle"))
        assertEquals(listOf("shuffle"), sent)
        failSends = false
        ready.value = false
        ready.value = true
        settle()
        assertEquals(listOf("shuffle", "shuffle"), sent, "the failed send is replayed")
    }

    @Test
    fun aSendThatFailsAfterAReadinessBounceIsReplayedWithoutAnotherBounce() = runTest {
        val inFlight = CompletableDeferred<Result<Answer>>()
        var first = true
        val queue = LocalCommandQueue(
            ready,
            recovering,
            { request ->
                sent += request.command
                if (first) {
                    first = false
                    inFlight.await()
                } else {
                    Result.success(OK)
                }
            },
            backgroundScope,
        ) { recoveries++ }
        val sending = launch { queue.sendOrQueue(PlayerAction.Pause, request("pause")) }
        runCurrent()
        ready.value = false
        ready.value = true // the drain runs against an empty queue
        settle()
        inFlight.complete(Result.failure(IllegalStateException("timed out")))
        sending.join()
        settle()
        assertEquals(listOf("pause", "pause"), sent, "replayed without another readiness change")
        settle()
        assertEquals(2, sent.size, "no retry loop")
    }

    @Test
    fun offlineDedupKeepsOnlyTheLastPauseAndCancelsToggles() = runTest {
        val queue = queue(backgroundScope)
        ready.value = false
        queue.sendOrQueue(PlayerAction.Pause, request("pause1"))
        queue.sendOrQueue(PlayerAction.Pause, request("pause2"))
        queue.sendOrQueue(PlayerAction.ToggleRepeatMode(RepeatMode.OFF), request("repeat1"))
        queue.sendOrQueue(PlayerAction.ToggleRepeatMode(RepeatMode.ALL), request("repeat2"))
        queue.sendOrQueue(PlayerAction.TogglePlayPause, request("toggle"))
        queue.sendOrQueue(PlayerAction.TogglePlayPause, request("toggle"))
        ready.value = true
        settle()
        assertEquals(listOf("pause2", "repeat2"), sent)
    }

    @Test
    fun playbackCommandsAreSentWithinTheWaitOrDroppedButNeverReplayed() = runTest {
        val queue = queue(backgroundScope)
        ready.value = false
        for (action in listOf(PlayerAction.Play, PlayerAction.Next, PlayerAction.Previous, PlayerAction.SeekTo(5))) {
            queue.sendOrQueue(action, request("move"))
        }
        assertEquals(4, recoveries, "each one asks for the session back")
        ready.value = true
        settle()
        assertEquals(emptyList(), sent, "dropped after the wait: nothing moves playback after an outage")

        failSends = true
        queue.sendOrQueue(PlayerAction.Next, request("next"))
        failSends = false
        ready.value = false
        settle()
        ready.value = true
        settle()
        assertEquals(listOf("next"), sent, "a failed send is not replayed")
    }

    @Test
    fun aPlayDuringARecoveryGoesAfterTheQueuedPause() = runTest {
        val queue = queue(backgroundScope)
        ready.value = false
        queue.sendOrQueue(PlayerAction.Pause, request("pause"))
        var applied = false
        val play = async { queue.sendOrDrop(listOf(request("play"))) { applied = true } }
        runCurrent()
        assertFalse(applied, "nothing changes before the send")
        advanceTimeBy(2_000) // the session comes back within the wait
        ready.value = true
        settle()
        assertTrue(play.await())
        assertTrue(applied)
        assertEquals(listOf("pause", "play"), sent, "the offline pause lands first")
    }

    @Test
    fun aResumeWaitsPastTheShortBudgetWhileTheReconnectGoesOn() = runTest {
        val queue = queue(backgroundScope)
        ready.value = false
        recovering.value = true
        val play = async { queue.sendOrDrop(listOf(request("play")), DropWait.WHILE_RECONNECTING) }
        advanceTimeBy(10_600) // the session came back 0.6 s too late for the short budget
        ready.value = true
        settle()
        assertTrue(play.await())
        assertEquals(listOf("play"), sent)
    }

    @Test
    fun aShortWaitDropsAtTenSecondsEvenWhileReconnecting() = runTest {
        val queue = queue(backgroundScope)
        ready.value = false
        recovering.value = true
        val play = async { queue.sendOrDrop(listOf(request("next"))) }
        advanceTimeBy(10_600)
        ready.value = true
        settle()
        assertFalse(play.await(), "a late skip would move playback the user no longer expects")
        assertEquals(emptyList(), sent)
    }

    @Test
    fun aResumeIsDroppedAtTenSecondsWhenNothingReconnects() = runTest {
        val queue = queue(backgroundScope)
        ready.value = false
        val play = async { queue.sendOrDrop(listOf(request("play")), DropWait.WHILE_RECONNECTING) }
        advanceTimeBy(10_001)
        assertTrue(play.isCompleted)
        assertFalse(play.await())
    }

    @Test
    fun aReconnectThatStopsEndsTheLongWait() = runTest {
        val queue = queue(backgroundScope)
        ready.value = false
        recovering.value = true
        val play = async { queue.sendOrDrop(listOf(request("play")), DropWait.WHILE_RECONNECTING) }
        advanceTimeBy(12_000)
        recovering.value = false // the session failed for good
        runCurrent()
        assertTrue(play.isCompleted, "no wait for the rest of the budget")
        assertFalse(play.await())
    }

    @Test
    fun theLongWaitEndsAtThirtySeconds() = runTest {
        val queue = queue(backgroundScope)
        ready.value = false
        recovering.value = true
        val play = async { queue.sendOrDrop(listOf(request("play")), DropWait.WHILE_RECONNECTING) }
        advanceTimeBy(29_999)
        assertFalse(play.isCompleted)
        advanceTimeBy(2)
        assertFalse(play.await())
        assertEquals(emptyList(), sent)
    }

    @Test
    fun aPauseDuringTheLongWaitDropsTheResume() = runTest {
        val queue = queue(backgroundScope)
        ready.value = false
        recovering.value = true
        val play = async { queue.sendOrDrop(listOf(request("play")), DropWait.WHILE_RECONNECTING) }
        advanceTimeBy(15_000)
        queue.countPause()
        queue.sendOrQueue(PlayerAction.Pause, request("pause"), counted = true)
        ready.value = true
        settle()
        assertFalse(play.await())
        assertEquals(listOf("pause"), sent, "the later pause wins")
    }

    @Test
    fun aPlayGivenAfterACountedPauseWaitsForThatPause() = runTest {
        val queue = queue(backgroundScope)
        queue.countPause() // the user's pause is given; its send runs a moment later
        val play = async { queue.sendOrDrop(listOf(request("play"))) }
        runCurrent()
        assertEquals(emptyList(), sent, "the play must not overtake the earlier pause")

        queue.sendOrQueue(PlayerAction.Pause, request("pause"), counted = true)
        settle()
        assertTrue(play.await())
        assertEquals(listOf("pause", "play"), sent)
    }

    @Test
    fun aPauseWhileAPlayWaitsDropsThePlay() = runTest {
        val queue = queue(backgroundScope)
        ready.value = false
        val play = async { queue.sendOrDrop(listOf(request("play"))) }
        runCurrent()
        queue.countPause()
        queue.sendOrQueue(PlayerAction.Pause, request("pause"), counted = true)
        ready.value = true
        settle()
        assertFalse(play.await())
        assertEquals(listOf("pause"), sent, "the later pause wins")
    }

    @Test
    fun aStopWhileAPlayWaitsDropsThePlay() = runTest {
        val queue = queue(backgroundScope)
        ready.value = false
        val play = async { queue.sendOrDrop(listOf(request("play"))) }
        runCurrent()
        queue.countPause()
        queue.sendOrQueue(PlayerAction.Stop, request("stop"), counted = true)
        ready.value = true
        settle()
        assertFalse(play.await())
        assertEquals(listOf("stop"), sent, "the later stop wins")
    }

    @Test
    fun offlineDedupKeepsOnlyTheLastPauseOrStop() = runTest {
        val queue = queue(backgroundScope)
        ready.value = false
        queue.sendOrQueue(PlayerAction.Pause, request("pause"))
        queue.sendOrQueue(PlayerAction.Stop, request("stop"))
        ready.value = true
        settle()
        assertEquals(listOf("stop"), sent)
    }

    @Test
    fun anAppPauseWhileAPlayWaitsKeepsThePlayLast() = runTest {
        val queue = queue(backgroundScope)
        ready.value = false
        val play = async { queue.sendOrDrop(listOf(request("play"))) }
        runCurrent()
        queue.sendOrQueue(PlayerAction.Pause, request("resync")) // the app's own pause is not counted
        ready.value = true
        settle()
        assertTrue(play.await())
        assertEquals(listOf("resync", "play"), sent, "the user's play still wins")
    }

    @Test
    fun aFailedRequestDropsTheRestOfTheSequence() = runTest {
        val queue = queue(backgroundScope)
        failSends = true
        assertFalse(queue.sendOrDrop(listOf(request("pause"), request("play"))))
        assertEquals(listOf("pause"), sent, "no play without the pause before it")
    }

    @Test
    fun anOfflineCommandAsksForTheSessionBackAndDrainsWithoutAForegroundEvent() = runTest {
        val queue = LocalCommandQueue(ready, recovering, ::record, backgroundScope) {
            recoveries++
            ready.value = true // the recovery the queue asked for lands
        }
        ready.value = false
        queue.sendOrQueue(PlayerAction.Pause, request("pause"))
        assertEquals(1, recoveries)
        settle()
        assertEquals(listOf("pause"), sent)
    }

    @Test
    fun everyQueuedCommandAsksForRecoveryButAReplayDoesNot() = runTest {
        val queue = queue(backgroundScope)
        ready.value = false
        queue.sendOrQueue(PlayerAction.Pause, request("pause"))
        queue.sendOrQueue(PlayerAction.ToggleShuffle(current = false), request("shuffle"))
        assertEquals(2, recoveries)
        ready.value = true
        settle()
        assertEquals(listOf("pause", "shuffle"), sent)
        assertEquals(2, recoveries, "the drain sends through the gate, it does not re-ask")
    }

    @Test
    fun aSendThatFailsWhileReadyDoesNotAskForRecovery() = runTest {
        // sendRequest already holds the session and kicks the gate on its own.
        val queue = queue(backgroundScope)
        failSends = true
        queue.sendOrQueue(PlayerAction.Next, request("next"))
        assertEquals(0, recoveries)
    }

    @Test
    fun clearDropsQueuedCommands() = runTest {
        val queue = queue(backgroundScope)
        ready.value = false
        queue.sendOrQueue(PlayerAction.Pause, request("pause"))
        queue.clear()
        ready.value = true
        settle()
        assertEquals(emptyList(), sent)
    }

    @Test
    fun aCommandTheServerRefusesIsReportedAndNotSentAgain() = runTest {
        val queue = queue(backgroundScope)
        answer = REFUSED
        val toggle = PlayerAction.ToggleCrossfade(current = false)
        queue.sendOrQueue(toggle, request("crossfade"))
        ready.value = false
        ready.value = true
        settle()
        assertEquals(listOf("crossfade"), sent, "a refusal is the server's answer, not a lost send")
        assertEquals(listOf<PlayerAction>(toggle), rejected)
    }

    @Test
    fun aReplayTheServerRefusesIsReported() = runTest {
        val queue = queue(backgroundScope)
        answer = REFUSED
        ready.value = false
        val toggle = PlayerAction.ToggleCrossfade(current = false)
        queue.sendOrQueue(toggle, request("crossfade"))
        ready.value = true
        settle()
        assertEquals(listOf<PlayerAction>(toggle), rejected)
    }

    private companion object {
        val OK = Answer(buildJsonObject {})
        val REFUSED = Answer(buildJsonObject { put("error_code", JsonPrimitive(INVALID_COMMAND)) })
        const val INVALID_COMMAND = 5
    }
}
