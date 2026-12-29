package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.server.roomcorrection.HIDDEN_VARIANT
import io.music_assistant.client.data.model.server.roomcorrection.NO_CORRECTION_VARIANT
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.roomcorrection.CommandError
import io.music_assistant.client.data.roomcorrection.commandError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Lets the player play a result with its correction or without, one preview at a time. */
internal class ResultPreview(scope: CoroutineScope, private val apiClient: ServiceClient) {
    data class State(
        /** Null while the player plays its own sound, else whether it plays the selected version. */
        val on: Boolean? = null,
        /** The player does not play the latest choice yet. */
        val switching: Boolean = false,
        val comparingElsewhere: Boolean = false,
        val error: CommandError? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var session: RoomCorrectionSession? = null

    // One preview at a time, so the server cannot finish an older one last. Only the latest waiting one is sent.
    private val previews = Channel<Pair<Int, Request>>(Channel.CONFLATED)
    private var asked = 0
    private val answered = MutableStateFlow(0)

    init {
        scope.launch {
            for ((id, request) in previews) {
                val error = commandError(apiClient.sendRequest(request).getOrNull())
                answered.value = id
                _state.update { current ->
                    val newest = id == asked
                    // A refused preview shows the one the server kept.
                    val shown = if (error != null && newest) session?.let { current.following(it) } ?: current else current
                    shown.copy(switching = !newest || session?.previewSwitching == true, error = error ?: current.error)
                }
            }
        }
    }

    /** Follows the preview of [session], which any device that follows the session may change. */
    fun show(session: RoomCorrectionSession) {
        val fresh = this.session?.sessionId != session.sessionId
        this.session = session
        _state.update { current ->
            // Until this device's own previews are answered, the server reports older ones.
            val pending = answered.value < asked
            when {
                fresh -> State().following(session)
                pending -> current.copy(comparingElsewhere = session.preview == HIDDEN_VARIANT)
                else -> current.following(session)
            }
        }
    }

    /** Plays the selected version when [on], and no correction otherwise. */
    fun select(on: Boolean) {
        val session = session ?: return
        if (state.value.comparingElsewhere) return
        val variant = if (on) session.result?.selected ?: return else NO_CORRECTION_VARIANT
        _state.update { it.copy(on = on, switching = true, error = null) }
        previews.trySend(++asked to Request.RoomCorrection.preview(session.sessionId, variant))
    }

    /** Ends the preview in place of any still waiting, and returns once the server answered. */
    suspend fun end() {
        val session = session ?: return
        // A blind comparison that another device runs goes on.
        if (state.value.comparingElsewhere) return
        val id = ++asked
        previews.trySend(id to Request.RoomCorrection.preview(session.sessionId, null))
        answered.first { it >= id }
    }

    private fun State.following(session: RoomCorrectionSession): State = copy(
        on = when (session.preview) {
            null, HIDDEN_VARIANT -> null
            NO_CORRECTION_VARIANT -> false
            else -> true
        },
        switching = session.previewSwitching,
        comparingElsewhere = session.preview == HIDDEN_VARIANT,
    )
}
