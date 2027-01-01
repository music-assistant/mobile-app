package io.music_assistant.client.ui.compose.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.client.Bookmark
import io.music_assistant.client.ui.utils.OverflowMenuButton
import io.music_assistant.client.ui.utils.OverflowMenuOption
import io.music_assistant.client.utils.formatDuration
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.bookmark_name
import musicassistantclient.composeapp.generated.resources.common_cancel
import musicassistantclient.composeapp.generated.resources.common_delete
import musicassistantclient.composeapp.generated.resources.common_save
import musicassistantclient.composeapp.generated.resources.delete_bookmark
import musicassistantclient.composeapp.generated.resources.delete_bookmark_confirm
import musicassistantclient.composeapp.generated.resources.play_from_position
import musicassistantclient.composeapp.generated.resources.rename_bookmark
import org.jetbrains.compose.resources.stringResource
import kotlin.time.DurationUnit

/** The position of a bookmark as the app shows it, and the default name of a new bookmark. */
fun bookmarkPosition(start: Double): String = start.formatDuration(DurationUnit.SECONDS)

/**
 * A bookmark in a chapter list: its icon, name and position. A tap plays it with [onClick]; the
 * menu offers the same, and rename and delete for an editable bookmark. [enabled] false dims the
 * row and turns the play actions off, for a copy that cannot play.
 */
@Composable
fun BookmarkRow(
    bookmark: Bookmark,
    enabled: Boolean,
    tint: Color,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val position = bookmarkPosition(bookmark.start)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).alpha(if (enabled) 1f else DISABLED_ALPHA),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Bookmark,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.padding(end = 8.dp).size(18.dp),
            )
            Text(
                text = bookmark.name,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = position,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        OverflowMenuButton(
            options = buildList {
                add(
                    OverflowMenuOption(
                        title = stringResource(Res.string.play_from_position, position),
                        icon = Icons.Default.PlayArrow,
                        enabled = enabled,
                        onClick = onClick,
                    ),
                )
                if (bookmark.editable) {
                    add(
                        OverflowMenuOption(
                            title = stringResource(Res.string.rename_bookmark),
                            icon = Icons.Default.Edit,
                            onClick = onRename,
                        ),
                    )
                    add(
                        OverflowMenuOption(
                            title = stringResource(Res.string.delete_bookmark),
                            icon = Icons.Default.Delete,
                            onClick = onDelete,
                        ),
                    )
                }
            },
        ) { open ->
            IconButton(onClick = open, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = bookmark.name,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/** Asks for the name of a new or a renamed bookmark. Save is off while the name is blank. */
@Composable
fun BookmarkNameDialog(
    title: String,
    initialName: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(TextFieldValue(initialName, TextRange(0, initialName.length))) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val save = {
        name.text.trim().takeIf { it.isNotEmpty() }?.let {
            onSave(it)
            onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(Res.string.bookmark_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
            )
        },
        confirmButton = {
            TextButton(onClick = { save() }, enabled = name.text.isNotBlank()) {
                Text(stringResource(Res.string.common_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.common_cancel)) }
        },
    )
}

/** The dialogs of the bookmark menu: rename and delete, for the bookmark that the user picked. */
@Composable
fun BookmarkEditDialogs(
    renaming: Bookmark?,
    deleting: Bookmark?,
    onRename: (Bookmark, String) -> Unit,
    onDelete: (Bookmark) -> Unit,
    onDismiss: () -> Unit,
) {
    renaming?.let { bookmark ->
        BookmarkNameDialog(
            title = stringResource(Res.string.rename_bookmark),
            initialName = bookmark.name,
            onSave = { onRename(bookmark, it) },
            onDismiss = onDismiss,
        )
    }
    deleting?.let { bookmark ->
        ConfirmationDialog(
            title = stringResource(Res.string.delete_bookmark),
            message = stringResource(Res.string.delete_bookmark_confirm, bookmark.name),
            confirmLabel = stringResource(Res.string.common_delete),
            onConfirm = { onDelete(bookmark) },
            onDismiss = onDismiss,
        )
    }
}

private const val DISABLED_ALPHA = 0.5f
