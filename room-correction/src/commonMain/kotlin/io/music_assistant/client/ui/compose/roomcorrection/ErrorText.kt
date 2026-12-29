package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.runtime.Composable
import io.music_assistant.client.data.roomcorrection.CommandError
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_error_analysis_failed
import musicassistantclient.room_correction.generated.resources.room_correction_error_calibration_removed
import musicassistantclient.room_correction.generated.resources.room_correction_error_capture_lost
import musicassistantclient.room_correction.generated.resources.room_correction_error_connection
import musicassistantclient.room_correction.generated.resources.room_correction_error_file_too_large
import musicassistantclient.room_correction.generated.resources.room_correction_error_grouped_player
import musicassistantclient.room_correction.generated.resources.room_correction_error_idle_closed
import musicassistantclient.room_correction.generated.resources.room_correction_error_invalid_calibration
import musicassistantclient.room_correction.generated.resources.room_correction_error_invalid_state
import musicassistantclient.room_correction.generated.resources.room_correction_error_invalid_state_adjust
import musicassistantclient.room_correction.generated.resources.room_correction_error_no_capture
import musicassistantclient.room_correction.generated.resources.room_correction_error_no_volume_control
import musicassistantclient.room_correction.generated.resources.room_correction_error_not_adjustable
import musicassistantclient.room_correction.generated.resources.room_correction_error_playback_failed
import musicassistantclient.room_correction.generated.resources.room_correction_error_player_not_listed
import musicassistantclient.room_correction.generated.resources.room_correction_error_replaced
import musicassistantclient.room_correction.generated.resources.room_correction_error_too_few_spots
import musicassistantclient.room_correction.generated.resources.room_correction_error_unknown
import musicassistantclient.room_correction.generated.resources.room_correction_error_unknown_profile
import musicassistantclient.room_correction.generated.resources.room_correction_error_unknown_session
import musicassistantclient.room_correction.generated.resources.room_correction_error_unreadable_file
import musicassistantclient.room_correction.generated.resources.room_correction_error_unsaved_result
import musicassistantclient.room_correction.generated.resources.room_correction_link_group
import musicassistantclient.room_correction.generated.resources.room_correction_needs_direct_connection
import musicassistantclient.room_correction.generated.resources.room_correction_no_permission
import musicassistantclient.room_correction.generated.resources.room_correction_update_server
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The text of a room correction error code, null for a code without one. */
internal fun errorResource(code: String): StringResource? = ERRORS[code]

@Composable
internal fun errorText(code: String): String =
    stringResource(errorResource(code) ?: Res.string.room_correction_error_unknown)

/** A code without a text of its own shows what the server said. */
@Composable
internal fun errorText(error: CommandError): String =
    errorResource(error.code)?.let { stringResource(it) } ?: error.message ?: errorText(error.code)

internal const val IDLE_CLOSED_ERROR = "idle_closed"

private val ERRORS: Map<String, StringResource> = mapOf(
    CommandError.CONNECTION to Res.string.room_correction_error_connection,
    CommandError.UNSUPPORTED to Res.string.room_correction_update_server,
    "unknown_profile" to Res.string.room_correction_error_unknown_profile,
    "no_volume_control" to Res.string.room_correction_error_no_volume_control,
    "grouped_player" to Res.string.room_correction_error_grouped_player,
    "no_capture" to Res.string.room_correction_error_no_capture,
    "capture_lost" to Res.string.room_correction_error_capture_lost,
    "analysis_failed" to Res.string.room_correction_error_analysis_failed,
    "too_few_spots" to Res.string.room_correction_error_too_few_spots,
    "playback_failed" to Res.string.room_correction_error_playback_failed,
    "invalid_state" to Res.string.room_correction_error_invalid_state,
    "unknown_session" to Res.string.room_correction_error_unknown_session,
    "replaced" to Res.string.room_correction_error_replaced,
    IDLE_CLOSED_ERROR to Res.string.room_correction_error_idle_closed,
    "unsaved_result" to Res.string.room_correction_error_unsaved_result,
    "not_adjustable" to Res.string.room_correction_error_not_adjustable,
    RoomCorrectionViewModel.MEASURING_ERROR to Res.string.room_correction_error_invalid_state_adjust,
    RoomCorrectionLinkViewModel.REMOTE_ERROR to Res.string.room_correction_needs_direct_connection,
    RoomCorrectionLinkViewModel.NO_PERMISSION_ERROR to Res.string.room_correction_no_permission,
    RoomCorrectionLinkViewModel.PLAYER_NOT_LISTED_ERROR to Res.string.room_correction_error_player_not_listed,
    RoomCorrectionLinkViewModel.GROUP_ERROR to Res.string.room_correction_link_group,
    RoomCorrectionCalibrationViewModel.INVALID_CALIBRATION_ERROR to Res.string.room_correction_error_invalid_calibration,
    RoomCorrectionCalibrationViewModel.REMOVED_FILE_ERROR to Res.string.room_correction_error_calibration_removed,
    RoomCorrectionCalibrationViewModel.UNREADABLE_FILE_ERROR to Res.string.room_correction_error_unreadable_file,
    RoomCorrectionCalibrationViewModel.TOO_LARGE_FILE_ERROR to Res.string.room_correction_error_file_too_large,
)
