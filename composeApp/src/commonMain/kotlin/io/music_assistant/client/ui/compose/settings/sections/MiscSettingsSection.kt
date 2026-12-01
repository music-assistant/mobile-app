package io.music_assistant.client.ui.compose.settings.sections

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.ui.compose.settings.SettingsViewModel
import io.music_assistant.client.utils.supportsVolumeKeyRouting
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.settings_allow_landscape
import musicassistantclient.composeapp.generated.resources.settings_allow_landscape_hint
import musicassistantclient.composeapp.generated.resources.settings_misc
import musicassistantclient.composeapp.generated.resources.settings_volume_keys_control_player
import musicassistantclient.composeapp.generated.resources.settings_volume_keys_control_player_hint
import org.jetbrains.compose.resources.stringResource

@Composable
fun MiscSettingsSection(viewModel: SettingsViewModel) {
    val allowLandscape by viewModel.allowLandscapeOnAllDevices.collectAsStateWithLifecycle()
    val volumeKeysControlPlayer by viewModel.volumeKeysControlSelectedPlayer.collectAsStateWithLifecycle()

    SettingsSection {
        SettingsSectionTitle(stringResource(Res.string.settings_misc))
        CheckboxSetting(
            checked = allowLandscape,
            onCheckedChange = viewModel::setAllowLandscapeOnAllDevices,
            label = stringResource(Res.string.settings_allow_landscape),
            hint = stringResource(Res.string.settings_allow_landscape_hint),
        )
        if (supportsVolumeKeyRouting) {
            CheckboxSetting(
                checked = volumeKeysControlPlayer,
                onCheckedChange = viewModel::setVolumeKeysControlSelectedPlayer,
                label = stringResource(Res.string.settings_volume_keys_control_player),
                hint = stringResource(Res.string.settings_volume_keys_control_player_hint),
            )
        }
    }
}

@Composable
private fun CheckboxSetting(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    hint: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
    Text(
        // Aligned under the label: the checkbox occupies a 48.dp touch target.
        modifier = Modifier.padding(start = 48.dp, bottom = 12.dp),
        text = hint,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
