package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.GroupWork
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionProfile
import io.music_assistant.client.data.roomcorrection.CommandError
import io.music_assistant.client.ui.utils.OverflowMenuButton
import io.music_assistant.client.ui.utils.OverflowMenuOption
import io.music_assistant.client.utils.formatLocalDateTime
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_cancel
import musicassistantclient.room_correction.generated.resources.room_correction_delete
import musicassistantclient.room_correction.generated.resources.room_correction_delete_text
import musicassistantclient.room_correction.generated.resources.room_correction_delete_text_recordings
import musicassistantclient.room_correction.generated.resources.room_correction_delete_title
import musicassistantclient.room_correction.generated.resources.room_correction_empty
import musicassistantclient.room_correction.generated.resources.room_correction_load_failed
import musicassistantclient.room_correction.generated.resources.room_correction_more
import musicassistantclient.room_correction.generated.resources.room_correction_name
import musicassistantclient.room_correction.generated.resources.room_correction_off
import musicassistantclient.room_correction.generated.resources.room_correction_paused
import musicassistantclient.room_correction.generated.resources.room_correction_profiles_intro
import musicassistantclient.room_correction.generated.resources.room_correction_rename
import musicassistantclient.room_correction.generated.resources.room_correction_save
import musicassistantclient.room_correction.generated.resources.room_correction_try_again
import musicassistantclient.room_correction.generated.resources.room_correction_update_server
import org.jetbrains.compose.resources.stringResource

/**
 * Off or one of the player's saved corrections. [actions] are pinned below the list, [header] shows above it and
 * [profileOptions] adds entries to the menu of a correction.
 */
@Composable
internal fun ProfilesStep(
    state: RoomCorrectionProfilesViewModel.State,
    playerName: String,
    viewModel: RoomCorrectionProfilesViewModel,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
    header: @Composable ColumnScope.() -> Unit = {},
    profileOptions: @Composable (RoomCorrectionProfile) -> List<OverflowMenuOption> = { emptyList() },
) {
    val profiles = state.profiles.takeIf { state.loaded }
    val loadError = state.loadError ?: state.settingError
    StepLayout(actions = actions) {
        Text(
            stringResource(Res.string.room_correction_profiles_intro),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (profiles != null) header()
        when {
            profiles == null && loadError?.code == CommandError.UNSUPPORTED -> NoticeCard(
                stringResource(Res.string.room_correction_update_server),
                Icons.Outlined.CloudOff,
                NoticeTone.ERROR,
            )

            profiles == null && loadError != null -> {
                NoticeCard(
                    stringResource(Res.string.room_correction_load_failed),
                    Icons.Outlined.CloudOff,
                    NoticeTone.ERROR,
                )
                TextButton(onClick = viewModel::retry) { Text(stringResource(Res.string.room_correction_try_again)) }
            }

            profiles == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            profiles.isEmpty() -> StepCard {
                Text(stringResource(Res.string.room_correction_empty), style = MaterialTheme.typography.bodyLarge)
            }

            else -> {
                if (state.pausedInGroup && state.enabled) {
                    NoticeCard(
                        stringResource(Res.string.room_correction_paused, playerName),
                        Icons.Outlined.GroupWork,
                        NoticeTone.WARNING,
                    )
                }
                ProfileList(state, profiles, viewModel, profileOptions)
            }
        }
    }
}

@Composable
private fun ProfileList(
    state: RoomCorrectionProfilesViewModel.State,
    profiles: List<RoomCorrectionProfile>,
    viewModel: RoomCorrectionProfilesViewModel,
    profileOptions: @Composable (RoomCorrectionProfile) -> List<OverflowMenuOption>,
) {
    var renaming by remember { mutableStateOf<RoomCorrectionProfile?>(null) }
    var deleting by remember { mutableStateOf<RoomCorrectionProfile?>(null) }
    StepCard {
        Column(Modifier.selectableGroup()) {
            ProfileRow(stringResource(Res.string.room_correction_off), null, selected = !state.enabled) {
                viewModel.select(null)
            }
            profiles.forEach { profile ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ProfileRow(
                    title = profile.name,
                    subtitle = formatLocalDateTime(profile.createdAt),
                    selected = state.active?.profileId == profile.profileId,
                    menu = {
                        OverflowMenuButton(
                            options = profileOptions(profile) + listOf(
                                OverflowMenuOption(stringResource(Res.string.room_correction_rename)) {
                                    renaming = profile
                                },
                                OverflowMenuOption(
                                    stringResource(Res.string.room_correction_delete),
                                ) { deleting = profile },
                            ),
                        ) { onClick ->
                            IconButton(onClick = onClick) {
                                Icon(
                                    Icons.Default.MoreVert,
                                    contentDescription = stringResource(Res.string.room_correction_more),
                                )
                            }
                        }
                    },
                ) { viewModel.select(profile.profileId) }
            }
        }
    }
    renaming?.let { profile ->
        RenameDialog(
            name = profile.name,
            onRename = { viewModel.rename(profile.profileId, it) },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { profile ->
        ConfirmationDialog(
            title = stringResource(Res.string.room_correction_delete_title, profile.name),
            message = stringResource(
                if (state.deletesRecordings(profile)) {
                    Res.string.room_correction_delete_text_recordings
                } else {
                    Res.string.room_correction_delete_text
                },
            ),
            confirmLabel = stringResource(Res.string.room_correction_delete),
            onConfirm = { viewModel.delete(profile.profileId) },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun ProfileRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    menu: (@Composable () -> Unit)? = null,
    onSelect: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        menu?.invoke()
    }
}

@Composable
private fun RenameDialog(name: String, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    var value by remember { mutableStateOf(name) }
    val trimmed = value.trim()
    val confirm = {
        if (trimmed.isNotEmpty()) {
            onRename(trimmed)
            onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.room_correction_rename)) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(stringResource(Res.string.room_correction_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { confirm() }),
            )
        },
        confirmButton = {
            TextButton(onClick = confirm, enabled = trimmed.isNotEmpty()) {
                Text(stringResource(Res.string.room_correction_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.room_correction_cancel)) }
        },
    )
}
