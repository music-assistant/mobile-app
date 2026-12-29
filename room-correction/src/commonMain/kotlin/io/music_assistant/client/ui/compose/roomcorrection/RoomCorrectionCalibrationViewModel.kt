package io.music_assistant.client.ui.compose.roomcorrection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.server.roomcorrection.MicrophoneCalibration
import io.music_assistant.client.data.roomcorrection.CommandError
import io.music_assistant.client.data.roomcorrection.commandError
import io.music_assistant.client.ui.utils.PickedTextFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The calibration files stored on the server, and the one the measurement [sessionId] uses. */
internal class RoomCorrectionCalibrationViewModel(
    private val sessionId: String,
    private val apiClient: ServiceClient,
) : ViewModel() {
    /** [calibrations] is null until they load, and [loadError] tells why they did not. */
    data class State(
        val calibrations: List<MicrophoneCalibration>? = null,
        val loadError: CommandError? = null,
        val busy: Boolean = false,
        val error: CommandError? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loadError = null) }
        viewModelScope.launch {
            val answer = apiClient.sendRequest(Request.RoomCorrection.calibrations()).getOrNull()
            val error = commandError(answer)
            val calibrations = answer?.takeIf { error == null }?.resultAsEach<MicrophoneCalibration>()
            val loadError = error ?: CommandError("").takeIf { calibrations == null }
            _state.update { it.copy(calibrations = calibrations ?: it.calibrations, loadError = loadError) }
        }
    }

    /** Stores the picked calibration [file] on the server, and the measurement uses it. */
    fun add(file: PickedTextFile) {
        when (file) {
            PickedTextFile.TooLarge -> _state.update { it.copy(error = CommandError(TOO_LARGE_FILE_ERROR)) }
            PickedTextFile.Unreadable -> _state.update { it.copy(error = CommandError(UNREADABLE_FILE_ERROR)) }
            is PickedTextFile.Read -> send(Request.RoomCorrection.addCalibration(file.name, file.text)) { answer ->
                val added = answer.resultAs<MicrophoneCalibration>() ?: return@send null
                _state.update { it.copy(calibrations = listOf(added) + it.calibrations.orEmpty()) }
                Request.RoomCorrection.setCalibration(sessionId, added.id)
            }
        }
    }

    /** The measurement uses the stored calibration [calibrationId]. */
    fun pick(calibrationId: String) =
        send(Request.RoomCorrection.setCalibration(sessionId, calibrationId), onError = { error ->
            // The server knows no such file, so another device removed it.
            if (error.code == INVALID_CALIBRATION_ERROR) {
                load()
                CommandError(REMOVED_FILE_ERROR)
            } else {
                error
            }
        })

    /** Removes a stored calibration file, which the measurement stops using when [inUse]. */
    fun remove(calibrationId: String, inUse: Boolean) {
        send(Request.RoomCorrection.removeCalibration(calibrationId)) {
            _state.update { it.copy(calibrations = it.calibrations?.filter { stored -> stored.id != calibrationId }) }
            Request.RoomCorrection.setCalibration(sessionId, null).takeIf { inUse }
        }
    }

    /** Sends [request], then the request [next] makes of its answer, if it makes one. Shows what [onError] returns. */
    private fun send(
        request: Request,
        onError: (CommandError) -> CommandError = { it },
        next: (Answer) -> Request? = { null },
    ) {
        if (state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val answer = apiClient.sendRequest(request).getOrNull()
            val followUp = answer?.takeIf { commandError(it) == null }?.let(next)
            val error = commandError(answer) ?: followUp?.let { commandError(apiClient.sendRequest(it).getOrNull()) }
            val shown = error?.let(onError)
            _state.update { it.copy(busy = false, error = shown) }
        }
    }

    companion object {
        const val INVALID_CALIBRATION_ERROR = "invalid_calibration"
        const val REMOVED_FILE_ERROR = "calibration_removed"
        const val UNREADABLE_FILE_ERROR = "unreadable_file"
        const val TOO_LARGE_FILE_ERROR = "file_too_large"
    }
}
