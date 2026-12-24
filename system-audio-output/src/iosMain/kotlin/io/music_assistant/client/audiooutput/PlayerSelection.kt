package io.music_assistant.client.audiooutput

import co.touchlab.kermit.Logger
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.model.client.QueueOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps the playback of the server in step with the players that the user selects in the AirPlay
 * menu. The first selected player leads the group, and the others play with it.
 *
 * Not safe for more than one thread: call it from one dispatcher. The commands go out one after
 * another, in the order of the calls.
 */
internal class PlayerSelection(
    private val api: MusicAssistantApi,
    scope: CoroutineScope,
) {
    private val log = Logger.withTag("AudioOutput.PlayerSelection")
    private val selected = mutableListOf<String>()
    private var sourceUri: String? = null
    private val pendingVolumes = mutableMapOf<String, Int>()
    private val commands = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val worker: Job = scope.launch { for (command in commands) command() }

    fun add(playerId: String) {
        if (playerId in selected) return
        selected += playerId
        when {
            sourceUri == null -> Unit
            // The only player while the source runs: the user switched players.
            selected.size == 1 -> play()
            else -> send(Request.Player.setGroupMembers(selected.first(), listOf(playerId), null))
        }
    }

    fun remove(playerId: String) {
        val index = selected.indexOf(playerId).takeIf { it >= 0 } ?: return
        selected.removeAt(index)
        if (sourceUri == null) return
        if (index > 0) {
            send(Request.Player.setGroupMembers(selected.first(), null, listOf(playerId)))
            return
        }
        release(playerId)
        if (selected.isEmpty()) return
        send(Request.Player.setGroupMembers(playerId, null, selected.toList()))
        play()
    }

    /** Plays the source [uri] on the selected players. Call it each time the server gets ready to take the source. */
    fun play(uri: String) {
        sourceUri = uri
        play()
    }

    private fun play() {
        val uri = sourceUri ?: return
        val leader = selected.firstOrNull() ?: return
        // The server lists a source a moment after it accepts it, and refuses to play it before.
        send(
            Request.Library.play(listOf(uri), leader, QueueOption.REPLACE, endlessMixMode = false),
            attempts = PLAY_ATTEMPTS,
        )
        selected.drop(1).takeIf { it.isNotEmpty() }?.let { send(Request.Player.setGroupMembers(leader, it, null)) }
    }

    /** Stops [playerId]. The source stays the source of a stopped player, so the queue gets the player back. */
    private fun release(playerId: String) {
        send(Request.Player.simpleCommand(playerId, STOP_COMMAND))
        send(Request.Player.selectSource(playerId, source = playerId))
    }

    /** A slider gives many levels while one command runs, and only the last of them goes out. */
    fun setVolume(playerId: String, volume: Int) {
        val queued = pendingVolumes.put(playerId, volume) != null
        if (queued) return
        commands.trySend {
            val latest = pendingVolumes.remove(playerId) ?: return@trySend
            sendNow(Request.Player.setVolume(playerId, latest.toDouble()), attempts = 1)
        }
    }

    fun setMuted(playerId: String, muted: Boolean) = send(Request.Player.setMute(playerId, muted))

    /** Waits for the commands of all calls so far. No call can follow. */
    suspend fun finish() {
        commands.close()
        worker.join()
    }

    private fun send(request: Request, attempts: Int = 1) {
        commands.trySend { sendNow(request, attempts) }
    }

    private suspend fun sendNow(request: Request, attempts: Int) {
        repeat(attempts) { attempt ->
            if (attempt > 0) delay(RETRY_MILLIS)
            try {
                api.send(request)
                log.i { "${request.command}: done" }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.w { "${request.command}: ${e.message}" }
            }
        }
    }

    private companion object {
        const val STOP_COMMAND = "stop"
        const val PLAY_ATTEMPTS = 12
        const val RETRY_MILLIS = 400L
    }
}
