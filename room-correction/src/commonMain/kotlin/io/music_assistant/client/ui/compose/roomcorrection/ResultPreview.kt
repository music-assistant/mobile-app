package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.server.roomcorrection.Design
import io.music_assistant.client.data.model.server.roomcorrection.HIDDEN_VARIANT
import io.music_assistant.client.data.model.server.roomcorrection.NO_CORRECTION_VARIANT
import io.music_assistant.client.data.model.server.roomcorrection.OPTION_VIRTUAL_BASS
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.STANDARD_VARIANT
import io.music_assistant.client.data.model.server.roomcorrection.Sound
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

/** Lets the player play a result with its correction or without, one preview at a time, and changes its design. */
internal class ResultPreview(scope: CoroutineScope, private val apiClient: ServiceClient) {
    data class State(
        /** Null while the player plays its own sound, else whether it plays the selected version. */
        val on: Boolean? = null,
        /** The version the player plays with the correction on. */
        val variant: String = STANDARD_VARIANT,
        /** The player does not play the latest choice yet. */
        val switching: Boolean = false,
        /** The sound the result is designed for. */
        val sound: Sound = Sound(),
        /** The design of the result besides its [sound]. */
        val options: Map<String, Boolean> = emptyMap(),
        /** A change of [sound] or [options] is not heard yet. */
        val updating: Boolean = false,
        val comparingElsewhere: Boolean = false,
        val error: CommandError? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var session: RoomCorrectionSession? = null

    // A version the server has not played yet is known only here while the correction is off.
    private var pickedOff = false

    // One preview at a time, so the server cannot finish an older one last. Only the latest waiting one is sent.
    private val previews = Channel<Pair<Int, Request>>(Channel.CONFLATED)
    private var asked = 0

    /** This device chose what the player plays. */
    val used: Boolean get() = asked > 0
    private val answered = MutableStateFlow(0)

    // Design changes go out like previews. Each one waits until the server has designed the selected version.
    private val designs = Channel<Pair<Int, Request>>(Channel.CONFLATED)
    private var designsAsked = 0
    private var designsAnswered = 0

    /** A design change is on its way. Every request ends in an answer or an error, so this ends too. */
    private val designing: Boolean get() = designsAnswered < designsAsked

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
                        .settled()
                }
            }
        }
        scope.launch {
            for ((id, request) in designs) {
                val answer = apiClient.sendRequest(request).getOrNull()
                val error = commandError(answer)
                designsAnswered = id
                _state.update { current ->
                    // The answer holds the new design. After a refusal the last session holds the one the server kept.
                    val kept = answer?.resultAs<RoomCorrectionSession>() ?: session
                    val design = kept?.result?.design?.takeIf { id == designsAsked }
                    current.copy(
                        sound = design?.sound ?: current.sound,
                        options = design?.options ?: current.options,
                        error = error ?: current.error,
                    ).settled()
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
            if (fresh) pickedOff = false
            val shown = when {
                fresh -> State(variant = session.result?.selected ?: STANDARD_VARIANT).following(session)
                pending -> current.copy(comparingElsewhere = session.preview == HIDDEN_VARIANT)
                else -> current.following(session)
            }
            val design = if (designing && !fresh) null else session.result?.design ?: Design()
            shown.copy(sound = design?.sound ?: current.sound, options = design?.options ?: current.options).settled()
        }
        // A quick result refuses the timing versions again once full_range and strong_correction are off.
        val result = session.result ?: return
        if (result.variants[state.value.variant]?.notAllowed != null) selectVariant(result.recommended)
    }

    /** Plays the selected version when [on], and no correction otherwise. */
    fun select(on: Boolean) {
        val session = session ?: return
        if (state.value.comparingElsewhere) return
        val variant = if (on) state.value.variant else NO_CORRECTION_VARIANT
        // Turning off can replace a picked version that still waits to be sent.
        pickedOff = !on && (pickedOff || state.value.variant != session.result?.selected)
        _state.update { it.copy(on = on, switching = true, updating = designing, error = null) }
        previews.trySend(++asked to Request.RoomCorrection.preview(session.sessionId, variant))
    }

    /** Picks the version the correction plays, which plays at once while the correction is on. */
    fun selectVariant(variant: String) {
        _state.update { it.copy(variant = variant) }
        if (state.value.on == true) select(true) else pickedOff = true
    }

    /** Designs the result for [sound] and plays it with the correction on. */
    fun setSound(sound: Sound) = design(sound, state.value.options)

    /** Designs the result for the design [options] and plays it with the correction on. */
    fun setOptions(options: Map<String, Boolean>) = design(state.value.sound, options)

    /** Puts the advanced options the result offers and its version back to the recommended ones, keeping the sound. */
    fun resetAdvanced() {
        val result = session?.result ?: return
        // Virtual bass is part of the sound.
        val recommended = result.defaultOptions.filterKeys { it in result.availableOptions && it != OPTION_VIRTUAL_BASS }
        val options = state.value.options + recommended
        if (options != state.value.options) setOptions(options)
        if (state.value.variant != result.recommended) selectVariant(result.recommended)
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

    private fun design(sound: Sound, options: Map<String, Boolean>) {
        val session = session ?: return
        if (state.value.comparingElsewhere) return
        if (state.value.on != true) select(true)
        _state.update { it.copy(sound = sound, options = options, updating = true, error = null) }
        // The server refuses an option it does not know.
        val known = options.filterKeys { it in session.result?.defaultOptions.orEmpty() }
        designs.trySend(++designsAsked to Request.RoomCorrection.design(session.sessionId, sound, known))
    }

    private fun State.settled(): State = copy(updating = designing || (updating && switching))

    private fun State.following(session: RoomCorrectionSession): State = copy(
        on = when (session.preview) {
            null, HIDDEN_VARIANT -> null
            NO_CORRECTION_VARIANT -> false
            else -> true
        },
        variant = session.preview?.takeUnless { it == NO_CORRECTION_VARIANT || it == HIDDEN_VARIANT }
            ?: variant.takeIf { pickedOff }
            ?: session.result?.selected
            ?: variant,
        switching = session.previewSwitching,
        comparingElsewhere = session.preview == HIDDEN_VARIANT,
    )
}
