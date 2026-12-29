package io.music_assistant.client.ui.compose.home.players

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Whether a DSP change of one player is still on its way to the listener. */
class DspApplying(private val scope: CoroutineScope) {
    private val _shown = MutableStateFlow(false)
    val shown: StateFlow<Boolean> = _shown.asStateFlow()
    private var playerId: String? = null
    private var ending: Job? = null
    private var changes = 0

    fun follow(playerId: String) {
        this.playerId = playerId
    }

    fun stop() {
        clear()
        playerId = null
    }

    /** Shows the change [send] saves until it is [heard], or only while [send] runs when the server does not tell. */
    suspend fun <T> whileSaving(toldWhenHeard: Boolean, send: suspend () -> T?): T? {
        val saving = playerId
        if (toldWhenHeard) changed() else show()
        val change = changes
        val result = send()
        // A failed save says nothing about a later change of another client, which is still on its way.
        val done = if (toldWhenHeard) result == null && changes == change else true
        if (playerId == saving && done) clear()
        return result
    }

    /** A stored config of the player changed, which the server reports to [heard] once it is heard. */
    fun changed() {
        show()
        end(TIMEOUT)
    }

    fun heard(afterSeconds: Double) {
        end(afterSeconds.seconds)
    }

    private fun clear() {
        ending?.cancel()
        _shown.value = false
    }

    private fun show() {
        changes++
        ending?.cancel()
        _shown.value = true
    }

    private fun end(after: Duration) {
        ending?.cancel()
        ending = scope.launch {
            delay(after)
            _shown.value = false
        }
    }

    private companion object {
        // Ends a change whose applied event never arrives, such as one lost to a reconnect.
        val TIMEOUT = 20.seconds
    }
}
