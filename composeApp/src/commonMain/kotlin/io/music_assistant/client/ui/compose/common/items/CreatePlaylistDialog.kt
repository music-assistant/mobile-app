package io.music_assistant.client.ui.compose.common.items

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.NewPlaylist
import io.music_assistant.client.data.model.client.PlaylistTarget
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.stringResource
import io.music_assistant.client.ui.compose.common.menuHeightBound
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.common_cancel
import musicassistantclient.composeapp.generated.resources.common_create
import musicassistantclient.composeapp.generated.resources.playlist_create_contents_label
import musicassistantclient.composeapp.generated.resources.playlist_create_provider_label
import musicassistantclient.composeapp.generated.resources.playlist_create_title
import musicassistantclient.composeapp.generated.resources.playlist_name_label
import org.jetbrains.compose.resources.stringResource

/**
 * Asks for the name of a new playlist and, like the web frontend, for its provider ([targets],
 * the first is the default) and its item type. The [items] that go into the playlist decide the
 * type, so the type choice shows only for an empty playlist. Without [targets] the request names
 * no provider, and the server uses `builtin`.
 */
@Composable
fun CreatePlaylistDialog(
    targets: List<PlaylistTarget>,
    onDismiss: () -> Unit,
    onCreate: (NewPlaylist) -> Unit,
    items: List<AppMediaItem> = emptyList(),
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var playlistName by remember { mutableStateOf("") }
    var target by remember(targets) { mutableStateOf(targets.firstOrNull()) }
    var chosenType by remember(target) { mutableStateOf(target?.typeChoices?.firstOrNull()) }
    val typeChoices = target?.typeChoices.orEmpty().takeIf { items.isEmpty() }.orEmpty()

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val create = {
        playlistName.trim().takeIf { it.isNotEmpty() }?.let { name ->
            onCreate(NewPlaylist(name, target, target?.mediaTypesFor(items, chosenType).orEmpty()))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.playlist_create_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    value = playlistName,
                    onValueChange = { playlistName = it },
                    label = { Text(stringResource(Res.string.playlist_name_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            create()
                        },
                    ),
                )
                target?.takeIf { targets.size > 1 }?.let { selected ->
                    LabeledField(stringResource(Res.string.playlist_create_provider_label)) {
                        TargetDropdown(targets, selected) { target = it }
                    }
                }
                typeChoices.takeIf { it.isNotEmpty() }?.let { choices ->
                    LabeledField(stringResource(Res.string.playlist_create_contents_label)) {
                        TypeChoices(choices, chosenType) { chosenType = it }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { create() },
                enabled = playlistName.trim().isNotEmpty(),
            ) {
                Text(stringResource(Res.string.common_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.common_cancel))
            }
        },
    )
}

@Composable
private fun LabeledField(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TargetDropdown(
    targets: List<PlaylistTarget>,
    selected: PlaylistTarget,
    onSelect: (PlaylistTarget) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(4.dp)
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = selected.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            ExposedDropdownMenuDefaults.TrailingIcon(expanded)
        }
        ExposedDropdownMenu(
            modifier = Modifier.menuHeightBound(),
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            targets.forEach { target ->
                DropdownMenuItem(
                    text = { Text(target.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        onSelect(target)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun TypeChoices(
    choices: List<MediaType>,
    selected: MediaType?,
    onSelect: (MediaType) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEach { type ->
            Row(
                modifier = Modifier.selectable(
                    selected = type == selected,
                    onClick = { onSelect(type) },
                    role = Role.RadioButton,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = type == selected, onClick = null)
                Text(stringResource(type.stringResource()), modifier = Modifier.padding(end = 8.dp))
            }
        }
    }
}
