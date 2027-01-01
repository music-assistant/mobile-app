package io.music_assistant.client.ui.compose.library

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.music_assistant.client.settings.SeriesGrouping
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.library_collection
import org.jetbrains.compose.resources.stringResource

@Composable
fun SeriesGroupingToggle(grouping: SeriesGrouping, onToggle: () -> Unit) {
    FilterChip(
        modifier = Modifier.padding(start = 12.dp),
        selected = grouping == SeriesGrouping.GROUPED,
        onClick = onToggle,
        label = { Text(stringResource(Res.string.library_collection)) },
        leadingIcon = {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.LibraryBooks,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        },
    )
}
