package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.ui.utils.MenuItem
import io.music_assistant.client.ui.utils.OverflowMenuContent
import io.music_assistant.client.ui.utils.OverflowMenuEntry
import io.music_assistant.client.ui.utils.OverflowMenuOption
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_action
import musicassistantclient.room_correction.generated.resources.room_correction_not_measured
import musicassistantclient.room_correction.generated.resources.room_correction_off
import musicassistantclient.room_correction.generated.resources.room_correction_paused_in_group
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The room correction of [playerId] with a switch once it has a profile. [onOpen] opens its profiles. */
public fun roomCorrectionMenuEntry(playerId: String, onOpen: () -> Unit): OverflowMenuEntry =
    OverflowMenuContent { onClose -> RoomCorrectionMenuItem(playerId, onOpen, onClose) }

@Composable
private fun RoomCorrectionMenuItem(playerId: String, onOpen: () -> Unit, onClose: () -> Unit) {
    val viewModel = koinViewModel<RoomCorrectionProfilesViewModel>(key = "room-correction-$playerId") {
        parametersOf(playerId)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    OverflowMenuOption(
        title = stringResource(Res.string.room_correction_action),
        subtitle = state.error?.let { errorText(it) } ?: roomCorrectionSubtitle(state),
        icon = Icons.Default.GraphicEq,
        trailingContent = state.chosen?.let {
            {
                Switch(checked = state.active != null, onCheckedChange = viewModel::setEnabled)
            }
        },
        onClick = onOpen,
    ).MenuItem(onClose)
}

/** The profile that plays and whether grouping pauses it, Off, Not measured, or why the profiles did not load. */
@Composable
private fun roomCorrectionSubtitle(state: RoomCorrectionProfilesViewModel.State): String? {
    val profiles = state.profiles ?: return state.loadError?.let { errorText(it) }
    val paused = stringResource(Res.string.room_correction_paused_in_group).takeIf { state.pausedInGroup }
    return when {
        profiles.isEmpty() -> stringResource(Res.string.room_correction_not_measured)
        else -> state.active?.let { listOfNotNull(it.name, paused).joinToString(" · ") }
            ?: stringResource(Res.string.room_correction_off)
    }
}
