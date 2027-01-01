package io.music_assistant.client.ui.compose.item.artist

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.client.AlbumType
import io.music_assistant.client.data.model.client.pluralStringResource
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.cd_discography_types
import musicassistantclient.composeapp.generated.resources.discography_types_summary
import org.jetbrains.compose.resources.stringResource

/**
 * The release types of a discography row, like the web: a chip with a summary such as
 * "Albums +2" that opens a menu of every type. The menu stays open, so the user can tick
 * several types. The last ticked type cannot be unticked.
 */
@Composable
internal fun DiscographyTypePicker(
    row: ArtistRow,
    types: List<AlbumType>,
    onToggle: (AlbumType) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val first = types.firstOrNull()?.let { stringResource(it.pluralStringResource()) } ?: return
    val summary = if (types.size > 1) {
        stringResource(Res.string.discography_types_summary, first, types.size - 1)
    } else {
        first
    }
    val description = stringResource(Res.string.cd_discography_types, summary)
    Box {
        FilterChip(
            modifier = Modifier
                .testTag(ArtistRowSemantics.typePickerTag(row))
                .semantics { contentDescription = description },
            selected = true,
            onClick = { expanded = true },
            label = {
                Text(summary, modifier = Modifier.widthIn(max = 120.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ArtistRow.DISCOGRAPHY_TYPES.forEach { type ->
                val ticked = type in types
                DropdownMenuItem(
                    modifier = Modifier.testTag(ArtistRowSemantics.typeTag(type)),
                    text = { Text(stringResource(type.pluralStringResource())) },
                    leadingIcon = { Checkbox(checked = ticked, onCheckedChange = null) },
                    enabled = !(ticked && types.size == 1),
                    onClick = { onToggle(type) },
                )
            }
        }
    }
}

object ArtistRowSemantics {
    /** The release type picker of the discography [row]. */
    fun typePickerTag(row: ArtistRow): String = "DiscographyTypes:${row.key}"

    /** The menu entry of [type] in the open release type picker. */
    fun typeTag(type: AlbumType): String = "DiscographyType:${type.serverValue}"

    /** The edit-mode visibility switch of [row]. */
    fun rowSwitchTag(row: ArtistRow): String = "ArtistRowSwitch:${row.key}"
}
