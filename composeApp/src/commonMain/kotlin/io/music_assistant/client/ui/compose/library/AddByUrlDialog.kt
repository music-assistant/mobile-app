package io.music_assistant.client.ui.compose.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.client.MediaType
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.add_by_url_name_label
import musicassistantclient.composeapp.generated.resources.add_by_url_radio_title
import musicassistantclient.composeapp.generated.resources.add_by_url_track_title
import musicassistantclient.composeapp.generated.resources.add_by_url_url_label
import musicassistantclient.composeapp.generated.resources.common_add
import musicassistantclient.composeapp.generated.resources.common_cancel
import org.jetbrains.compose.resources.stringResource

/**
 * Prompts for a stream or track URL and an optional display name to add to the library.
 */
@Composable
fun AddByUrlDialog(
    mediaType: MediaType,
    onDismiss: () -> Unit,
    onAdd: (url: String, name: String) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val submit = {
        url.trim().takeIf { it.isNotEmpty() }?.let { trimmedUrl ->
            onAdd(trimmedUrl, name.trim())
        }
    }

    val titleRes = when (mediaType) {
        MediaType.RADIO -> Res.string.add_by_url_radio_title
        else -> Res.string.add_by_url_track_title
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(titleRes)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(Res.string.add_by_url_url_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next,
                    ),
                )
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth(),
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.add_by_url_name_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            submit()
                        },
                    ),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { submit() },
                enabled = url.trim().isNotEmpty(),
            ) {
                Text(stringResource(Res.string.common_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.common_cancel))
            }
        },
    )
}

