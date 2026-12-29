// Compose layout values (sizes, alphas, animation durations) are visual design tokens.
@file:Suppress("MagicNumber")

package io.music_assistant.client.ui.compose.home.players

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.ktor.http.encodeURLPathPart
import io.music_assistant.client.connection.ConnectionManager
import io.music_assistant.client.data.model.server.DspConfigPreset
import musicassistantclient.composeapp.generated.resources.*
import musicassistantclient.composeapp.generated.resources.Res
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
fun DspSettingsDialog(
    playerId: String,
    dspSettingsViewModel: DspSettingsViewModel,
    onDismissRequest: () -> Unit,
) {
    DisposableEffect(playerId) {
        dspSettingsViewModel.load(playerId)
        onDispose { dspSettingsViewModel.close() }
    }

    val state by dspSettingsViewModel.state.collectAsStateWithLifecycle()
    val applying by dspSettingsViewModel.applyingShown.collectAsStateWithLifecycle()

    Dialog(onDismissRequest = onDismissRequest) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
        ) {
            Box(modifier = Modifier.padding(vertical = 16.dp)) {
                Column {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            stringResource(Res.string.dsp_title),
                            style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.weight(1f),
                        )
                        if (applying) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(
                                stringResource(Res.string.dsp_applying),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (state.saveFailed) {
                        Text(
                            stringResource(Res.string.dsp_save_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                        )
                    }

                    when (val s = state) {
                        is DspSettingsViewModel.DspDialogState.Loading -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        }

                        is DspSettingsViewModel.DspDialogState.Error -> {
                            Text(
                                stringResource(Res.string.dsp_error),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(16.dp),
                            )
                        }

                        is DspSettingsViewModel.DspDialogState.Content -> {
                            DspContent(
                                state = s,
                                onToggleEnabled = { dspSettingsViewModel.toggleEnabled(playerId) },
                                onApplyPreset = { dspSettingsViewModel.applyPreset(playerId, it) },
                                // Takes what the link below leaves over, and scrolls on a short screen.
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            EditInWebLine(playerId)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DspContent(
    state: DspSettingsViewModel.DspDialogState.Content,
    onToggleEnabled: () -> Unit,
    onApplyPreset: (DspConfigPreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier.padding(top = 16.dp).heightIn(max = 400.dp)) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(Res.string.dsp_enable),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Switch(
                    checked = state.config.enabled,
                    onCheckedChange = { onToggleEnabled() },
                    enabled = state.editable,
                )
            }
        }

        if (state.presets.isNotEmpty()) {
            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                Text(
                    stringResource(Res.string.dsp_presets),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            items(state.presets, key = { it.presetId to it.name }) { preset ->
                val presetKey = preset.presetId to preset.name
                val isApplied = state.appliedPresetKey == presetKey
                val iconSize = 20.dp

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = state.editable) { onApplyPreset(preset) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(modifier = Modifier.size(iconSize)) {
                        if (isApplied) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = stringResource(Res.string.cd_applied),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(iconSize),
                            )
                        }
                    }
                    Text(
                        preset.name,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

/** Opens the server's DSP page of [playerId], left out on a connection without a server address. */
@Composable
private fun EditInWebLine(playerId: String) {
    val baseUrl by koinInject<ConnectionManager>().serverBaseUrl.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val url = baseUrl?.let { "$it/#/settings/editplayer/${playerId.encodeURLPathPart()}/dsp" } ?: return
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Text(
        stringResource(Res.string.dsp_edit_in_web),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { uriHandler.openUri(url) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
}
