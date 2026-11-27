package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.music_assistant.client.ui.utils.rememberMicrophonePermission
import kotlinx.coroutines.launch
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_listening_title
import musicassistantclient.room_correction.generated.resources.room_correction_mic_denied
import musicassistantclient.room_correction.generated.resources.room_correction_microphone_rationale
import musicassistantclient.room_correction.generated.resources.room_correction_mode_room
import musicassistantclient.room_correction.generated.resources.room_correction_mode_room_description
import musicassistantclient.room_correction.generated.resources.room_correction_mode_seat
import musicassistantclient.room_correction.generated.resources.room_correction_mode_seat_description
import musicassistantclient.room_correction.generated.resources.room_correction_needs_direct_connection
import musicassistantclient.room_correction.generated.resources.room_correction_open_settings
import musicassistantclient.room_correction.generated.resources.room_correction_room_accent
import musicassistantclient.room_correction.generated.resources.room_correction_room_base
import musicassistantclient.room_correction.generated.resources.room_correction_seat_accent
import musicassistantclient.room_correction.generated.resources.room_correction_seat_base
import musicassistantclient.room_correction.generated.resources.room_correction_start_measuring
import musicassistantclient.room_correction.generated.resources.room_correction_time_note
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Picks the listening area. [onStart] runs once the microphone is allowed. */
@Composable
internal fun SetupStep(
    state: RoomCorrectionViewModel.State,
    viewModel: RoomCorrectionViewModel,
    onStart: () -> Unit,
) {
    val permission = rememberMicrophonePermission()
    var refused by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val start = StepAction(
        stringResource(Res.string.room_correction_start_measuring),
        enabled = !state.remote && !state.busy,
    ) {
        scope.launch {
            val granted = permission.isGranted() || permission.request()
            refused = !granted
            if (granted) onStart()
        }
    }
    StepLayout(
        actions = {
            if (refused) {
                Text(
                    stringResource(Res.string.room_correction_mic_denied),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
                StepButtons(
                    primary = start,
                    secondary = StepAction(
                        stringResource(Res.string.room_correction_open_settings),
                        onClick = permission::openSettings,
                    ),
                )
            } else {
                StepButtons(primary = start)
            }
        },
    ) {
        StepTitle(stringResource(Res.string.room_correction_listening_title))
        if (state.remote) {
            NoticeCard(
                stringResource(Res.string.room_correction_needs_direct_connection),
                Icons.Outlined.Wifi,
                NoticeTone.INFO,
            )
        } else {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MODES.forEach { mode ->
                    ModeCard(mode, selected = state.mode == mode.key) { viewModel.selectMode(mode.key) }
                }
            }
            InfoRow(Icons.Outlined.Schedule, stringResource(Res.string.room_correction_time_note))
            InfoRow(Icons.Outlined.Mic, stringResource(Res.string.room_correction_microphone_rationale))
            SetupSettings(
                state.mono,
                onMono = viewModel::setMono,
                keepRecordings = state.keepRecordings,
                onKeepRecordings = viewModel::keepRecordings.takeIf { state.canKeepRecordings },
            )
        }
    }
}

@Composable
private fun ModeCard(mode: Mode, selected: Boolean, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) colors.secondaryContainer else colors.surface,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface,
        border = if (selected) BorderStroke(2.dp, colors.primary) else BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
    ) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PictureTile { TwoToneIcon(mode.base, mode.accent) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(mode.title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(mode.description), style = MaterialTheme.typography.bodyMedium)
            }
            RadioButton(selected = selected, onClick = null)
        }
    }
}

private class Mode(
    val key: String,
    val title: StringResource,
    val description: StringResource,
    val base: DrawableResource,
    val accent: DrawableResource,
)

private val MODES = listOf(
    Mode(
        RoomCorrectionViewModel.MODE_SEAT,
        Res.string.room_correction_mode_seat,
        Res.string.room_correction_mode_seat_description,
        Res.drawable.room_correction_seat_base,
        Res.drawable.room_correction_seat_accent,
    ),
    Mode(
        RoomCorrectionViewModel.MODE_ROOM,
        Res.string.room_correction_mode_room,
        Res.string.room_correction_mode_room_description,
        Res.drawable.room_correction_room_base,
        Res.drawable.room_correction_room_accent,
    ),
)
