package io.music_assistant.client.data

import co.touchlab.kermit.Logger
import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.Request
import io.music_assistant.client.ui.compose.common.action.PlayerAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile

/**
 * Local-player commands travel over the MA API, not over Sendspin. While the
 * command transport is not ready they are queued (deduplicated per action) and
 * replayed by one worker that wakes when [isReady] turns true or when a
 * command is queued while already ready (a send that failed across a
 * readiness bounce). Sendspin activation is not a trigger: the audio
 * connection may stay up through an MA-only outage.
 *
 * Queueing also calls [requestRecovery]. Every command here comes from a user
 * gesture or an interruption, so the queue asks for the session back instead of
 * waiting for readiness to arrive on its own — a backgrounded session torn down
 * for idleness would otherwise only come back on the next foreground.
 *
 * A replay is sent once; a failure during replay is logged and dropped, so
 * a persistently failing command cannot spin the worker.
 *
 * A command that the server answers with an error is not sent again: the server
 * refused it, and [onRejected] gets its action so the caller can undo the
 * optimistic state. The server sends no update for a refused command.
 *
 * A command that starts or moves playback goes through [sendOrDrop] instead
 * and is never queued: replayed after an outage, it would move playback at a
 * moment the user no longer expects.
 *
 * [recovering] is true while the session and the player are connected or on their
 * way back, and false once either one stopped. [DropWait.WHILE_RECONNECTING] waits on it.
 */
