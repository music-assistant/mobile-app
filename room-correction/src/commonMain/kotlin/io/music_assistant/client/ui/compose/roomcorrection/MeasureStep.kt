package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import io.music_assistant.client.data.roomcorrection.keptSpots
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_all_spots_done
import musicassistantclient.room_correction.generated.resources.room_correction_hold_still
import musicassistantclient.room_correction.generated.resources.room_correction_hold_still_aim_maker
import musicassistantclient.room_correction.generated.resources.room_correction_last_spot_done
import musicassistantclient.room_correction.generated.resources.room_correction_measure_spot
import musicassistantclient.room_correction.generated.resources.room_correction_minutes_left
import musicassistantclient.room_correction.generated.resources.room_correction_spot_of
import musicassistantclient.room_correction.generated.resources.room_correction_spot_title
import musicassistantclient.room_correction.generated.resources.room_correction_under_a_minute_left
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Measures one spot after the other, with a map of where to hold the microphone. */
@Composable
internal fun MeasureStep(
    session: RoomCorrectionSession,
    state: RoomCorrectionViewModel.State,
    viewModel: RoomCorrectionViewModel,
) {
    var confirmFinish by remember { mutableStateOf(false) }
    val room = session.mode == RoomCorrectionViewModel.MODE_ROOM
    StepLayout(
        actions = {
            if (room) {
                RoomSpotActions(session, state, viewModel)
            } else {
                SpotActions(session, state, viewModel, onFinish = {
                    if (session.keptSpots < session.spotsRecommended) confirmFinish = true else viewModel.finish()
                })
            }
        },
    ) {
        Text(
            listOfNotNull(
                if (room) {
                    stringResource(Res.string.room_correction_spot_title, currentSpot(session))
                } else {
                    stringResource(Res.string.room_correction_spot_of, currentSpot(session), session.spotsMax)
                },
                session.measurementSecondsLeft?.let { timeLeftText(it) },
            ).joinToString(" · "),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                spotHeading(session, room),
                style = MaterialTheme.typography.headlineSmall,
                minLines = 2,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(
                    if (session.calibration == null) {
                        Res.string.room_correction_hold_still
                    } else {
                        Res.string.room_correction_hold_still_aim_maker
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val playing = session.sweep?.takeIf { session.state == RoomCorrectionState.MEASURING }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            SpotMap(session, room = room, playingChannel = playing?.channel)
        }
        SpotStage(session, state.countdown)
        SessionErrorCard(session)
        IssueCards(
            shownIssues(session),
            room = room,
            canSetVolume = session.canSetVolume,
            onMeasureAgain = keptSpotWithIssues(session)
                ?.takeIf { session.idle && !state.busy && state.countdown == null }
                ?.let { index -> { viewModel.measureAgain(index) } },
        )
        MicrophoneCard(session, state, viewModel::reconnectMicrophone)
    }
    if (confirmFinish) {
        FinishDialog(
            kept = session.keptSpots,
            recommended = session.spotsRecommended,
            onFinish = {
                confirmFinish = false
                viewModel.finish()
            },
            onDismiss = { confirmFinish = false },
        )
    }
}

@Composable
private fun spotHeading(session: RoomCorrectionSession, room: Boolean): String = when {
    session.allSpotsDone && room -> stringResource(Res.string.room_correction_last_spot_done)

    session.allSpotsDone ->
        pluralStringResource(Res.plurals.room_correction_all_spots_done, session.spotsMax, session.spotsMax)

    // The hint of a room asks for a new place.
    room && session.measuredBefore -> stringResource(Res.string.room_correction_measure_spot, currentSpot(session))

    else -> spotTitle(session.spotHint, room)?.let { stringResource(it) }
        ?: stringResource(Res.string.room_correction_spot_title, currentSpot(session))
}

/** The time the measurement still takes, in whole minutes above one minute. */
@Composable
private fun timeLeftText(seconds: Int): String? = when {
    seconds <= 0 -> null
    seconds < SECONDS_PER_MINUTE -> stringResource(Res.string.room_correction_under_a_minute_left)
    else -> ((seconds + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE).let {
        pluralStringResource(Res.plurals.room_correction_minutes_left, it, it)
    }
}

private const val SECONDS_PER_MINUTE = 60
