package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_adjust_sound
import musicassistantclient.room_correction.generated.resources.room_correction_headroom
import musicassistantclient.room_correction.generated.resources.room_correction_headroom_much
import musicassistantclient.room_correction.generated.resources.room_correction_listen
import musicassistantclient.room_correction.generated.resources.room_correction_quick
import musicassistantclient.room_correction.generated.resources.room_correction_result_title
import musicassistantclient.room_correction.generated.resources.room_correction_save_changes
import musicassistantclient.room_correction.generated.resources.room_correction_save_it
import org.jetbrains.compose.resources.stringResource

/** Listening to the result with the correction on and off while music plays, then saving it. */
@Composable
internal fun ResultStep(
    session: RoomCorrectionSession,
    state: RoomCorrectionViewModel.State,
    preview: ResultPreview.State,
    playerName: String,
    onPreview: (Boolean) -> Unit,
    onChangeSound: () -> Unit,
    onSave: () -> Unit,
    playerControls: @Composable (playerId: String, playerName: String) -> Unit,
) {
    val result = session.result
    StepLayout(
        actions = {
            StepButton(
                StepAction(
                    stringResource(
                        if (session.profileId != null) Res.string.room_correction_save_changes else Res.string.room_correction_save_it,
                    ),
                    enabled = !state.busy && result != null && !preview.updating && !preview.switching &&
                        !preview.comparingElsewhere,
                    onClick = onSave,
                ),
                filled = true,
                Modifier.fillMaxWidth(),
            )
            StepButton(
                StepAction(stringResource(Res.string.room_correction_adjust_sound), enabled = result != null) {
                    onChangeSound()
                },
                filled = false,
                Modifier.fillMaxWidth(),
            )
        },
    ) {
        StepTitle(
            stringResource(
                if (session.profileId != null) Res.string.room_correction_listen else Res.string.room_correction_result_title,
            ),
        )
        result ?: return@StepLayout
        if (result.quick) {
            NoticeCard(
                stringResource(Res.string.room_correction_quick),
                Icons.Outlined.Info,
                NoticeTone.INFO,
            )
        }
        SessionErrorCard(session)
        StepCard {
            playerControls(session.playerId, playerName)
            CorrectionSwitch(preview, onSelect = onPreview)
            if (preview.on != null && result.playsQuieter(preview.variant)) {
                NoticeCard(
                    stringResource(
                        if (result.playsMuchQuieter(preview.variant)) {
                            Res.string.room_correction_headroom_much
                        } else {
                            Res.string.room_correction_headroom
                        },
                    ),
                    Icons.Outlined.Info,
                    NoticeTone.INFO,
                )
            }
        }
    }
}
