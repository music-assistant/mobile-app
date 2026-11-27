package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DoorFront
import androidx.compose.material.icons.outlined.Speaker
import androidx.compose.runtime.Composable
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_got_it
import musicassistantclient.room_correction.generated.resources.room_correction_hold_accent
import musicassistantclient.room_correction.generated.resources.room_correction_hold_base
import musicassistantclient.room_correction.generated.resources.room_correction_intro_hold
import musicassistantclient.room_correction.generated.resources.room_correction_intro_hold_title
import musicassistantclient.room_correction.generated.resources.room_correction_intro_quiet
import musicassistantclient.room_correction.generated.resources.room_correction_intro_quiet_title
import musicassistantclient.room_correction.generated.resources.room_correction_intro_sounds
import musicassistantclient.room_correction.generated.resources.room_correction_intro_sounds_title
import musicassistantclient.room_correction.generated.resources.room_correction_intro_spots_room
import musicassistantclient.room_correction.generated.resources.room_correction_intro_spots_seat
import musicassistantclient.room_correction.generated.resources.room_correction_intro_spots_title
import musicassistantclient.room_correction.generated.resources.room_correction_intro_spots_title_room
import musicassistantclient.room_correction.generated.resources.room_correction_intro_title
import musicassistantclient.room_correction.generated.resources.room_correction_room_accent
import musicassistantclient.room_correction.generated.resources.room_correction_room_base
import musicassistantclient.room_correction.generated.resources.room_correction_spots_accent
import musicassistantclient.room_correction.generated.resources.room_correction_spots_base
import org.jetbrains.compose.resources.stringResource

/** How measuring works in [mode], before anything plays. */
@Composable
internal fun IntroStep(mode: String, busy: Boolean, onGotIt: () -> Unit) {
    StepLayout(
        actions = {
            StepButtons(primary = StepAction(stringResource(Res.string.room_correction_got_it), !busy, onGotIt))
        },
    ) {
        StepTitle(stringResource(Res.string.room_correction_intro_title))
        IntroItem(
            { IntroIcon(Icons.Outlined.Speaker) },
            stringResource(Res.string.room_correction_intro_sounds_title),
            stringResource(Res.string.room_correction_intro_sounds),
        )
        val room = mode == RoomCorrectionViewModel.MODE_ROOM
        IntroItem(
            {
                if (room) {
                    TwoToneIcon(Res.drawable.room_correction_room_base, Res.drawable.room_correction_room_accent)
                } else {
                    TwoToneIcon(Res.drawable.room_correction_spots_base, Res.drawable.room_correction_spots_accent)
                }
            },
            stringResource(
                if (room) Res.string.room_correction_intro_spots_title_room else Res.string.room_correction_intro_spots_title,
            ),
            stringResource(
                if (room) Res.string.room_correction_intro_spots_room else Res.string.room_correction_intro_spots_seat,
            ),
        )
        IntroItem(
            { TwoToneIcon(Res.drawable.room_correction_hold_base, Res.drawable.room_correction_hold_accent) },
            stringResource(Res.string.room_correction_intro_hold_title),
            stringResource(Res.string.room_correction_intro_hold),
        )
        IntroItem(
            { IntroIcon(Icons.Outlined.DoorFront) },
            stringResource(Res.string.room_correction_intro_quiet_title),
            stringResource(Res.string.room_correction_intro_quiet),
        )
    }
}
