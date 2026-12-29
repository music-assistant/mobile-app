package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_advanced_collapse
import musicassistantclient.room_correction.generated.resources.room_correction_advanced_expand
import org.jetbrains.compose.resources.stringResource

/** A quiet link that shows or hides the advanced settings below it. */
@Composable
internal fun AdvancedLink(expanded: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    TextButton(onClick = onToggle, modifier = modifier) {
        Text(
            stringResource(
                if (expanded) Res.string.room_correction_advanced_collapse else Res.string.room_correction_advanced_expand,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(
            if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp).size(18.dp),
        )
    }
}
