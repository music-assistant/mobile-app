package io.music_assistant.client.ui.compose.home.players

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.music_assistant.client.ui.compose.common.providers.MdiIcon
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.cd_volume_down
import musicassistantclient.composeapp.generated.resources.cd_volume_up
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PlayerVolumeStepButtons(
    modifier: Modifier = Modifier,
    tint: Color,
    onVolumeDown: () -> Unit,
    onVolumeUp: () -> Unit,
) {
    val volumeDownDescription = stringResource(Res.string.cd_volume_down)
    val volumeUpDescription = stringResource(Res.string.cd_volume_up)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = volumeDownDescription },
            onClick = onVolumeDown,
        ) {
            MdiIcon(
                name = "mdi-volume-minus",
                modifier = Modifier.size(36.dp),
                tint = tint,
            )
        }
        IconButton(
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = volumeUpDescription },
            onClick = onVolumeUp,
        ) {
            MdiIcon(
                name = "mdi-volume-plus",
                modifier = Modifier.size(36.dp),
                tint = tint,
            )
        }
    }
}
