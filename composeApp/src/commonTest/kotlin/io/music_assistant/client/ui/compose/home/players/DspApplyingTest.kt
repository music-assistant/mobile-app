package io.music_assistant.client.ui.compose.home.players

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DspApplyingTest {
    @Test
    fun anAppliedEventBeforeTheSaveResultEndsItAfterItsSeconds() = runTest {
        val applying = DspApplying(backgroundScope)
        val result = CompletableDeferred<String>()
        launch { applying.whileSaving(toldWhenHeard = true) { result.await() } }
        runCurrent()

        applying.heard(2.0)
        result.complete("saved")
        advanceTimeBy(1_900)
        assertTrue(applying.shown.value)
        advanceTimeBy(200)
        assertFalse(applying.shown.value)
    }

    @Test
    fun aFailedSaveEndsItAtOnce() = runTest {
        val applying = DspApplying(backgroundScope)
        applying.whileSaving<String>(toldWhenHeard = true) { null }

        assertFalse(applying.shown.value)
    }

    @Test
    fun aFailedSaveLeavesALaterChangeOfAnotherClientApplying() = runTest {
        val applying = DspApplying(backgroundScope)
        val result = CompletableDeferred<String?>()
        launch { applying.whileSaving(toldWhenHeard = true) { result.await() } }
        runCurrent()

        applying.changed()
        result.complete(null)
        runCurrent()
        assertTrue(applying.shown.value)
    }

    @Test
    fun withoutTheAppliedEventItShowsOnlyWhileTheSaveRuns() = runTest {
        val applying = DspApplying(backgroundScope)
        val result = CompletableDeferred<String>()
        launch { applying.whileSaving(toldWhenHeard = false) { result.await() } }
        runCurrent()
        assertTrue(applying.shown.value)

        result.complete("saved")
        runCurrent()
        assertFalse(applying.shown.value)
    }

    @Test
    fun aChangeWithoutAnAppliedEventEndsAfterTheTimeout() = runTest {
        val applying = DspApplying(backgroundScope)
        applying.changed()

        advanceTimeBy(19_900)
        assertTrue(applying.shown.value)
        advanceTimeBy(200)
        assertFalse(applying.shown.value)
    }

    @Test
    fun stoppingEndsAPendingChange() = runTest {
        val applying = DspApplying(backgroundScope)
        applying.follow("a")
        applying.changed()

        applying.stop()
        assertFalse(applying.shown.value)
    }

    @Test
    fun theSaveResultOfAnotherPlayerLeavesTheFollowedOneAlone() = runTest {
        val applying = DspApplying(backgroundScope)
        applying.follow("a")
        val result = CompletableDeferred<String>()
        launch { applying.whileSaving(toldWhenHeard = false) { result.await() } }
        runCurrent()

        applying.follow("b")
        applying.changed()
        result.complete("saved")
        runCurrent()
        assertTrue(applying.shown.value)
    }
}
