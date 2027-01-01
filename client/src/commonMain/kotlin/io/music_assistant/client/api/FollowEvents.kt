package io.music_assistant.client.api

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Hands [events] to [onEvent] in order until this scope ends, without holding up the sender. The coroutine that emits
 * [ServiceClient.events] also reads the answers, so a slow collector of it holds up every request.
 *
 * Subscribes before it returns, so a request sent next misses no event. Filter [events] by type first, because they
 * queue without a limit. The filter runs on the sender's thread, so check the state of the screen in [onEvent].
 */
fun <T> CoroutineScope.followEvents(events: Flow<T>, onEvent: suspend (T) -> Unit) {
    val queue = Channel<T>(Channel.UNLIMITED)
    launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
        events.collect { queue.trySend(it) }
    }
    launch {
        for (event in queue) {
            // The loop only suspends on an empty queue, so it would go on after a cancel.
            ensureActive()
            onEvent(event)
        }
    }
}
