package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.runtime.Composable
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_speaker_all
import musicassistantclient.room_correction.generated.resources.room_correction_speaker_left
import musicassistantclient.room_correction.generated.resources.room_correction_speaker_right
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun speakerName(channel: String?): String = stringResource(
    when (channel) {
        "FL" -> Res.string.room_correction_speaker_left
        "FR" -> Res.string.room_correction_speaker_right
        else -> Res.string.room_correction_speaker_all
    },
)
