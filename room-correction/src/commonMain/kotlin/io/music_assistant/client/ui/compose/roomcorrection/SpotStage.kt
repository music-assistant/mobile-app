package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_get_in_position
import musicassistantclient.room_correction.generated.resources.room_correction_keep_still
import musicassistantclient.room_correction.generated.resources.room_correction_pilot_note
import musicassistantclient.room_correction.generated.resources.room_correction_spot_continue_note
import musicassistantclient.room_correction.generated.resources.room_correction_spot_ready
import musicassistantclient.room_correction.generated.resources.room_correction_spot_ready_mic
import org.jetbrains.compose.resources.stringResource

private enum class Stage { READY, COUNTDOWN, PLAYING, DONE }

/** What happens at the spot now, in a space as tall as its tallest content, so the page does not jump. */
@Composable
internal fun SpotStage(session: RoomCorrectionSession, countdown: Int?) {
    val outcome = spotOutcome(session)
    val stage = when {
        countdown != null -> Stage.COUNTDOWN
        session.state == RoomCorrectionState.MEASURING -> Stage.PLAYING
        outcome != null -> Stage.DONE
        else -> Stage.READY
    }
    val centered = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
    ReservedHeight(
        shown = stage.ordinal,
        variants = listOf(
            {
                Text(
                    stringResource(
                        if (session.calibration == null) {
                            Res.string.room_correction_spot_ready
                        } else {
                            Res.string.room_correction_spot_ready_mic
                        },
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = centered,
                )
            },
            {
                Column(centered, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${countdown ?: 0}", style = MaterialTheme.typography.displayMedium)
                    Text(
                        stringResource(Res.string.room_correction_get_in_position),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimedPhase(
                        stringResource(Res.string.room_correction_keep_still),
                        session.progress?.stepSecondsLeft,
                    ) {
                        FractionBar(recordingFraction(session) ?: sweepProgress(session))
                    }
                    Text(
                        stringResource(Res.string.room_correction_pilot_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            {
                Column(centered, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    outcome?.let {
                        Text(
                            stringResource(it.text, it.spot),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (it.kept) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                        if (it.continueNote) {
                            Text(
                                stringResource(Res.string.room_correction_spot_continue_note),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            },
        ),
    )
}
