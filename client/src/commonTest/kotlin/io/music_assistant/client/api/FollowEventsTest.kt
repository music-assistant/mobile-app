package io.music_assistant.client.api

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FollowEventsTest {
    // Buffers as many events as the session does.
    private val events = MutableSharedFlow<Int>(extraBufferCapacity = 10)
    private val received = mutableListOf<Int>()

    @Test
    fun aBlockedConsumerNeverHoldsUpTheSenderAndGetsEveryEventInOrder() = runTest {
        val sent = (1..100).toList()
        backgroundScope.followEvents(events) { received += it }

        // Nothing else runs until the test gives up its thread.
        assertTrue(sent.all { events.tryEmit(it) })
        assertEquals(emptyList(), received)

        runCurrent()
        assertEquals(sent, received)
    }

    @Test
    fun theEventsEndWithTheScope() = runTest {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
        scope.followEvents(events) { received += it }
        assertEquals(1, events.subscriptionCount.value)
        events.tryEmit(1)

        scope.cancel()
        runCurrent()

        assertEquals(0, events.subscriptionCount.value)
        assertEquals(emptyList(), received)
    }

    @Test
    fun anEventThatEndsTheScopeIsTheLast() = runTest {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
        scope.followEvents(events) {
            received += it
            scope.cancel()
        }

        assertTrue(listOf(1, 2, 3).all { events.tryEmit(it) })
        runCurrent()

        assertEquals(listOf(1), received)
    }
}
