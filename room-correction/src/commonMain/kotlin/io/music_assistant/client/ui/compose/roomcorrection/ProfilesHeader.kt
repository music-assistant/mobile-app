package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.music_assistant.client.data.roomcorrection.needsMicrophone
import io.music_assistant.client.ui.utils.rememberMicrophonePermission
import kotlinx.coroutines.launch
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_mic_denied
import musicassistantclient.room_correction.generated.resources.room_correction_needs_direct_connection
import musicassistantclient.room_correction.generated.resources.room_correction_open_settings
import org.jetbrains.compose.resources.stringResource

/** What the profiles page shows above the list: why measuring is off, and the player's open measurement. */
@Composable
internal fun ProfilesHeader(state: RoomCorrectionViewModel.State, viewModel: RoomCorrectionViewModel) {
    val permission = rememberMicrophonePermission()
    var refused by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (state.remote) {
        NoticeCard(
            stringResource(Res.string.room_correction_needs_direct_connection),
            Icons.Outlined.Wifi,
            NoticeTone.INFO,
        )
    }
    state.open?.let { open ->
        OpenMeasurementCard(
            open,
            enabled = !state.busy,
            canContinue = !state.remote || !open.needsMicrophone,
            onContinue = {
                scope.launch {
                    // A measurement goes on recording on this phone, so it asks for the microphone like a start.
                    val granted = !open.needsMicrophone || permission.isGranted() || permission.request()
                    refused = !granted
                    if (granted) viewModel.continueOpen()
                }
            },
            onStop = viewModel::stopOpen,
        )
        if (refused) {
            Text(
                stringResource(Res.string.room_correction_mic_denied),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = permission::openSettings) {
                Text(stringResource(Res.string.room_correction_open_settings))
            }
        }
    }
}
