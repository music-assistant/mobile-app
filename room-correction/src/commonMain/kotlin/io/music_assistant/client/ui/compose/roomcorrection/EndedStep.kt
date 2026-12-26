package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_done
import musicassistantclient.room_correction.generated.resources.room_correction_error_idle_closed_adjust
import musicassistantclient.room_correction.generated.resources.room_correction_stopped_elsewhere
import musicassistantclient.room_correction.generated.resources.room_correction_stopped_title
import musicassistantclient.room_correction.generated.resources.room_correction_stopped_title_adjust
import musicassistantclient.room_correction.generated.resources.room_correction_try_again
import org.jetbrains.compose.resources.stringResource

/** A measurement or a change of a saved correction that failed or was cancelled. */
@Composable
internal fun EndedStep(session: RoomCorrectionSession, onDone: () -> Unit, onTryAgain: () -> Unit) {
    val adjusting = session.profileId != null
    StepLayout(
        actions = {
            StepButtons(
                primary = StepAction(stringResource(Res.string.room_correction_try_again), onClick = onTryAgain),
                secondary = StepAction(stringResource(Res.string.room_correction_done), onClick = onDone),
            )
        },
    ) {
        CenteredMessage {
            Icon(
                Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(64.dp),
            )
            Text(
                stringResource(
                    if (adjusting) Res.string.room_correction_stopped_title_adjust else Res.string.room_correction_stopped_title,
                ),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            // Without an error the session was ended from outside this screen.
            Text(
                when {
                    adjusting && session.error == IDLE_CLOSED_ERROR -> stringResource(
                        Res.string.room_correction_error_idle_closed_adjust,
                    )
                    else -> session.error?.let { errorText(it) } ?: stringResource(Res.string.room_correction_stopped_elsewhere)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun CenteredMessage(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) { content() }
}