internal class LocalCommandQueue(
    private val isReady: StateFlow<Boolean>,
    private val recovering: StateFlow<Boolean>,
    private val send: suspend (Request) -> Result<Answer>,
    scope: CoroutineScope,
    private val onRejected: (PlayerAction) -> Unit = {},
    private val requestRecovery: () -> Unit,
) {
    private val log = Logger.withTag("Sendspin.LocalCommandQueue")
    private val mutex = Mutex()
    private val queue = mutableListOf<Entry>()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** True from the first queued command until the drain has sent it. */
    private val pending = MutableStateFlow(false)

    /** Bumped by every Pause and Stop: a later one cancels a [sendOrDrop] that still waits. */
    @Volatile
    private var pauses = 0

    /** The count of Pause and Stop so far; take it when the command is given, before any launch. */
    val pauseMark: Int get() = pauses

    private data class Entry(val action: PlayerAction, val request: Request)

    init {
        scope.launch { isReady.filter { it }.collect { wake.trySend(Unit) } }
        scope.launch { wake.consumeEach { if (isReady.value) drain() } }
    }

    /** Counted pauses that [sendOrQueue] has not queued or sent yet; every [sendOrDrop] waits for them. */
    private val pausesInFlight = MutableStateFlow(0)

    /**
     * Counts a Pause or Stop of the user, which drops every [sendOrDrop] that still waits. Call it
     * when the command is given, before any launch, and pass `counted = true` to its [sendOrQueue]:
     * until then a later Play waits, so it cannot reach the server before this pause. A pause that
     * the app sends on its own is not counted, so a waiting Play wins.
     */
    fun countPause() {
        pauses++
        pausesInFlight.update { it + 1 }
    }

    suspend fun sendOrQueue(action: PlayerAction, request: Request, counted: Boolean = false) {
        try {
            sendOrQueueNow(action, request)
        } finally {
            if (counted) pausesInFlight.update { it - 1 }
        }
    }

    private suspend fun sendOrQueueNow(action: PlayerAction, request: Request) {
        if (action.movesPlayback) {
            sendOrDrop(listOf(request))
            return
        }
        if (!isReady.value) {
            // Enqueue first: the drain must see the entry when readiness flips.
            enqueue(action, request)
            requestRecovery()
            // Readiness can flip between the check and the enqueue, and its wake-up then finds an
            // empty queue. A second wake-up drains the entry, or does nothing while not ready.
            wake.trySend(Unit)
            return
        }
        send(request)
            .onSuccess { if (it.isError) onRejected(action) }
            .onFailure {
                enqueue(action, request)
                wake.trySend(Unit)
            }
    }

    /**
     * Sends [requests] in order, or drops them all. It waits up to [SEND_OR_DROP_WAIT_MS]
     * for the session (and asks for it back) and for the queued commands to go first, so
     * an offline pause still lands before it; [wait] can extend that while a reconnect is
     * under way. Then [beforeSend] runs and the requests are sent; a failure drops the rest.
     * A Pause or Stop given after [pausesBefore] ([pauseMark] when the command was given) drops it too.
     * Returns true when every request was sent.
     */
    suspend fun sendOrDrop(
        requests: List<Request>,
        wait: DropWait = DropWait.SHORT,
        pausesBefore: Int = pauses,
        beforeSend: () -> Unit = {},
    ): Boolean {
        if (!isReady.value) requestRecovery()
        val command = requests.lastOrNull()?.command
        val clear = awaitClear(wait, command)
        return when {
            !clear -> false.also { log.i { "Dropped $command: the server is unreachable" } }
            pauses != pausesBefore -> false.also { log.i { "Dropped $command: a later pause replaced it" } }
            else -> {
                beforeSend()
                requests.all { request ->
                    send(request).onFailure { log.w { "Dropped ${request.command}: ${it.message}" } }.isSuccess
                }
            }
        }
    }

    private suspend fun awaitClear(wait: DropWait, command: String?): Boolean {
        val clear = combine(isReady, pending, pausesInFlight) { ready, queued, inFlight ->
            ready && !queued && inFlight == 0
        }
        if (withTimeoutOrNull(SEND_OR_DROP_WAIT_MS) { clear.first { it } } != null) return true
        if (wait == DropWait.SHORT || !recovering.value) return false
        log.i { "Still reconnecting; $command waits up to ${RECONNECT_WAIT_MS / 1_000} s" }
        return withTimeoutOrNull(RECONNECT_WAIT_MS - SEND_OR_DROP_WAIT_MS) {
            combine(clear, recovering) { open, comingBack ->
                when {
                    open -> true
                    comingBack -> null
                    else -> false
                }
            }.filterNotNull().first()
        } ?: false
    }

    suspend fun clear() = mutex.withLock {
        queue.clear()
        pending.value = false
    }

    private suspend fun drain() {
        val entries = mutex.withLock {
            if (queue.isEmpty()) return
            log.i { "Draining ${queue.size} queued commands" }
            queue.toList().also { queue.clear() }
        }
        entries.forEach { entry ->
            send(entry.request)
                .onSuccess { if (it.isError) onRejected(entry.action) }
                .onFailure { log.w { "Replay of ${entry.request.command} failed: ${it.message}" } }
            delay(REPLAY_SPACING_MS)
        }
        mutex.withLock { pending.value = queue.isNotEmpty() }
    }

    private suspend fun enqueue(action: PlayerAction, request: Request) {
        mutex.withLock {
            val entry = Entry(action, request)
            fun toggle(match: (PlayerAction) -> Boolean) {
                val idx = queue.indexOfFirst { match(it.action) }
                if (idx >= 0) queue.removeAt(idx) else queue.add(entry)
            }
            when (action) {
                PlayerAction.TogglePlayPause -> toggle { it is PlayerAction.TogglePlayPause }
                PlayerAction.Pause, PlayerAction.Stop -> {
                    queue.removeAll { it.action.endsPlayback }
                    queue.add(entry)
                }

                is PlayerAction.ToggleShuffle -> toggle { it is PlayerAction.ToggleShuffle }
                is PlayerAction.ToggleRepeatMode -> {
                    queue.removeAll { it.action is PlayerAction.ToggleRepeatMode }
                    queue.add(entry)
                }

                is PlayerAction.ToggleDontStopTheMusic -> toggle { it is PlayerAction.ToggleDontStopTheMusic }
                is PlayerAction.ToggleCrossfade -> toggle { it is PlayerAction.ToggleCrossfade }

                else -> queue.add(entry)
            }
            pending.value = queue.isNotEmpty()
        }
    }

    internal companion object {
        private const val REPLAY_SPACING_MS = 100L

        /** The request gate's own budget: long enough to bring back a session torn down for idleness. */
        const val SEND_OR_DROP_WAIT_MS = 10_000L

        /**
         * The whole budget of [DropWait.WHILE_RECONNECTING]. A network that wakes up can take
         * 9 s for the WebRTC signaling alone, before ICE and the Sendspin handshake.
         */
        const val RECONNECT_WAIT_MS = 30_000L
    }
}

/** How long [LocalCommandQueue.sendOrDrop] waits for the server. */
internal enum class DropWait {
    /** [LocalCommandQueue.SEND_OR_DROP_WAIT_MS]: a late skip or seek would move playback that the user no longer expects. */
    SHORT,

    /**
     * Past [LocalCommandQueue.SEND_OR_DROP_WAIT_MS] while a reconnect is under way, up to
     * [LocalCommandQueue.RECONNECT_WAIT_MS]: a late resume is better than a dropped one.
     */
    WHILE_RECONNECTING,
}

/** Pause and Stop: the last one queued wins, and a counted one cancels a waiting [LocalCommandQueue.sendOrDrop]. */
internal val PlayerAction.endsPlayback: Boolean
    get() = this == PlayerAction.Pause || this == PlayerAction.Stop

/** Play, Next, Previous and seeks: sent at once or dropped, never queued (see [LocalCommandQueue]). */
internal val PlayerAction.movesPlayback: Boolean
    get() = this == PlayerAction.Play || this == PlayerAction.Next || this == PlayerAction.Previous ||
        this is PlayerAction.SeekTo || this is PlayerAction.SeekBy
