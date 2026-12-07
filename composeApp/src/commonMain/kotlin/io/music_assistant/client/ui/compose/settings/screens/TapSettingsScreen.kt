package io.music_assistant.client.ui.compose.settings.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.data.ClickAction
import io.music_assistant.client.data.ClickActionPreference
import io.music_assistant.client.settings.ui.SettingsScreen
import io.music_assistant.client.settings.ui.SettingsSection
import io.music_assistant.client.ui.compose.settings.TapSettingsViewModel
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.settings_tap_album
import musicassistantclient.composeapp.generated.resources.settings_tap_artist
import musicassistantclient.composeapp.generated.resources.settings_tap_explanation
import musicassistantclient.composeapp.generated.resources.settings_tap_genre
import musicassistantclient.composeapp.generated.resources.settings_tap_open
import musicassistantclient.composeapp.generated.resources.settings_tap_play
import musicassistantclient.composeapp.generated.resources.settings_tap_playlist
import musicassistantclient.composeapp.generated.resources.settings_tap_podcast_episode
import musicassistantclient.composeapp.generated.resources.settings_tap_radio
import musicassistantclient.composeapp.generated.resources.settings_tap_track
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Settings → Tap & play: for each media type with a click action, whether a tap on an item opens it or
 * plays it. Each row carries the preference key as its test tag.
 */
@Composable
fun TapSettingsScreen(contentPadding: PaddingValues) {
    SettingsScreen(contentPadding = contentPadding) {
        TapSettingsSection()
    }
}

@Composable
private fun TapSettingsSection() {
    val viewModel = koinViewModel<TapSettingsViewModel>()
    val clickActions by viewModel.clickActions.collectAsStateWithLifecycle()

    SettingsSection {
        Text(
            text = stringResource(Res.string.settings_tap_explanation),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ClickActionPreference.entries.forEach { preference ->
            ClickActionChoice(
                label = stringResource(preference.label()),
                selected = clickActions.getValue(preference),
                onSelect = { viewModel.setClickAction(preference, it) },
                modifier = Modifier.testTag(preference.key),
            )
        }
    }
}

@Composable
private fun ClickActionChoice(
    label: String,
    selected: ClickAction,
    onSelect: (ClickAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(top = 16.dp)) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            ClickAction.entries.forEachIndexed { index, action ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = ClickAction.entries.size),
                    onClick = { onSelect(action) },
                    selected = action == selected,
                    label = { Text(stringResource(action.label())) },
                )
            }
        }
    }
}

private fun ClickActionPreference.label(): StringResource = when (this) {
    ClickActionPreference.ARTIST -> Res.string.settings_tap_artist
    ClickActionPreference.ALBUM -> Res.string.settings_tap_album
    ClickActionPreference.PLAYLIST -> Res.string.settings_tap_playlist
    ClickActionPreference.GENRE -> Res.string.settings_tap_genre
    ClickActionPreference.TRACK -> Res.string.settings_tap_track
    ClickActionPreference.RADIO -> Res.string.settings_tap_radio
    ClickActionPreference.PODCAST_EPISODE -> Res.string.settings_tap_podcast_episode
}

private fun ClickAction.label(): StringResource = when (this) {
    ClickAction.BROWSE -> Res.string.settings_tap_open
    ClickAction.PLAY -> Res.string.settings_tap_play
}
