package io.music_assistant.client.utils

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Runs [work] in [scope], one run for each key at a time. A request for a key whose run is in
 * progress waits for it, and a newer request for that key replaces the waiting one. So a burst
 * of requests for one key costs at most one more run, with the newest argument.
 */
class ConflatedRunner<K, A : Any>(
    private val scope: CoroutineScope,
    private val work: suspend (A) -> Unit,
) {
    /** A key is present exactly while its run is in progress; the value is the request that waits. */
    private val lanes = MutableStateFlow<Map<K, A?>>(emptyMap())

    fun request(key: K, arg: A) {
        var startWorker = false
        lanes.update { current ->
            startWorker = key !in current
            current + (key to arg.takeUnless { startWorker })
        }
        if (startWorker) scope.launch { drain(key, arg) }
    }

    private suspend fun drain(key: K, first: A) {
        try {
            var next: A? = first
            while (next != null) {
                work(next)
                next = takeWaiting(key)
            }
        } catch (e: Throwable) {
            // Only scope cancellation or a throwing [work] gets here. A lane that outlived its
            // worker would swallow every later request of the key.
            lanes.update { it - key }
            throw e
        }
    }

    /** Takes the waiting request of [key], or closes its lane when none waits. */
    private fun takeWaiting(key: K): A? {
        var waiting: A? = null
        lanes.update { current ->
            waiting = current[key]
            waiting?.let { current + (key to null) } ?: (current - key)
        }
        return waiting
    }
}
