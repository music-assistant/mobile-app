package io.music_assistant.client.utils

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ConflatedRunnerTest {
    /** Each run blocks until the test releases it, so the test controls what runs when. */
    private class GatedWork {
        val started = mutableListOf<String>()
        private val gates = mutableListOf<CompletableDeferred<Unit>>()

        suspend fun run(arg: String) {
            started += arg
            CompletableDeferred<Unit>().also { gates += it }.await()
        }

        fun finishOne() {
            gates.removeAt(0).complete(Unit)
        }
    }

    @Test
    fun `requests during a run collapse into one more run with the newest argument`() = runTest {
        val work = GatedWork()
        val runner = ConflatedRunner<String, String>(backgroundScope, work::run)

        runner.request("q", "first")
        runCurrent()
        (1..9).forEach { runner.request("q", "later $it") }
        runCurrent()
        assertEquals(listOf("first"), work.started)

        work.finishOne()
        runCurrent()
        assertEquals(listOf("first", "later 9"), work.started)

        work.finishOne()
        runCurrent()
        runner.request("q", "after")
        runCurrent()
        assertEquals(listOf("first", "later 9", "after"), work.started)
    }

    @Test
    fun `different keys run in parallel`() = runTest {
        val work = GatedWork()
        val runner = ConflatedRunner<String, String>(backgroundScope, work::run)

        runner.request("a", "a1")
        runner.request("b", "b1")
        runCurrent()

        assertEquals(listOf("a1", "b1"), work.started)
    }

    @Test
    fun `a throwing run frees the key for the next request`() = runTest {
        // Not backgroundScope: it reports the throw as a test failure.
        val scope = CoroutineScope(
            SupervisorJob() + StandardTestDispatcher(testScheduler) + CoroutineExceptionHandler { _, _ -> },
        )
        val runs = mutableListOf<String>()
        val runner = ConflatedRunner<String, String>(scope) { if (it == "bad") error("boom") else runs += it }

        runner.request("q", "bad")
        runCurrent()
        runner.request("q", "good")
        runCurrent()

        assertEquals(listOf("good"), runs)
    }
}
