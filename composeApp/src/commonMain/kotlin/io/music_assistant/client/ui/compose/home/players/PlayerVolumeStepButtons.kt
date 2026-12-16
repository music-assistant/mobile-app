package io.music_assistant.client.ui.compose.home.players

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import io.music_assistant.client.ui.alphaOn
import io.music_assistant.client.ui.compose.common.icons.VolumeIcon
import io.music_assistant.client.ui.compose.common.icons.VolumeMutedIcon
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.cd_mute
import musicassistantclient.composeapp.generated.resources.cd_unmute
import musicassistantclient.composeapp.generated.resources.cd_volume_down
import musicassistantclient.composeapp.generated.resources.cd_volume_up
import org.jetbrains.compose.resources.stringResource

/**
 * The volume row for a player that only steps its volume: the mute toggle and two step targets
 * in the same 36 dp band as the slider, with the mute icon where the slider row keeps it.
 */
@Composable
internal fun PlayerVolumeStepButtons(
    modifier: Modifier = Modifier,
    tint: Color,
    muted: Boolean,
    canMute: Boolean,
    onToggleMute: () -> Unit,
    onVolumeDown: () -> Unit,
    onVolumeUp: () -> Unit,
) {
    Row(
        modifier = modifier.padding(horizontal = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            modifier = Modifier
                .size(24.dp)
                .alphaOn(canMute)
                .clickable(enabled = canMute) { onToggleMute() },
            imageVector = if (muted) VolumeMutedIcon else VolumeIcon,
            contentDescription = stringResource(if (muted) Res.string.cd_unmute else Res.string.cd_mute),
            tint = tint,
        )
        VolumeStepButtons(
            modifier = Modifier.weight(1f),
            tint = tint,
            onVolumeDown = onVolumeDown,
            onVolumeUp = onVolumeUp,
        )
    }
}

/**
 * The two step targets of a player without a settable level. The caller bounds the height, like
 * the 36 dp band of the expanded player or the row of the group sheet.
 */
@Composable
internal fun VolumeStepButtons(
    modifier: Modifier = Modifier,
    tint: Color,
    onVolumeDown: () -> Unit,
    onVolumeUp: () -> Unit,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StepButton(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            tint = tint,
            description = stringResource(Res.string.cd_volume_down),
            icon = Icons.Default.Remove,
            onClick = onVolumeDown,
        )
        StepButton(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            tint = tint,
            description = stringResource(Res.string.cd_volume_up),
            icon = Icons.Default.Add,
            onClick = onVolumeUp,
        )
    }
}

@Composable
private fun StepButton(
    modifier: Modifier,
    tint: Color,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            // The glyph has no description of its own, and clearing the children keeps a
            // screen reader from reading it next to the action.
            .clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
    }
}
