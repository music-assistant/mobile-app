package io.music_assistant.client.ui.compose.settings.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.discovery.HomePresence
import io.music_assistant.client.settings.SendspinConnectionAuth
import io.music_assistant.client.settings.SendspinConnectionSettings
import io.music_assistant.client.settings.SendspinPlayerSettings
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.settings.ui.SettingsScreen
import io.music_assistant.client.settings.ui.SettingsSectionTitle
import io.music_assistant.client.ui.compose.common.TvTextPreference
import io.music_assistant.client.ui.compose.common.displayName
import io.music_assistant.client.ui.compose.common.localizedDescription
import io.music_assistant.client.ui.compose.settings.LocalOnlyAwayViewModel
import io.music_assistant.client.ui.compose.settings.SendspinSettingsViewModel
import io.music_assistant.client.ui.utils.isTelevisionDevice
import io.music_assistant.client.utils.isIpPort
import io.music_assistant.client.utils.supportsHiResAudio
import io.music_assistant.client.utils.supportsServerVolume
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.SampleRateRange
import io.music_assistant.sendspin.api.estimatedBytesPerSecond
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.cd_collapse_sendspin_advanced
import musicassistantclient.composeapp.generated.resources.cd_expand_sendspin_advanced
import musicassistantclient.composeapp.generated.resources.common_cancel
import musicassistantclient.composeapp.generated.resources.dialog_interrupting_playback
import musicassistantclient.composeapp.generated.resources.dialog_interrupting_playback_confirm
import musicassistantclient.composeapp.generated.resources.dialog_interrupting_playback_message
import musicassistantclient.composeapp.generated.resources.settings_audiophile_mode
import musicassistantclient.composeapp.generated.resources.settings_audiophile_mode_dialog_confirm
import musicassistantclient.composeapp.generated.resources.settings_audiophile_mode_dialog_message
import musicassistantclient.composeapp.generated.resources.settings_audiophile_mode_dialog_title
import musicassistantclient.composeapp.generated.resources.settings_audiophile_mode_hint
import musicassistantclient.composeapp.generated.resources.settings_buffer_seconds_value
import musicassistantclient.composeapp.generated.resources.settings_buffer_size
import musicassistantclient.composeapp.generated.resources.settings_buffer_size_estimate
import musicassistantclient.composeapp.generated.resources.settings_buffer_size_hint
import musicassistantclient.composeapp.generated.resources.settings_codec_preference
import musicassistantclient.composeapp.generated.resources.settings_custom_sendspin
import musicassistantclient.composeapp.generated.resources.settings_custom_sendspin_ma_sign_in
import musicassistantclient.composeapp.generated.resources.settings_hi_res_audio
import musicassistantclient.composeapp.generated.resources.settings_hi_res_audio_hint
import musicassistantclient.composeapp.generated.resources.settings_hi_res_audio_lossless_only
import musicassistantclient.composeapp.generated.resources.settings_hi_res_audio_unsupported
import musicassistantclient.composeapp.generated.resources.settings_host
import musicassistantclient.composeapp.generated.resources.settings_local_only_away
import musicassistantclient.composeapp.generated.resources.settings_local_only_away_hint
import musicassistantclient.composeapp.generated.resources.settings_local_only_away_not_found
import musicassistantclient.composeapp.generated.resources.settings_local_player_clear_name
import musicassistantclient.composeapp.generated.resources.settings_path
import musicassistantclient.composeapp.generated.resources.settings_player_name
import musicassistantclient.composeapp.generated.resources.settings_port
import musicassistantclient.composeapp.generated.resources.settings_sendspin_advanced_summary
import musicassistantclient.composeapp.generated.resources.settings_sendspin_advanced_title
import musicassistantclient.composeapp.generated.resources.settings_sendspin_enable
import musicassistantclient.composeapp.generated.resources.settings_sendspin_explanation
import musicassistantclient.composeapp.generated.resources.settings_sendspin_reset_defaults
import musicassistantclient.composeapp.generated.resources.settings_sendspin_save_changes
import musicassistantclient.composeapp.generated.resources.settings_server_volume
import musicassistantclient.composeapp.generated.resources.settings_server_volume_hint
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.roundToInt

@Composable
fun SendspinSettingsScreen(
    contentPadding: PaddingValues,
    sendspinSettingsViewModel: SendspinSettingsViewModel,
    saveAlwaysEnabled: Boolean = false,
    onSaved: (() -> Unit)? = null,
) {
    SettingsScreen(contentPadding = contentPadding) {
        SendspinSettingsSection(sendspinSettingsViewModel, saveAlwaysEnabled, onSaved)
    }
}

@Composable
private fun SendspinSettingsSection(
    viewModel: SendspinSettingsViewModel,
    saveAlwaysEnabled: Boolean = false,
    onSaved: (() -> Unit)? = null,
) {
    val enabled by viewModel.enabled.collectAsStateWithLifecycle()
    val settings by viewModel.draft.collectAsStateWithLifecycle()
    val isSavable by viewModel.isSavable.collectAsStateWithLifecycle()
    val isResettable by viewModel.isResettable.collectAsStateWithLifecycle()
    val isConfirmationPending by viewModel.isConfirmationPending.collectAsStateWithLifecycle()

    if (isConfirmationPending) {
        InterruptPlaybackDialog(onConfirm = viewModel::confirm, onDismiss = viewModel::dismiss)
    }

    var showAdvancedConfig by rememberSaveable { mutableStateOf(settings.hasNonDefaultAdvancedSettings()) }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
            ),
            shape = RoundedCornerShape(12.dp),
        ) {
            Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
                SettingsSectionTitle(
                    text = stringResource(Res.string.settings_sendspin_enable),
                    enabled = enabled,
                    onEnabledChanged = viewModel::setEnabled,
                )
            }

            Text(
                text = stringResource(Res.string.settings_sendspin_explanation),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
            )
            DeviceNameSection(
                name = settings.name,
                onNameChange = { name -> viewModel.update { it.copy(name = name) } },
            )
            LocalOnlyAwaySection(localPlayerEnabled = enabled)
            CodecPreferenceSection(
                codec = settings.codecPreference,
                onCodecChange = { codec -> viewModel.update { it.copy(codecPreference = codec) } },
            )
            HiResAudioSection(
                settings = settings,
                onBitDepthChange = { depth -> viewModel.update { it.copy(bitDepth = depth) } },
            )
            AudiophileModeSection(
                settings = settings,
                onSampleRatesChange = { rates -> viewModel.update { it.copy(sampleRates = rates) } },
            )
            AdvancedConfigToggleSection(
                expanded = showAdvancedConfig,
                onToggle = { showAdvancedConfig = !showAdvancedConfig },
            )
            AnimatedVisibility(visible = showAdvancedConfig) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    CustomConnectionSection(
                        connection = settings.connectionOverride,
                        onConnectionChange = { connection ->
                            viewModel.update { it.copy(connectionOverride = connection) }
                        },
                    )
                    BufferSizeSection(
                        settings = settings,
                        onBufferSecondsChange = { seconds -> viewModel.update { it.copy(bufferSeconds = seconds) } },
                    )
                    if (supportsServerVolume) {
                        ServerVolumeSection(
                            serverVolume = settings.serverVolume,
                            onServerVolumeChange = { on -> viewModel.update { it.copy(serverVolume = on) } },
                        )
                    }
                }
            }
            ActionButtonsSection(
                isResettable = isResettable,
                onReset = viewModel::reset,
                // The onboarding continues through Save even when the switch alone is the
                // only change: turning it on applies at once, without a draft to save.
                isSavable = isSavable || saveAlwaysEnabled,
                onSave = {
                    viewModel.save()
                    onSaved?.invoke()
                },
            )
        }
    }
}

private fun SendspinPlayerSettings.hasNonDefaultAdvancedSettings(): Boolean =
    bufferSeconds != SendspinPlayerSettings.defaults.bufferSeconds ||
        connectionOverride.enabled ||
        effectiveServerVolume()

/** Opt-in, because the built-in player is private by default: the server may then change the device volume. */
@Composable
private fun ServerVolumeSection(
    serverVolume: Boolean,
    onServerVolumeChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.settings_server_volume),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(Res.string.settings_server_volume_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = serverVolume, onCheckedChange = onServerVolumeChange)
    }
}

/** Applies at once, like the switch of the player: it changes the player lists, not the player. */
@Composable
private fun LocalOnlyAwaySection(
    localPlayerEnabled: Boolean,
    viewModel: LocalOnlyAwayViewModel = koinViewModel(),
) {
    val checked by viewModel.enabled.collectAsStateWithLifecycle()
    val hasServer by viewModel.hasServer.collectAsStateWithLifecycle()
    val presence by viewModel.presence.collectAsStateWithLifecycle()

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.settings_local_only_away),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(Res.string.settings_local_only_away_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (presence == HomePresence.AWAY) {
                Text(
                    text = stringResource(Res.string.settings_local_only_away_not_found),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = viewModel::setEnabled,
            enabled = checked || localPlayerEnabled && hasServer,
        )
    }
}

@Composable
private fun InterruptPlaybackDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.dialog_interrupting_playback)) },
        text = { Text(stringResource(Res.string.dialog_interrupting_playback_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(Res.string.dialog_interrupting_playback_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.common_cancel))
            }
        },
    )
}

@Composable
private fun DeviceNameSection(
    name: String,
    onNameChange: (String) -> Unit,
) {
    if (isTelevisionDevice()) {
        TvTextPreference(
            label = stringResource(Res.string.settings_player_name),
            value = name,
            onSave = onNameChange,
        )
        return
    }

    val focusManager = LocalFocusManager.current

    OutlinedTextField(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        value = name,
        onValueChange = onNameChange,
        label = { Text(stringResource(Res.string.settings_player_name)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        trailingIcon = {
            if (name != SettingsRepository.DEVICE_NAME) {
                IconButton(onClick = { onNameChange(SettingsRepository.DEVICE_NAME) }) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = stringResource(Res.string.settings_local_player_clear_name),
                    )
                }
            }
        },
    )
}

@Composable
private fun CodecPreferenceSection(
    codec: AudioCodec,
    onCodecChange: (AudioCodec) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(Res.string.settings_codec_preference),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SettingsRepository.CODECS.forEachIndexed { index, option ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = SettingsRepository.CODECS.size,
                    ),
                    onClick = { onCodecChange(option) },
                    selected = option == codec,
                    label = { Text(option.displayName) },
                )
            }
        }
        Text(
            text = codec.localizedDescription(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AdvancedConfigToggleSection(
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(stringResource(Res.string.settings_sendspin_advanced_title)) },
        supportingContent = { Text(stringResource(Res.string.settings_sendspin_advanced_summary)) },
        trailingContent = {
            Icon(
                modifier = Modifier.size(24.dp),
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = stringResource(
                    if (expanded) Res.string.cd_collapse_sendspin_advanced else Res.string.cd_expand_sendspin_advanced,
                ),
            )
        },
        modifier = Modifier.clickable(onClick = onToggle),
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
        ),
    )
}

@Composable
private fun ActionButtonsSection(
    isResettable: Boolean,
    onReset: () -> Unit,
    isSavable: Boolean,
    onSave: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(
            modifier = Modifier.weight(1f),
            onClick = onReset,
            contentPadding = PaddingValues(0.dp),
            enabled = isResettable,
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = null,
                modifier = Modifier.padding(end = 8.dp),
            )
            Text(stringResource(Res.string.settings_sendspin_reset_defaults))
        }
        FilledTonalButton(
            modifier = Modifier.weight(1f),
            onClick = onSave,
            enabled = isSavable,
            contentPadding = PaddingValues(0.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                modifier = Modifier.padding(end = 8.dp),
            )
            Text(stringResource(Res.string.settings_sendspin_save_changes))
        }
    }
}

@Composable
private fun CustomConnectionSection(
    connection: SendspinConnectionSettings,
    onConnectionChange: (SendspinConnectionSettings) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Res.string.settings_custom_sendspin),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Checkbox(
                checked = connection.enabled,
                onCheckedChange = { onConnectionChange(connection.copy(enabled = it)) },
            )
        }

        SingleChoiceSegmentedButtonRow {
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                onClick = { onConnectionChange(connection.copy(tls = false)) },
                selected = !connection.tls,
                enabled = connection.enabled,
                label = { Text("ws://") },
            )
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                onClick = { onConnectionChange(connection.copy(tls = true)) },
                selected = connection.tls,
                enabled = connection.enabled,
                label = { Text("wss://") },
            )
        }
        ConnectionFieldsSection(connection = connection, onConnectionChange = onConnectionChange)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Res.string.settings_custom_sendspin_ma_sign_in),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Checkbox(
                checked = connection.auth == SendspinConnectionAuth.MUSIC_ASSISTANT,
                onCheckedChange = { signIn ->
                    val auth = if (signIn) SendspinConnectionAuth.MUSIC_ASSISTANT else SendspinConnectionAuth.NONE
                    onConnectionChange(connection.copy(auth = auth))
                },
                enabled = connection.enabled,
            )
        }
    }
}

@Composable
private fun ConnectionFieldsSection(
    connection: SendspinConnectionSettings,
    onConnectionChange: (SendspinConnectionSettings) -> Unit,
) {
    if (isTelevisionDevice()) {
        Column {
            TvTextPreference(
                label = stringResource(Res.string.settings_host),
                value = connection.host,
                onSave = { onConnectionChange(connection.copy(host = it)) },
                enabled = connection.enabled,
            )
            TvTextPreference(
                label = stringResource(Res.string.settings_port),
                value = connection.port.toString(),
                onSave = { onConnectionChange(connection.copy(port = it.toPortOrDefault())) },
                enabled = connection.enabled,
                keyboardType = KeyboardType.Number,
                validate = { it.isEmpty() || it.isIpPort() },
            )
            TvTextPreference(
                label = stringResource(Res.string.settings_path),
                value = connection.path,
                onSave = { onConnectionChange(connection.copy(path = it)) },
                enabled = connection.enabled,
            )
        }
        return
    }

    val focusManager = LocalFocusManager.current

    var isPortFocused by remember { mutableStateOf(false) }
    var isPathFocused by remember { mutableStateOf(false) }

    // Raw text so the field can be cleared while editing; empty means the default port.
    var portText by remember { mutableStateOf(connection.port.toString()) }
    LaunchedEffect(connection.port) {
        if (portText.toPortOrDefault() != connection.port) portText = connection.port.toString()
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            modifier = Modifier
                .weight(if (isPortFocused || isPathFocused) 1f else 2f)
                .padding(bottom = 12.dp),
            value = connection.host,
            onValueChange = { onConnectionChange(connection.copy(host = it)) },
            label = { SingleLineText(stringResource(Res.string.settings_host)) },
            singleLine = true,
            placeholder = { SingleLineText("example.com") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(FocusDirection.Down) },
            ),
            enabled = connection.enabled,
        )
        OutlinedTextField(
            modifier = Modifier
                .onFocusChanged { isPortFocused = it.isFocused }
                .weight(if (isPortFocused) 2f else 1f)
                .padding(bottom = 12.dp),
            value = portText,
            onValueChange = { text ->
                text.takeIf { it.length <= MAX_PORT_LENGTH && it.all(Char::isDigit) }?.let {
                    portText = it
                    onConnectionChange(connection.copy(port = it.toPortOrDefault()))
                }
            },
            label = { SingleLineText(stringResource(Res.string.settings_port)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Next,
            ),
            placeholder = { SingleLineText(SettingsRepository.DEFAULT_SENDSPIN_PORT.toString()) },
            keyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(FocusDirection.Next) },
            ),
            enabled = connection.enabled,
        )
        OutlinedTextField(
            modifier = Modifier
                .onFocusChanged { isPathFocused = it.isFocused }
                .weight(if (isPathFocused) 2f else 1f)
                .padding(bottom = 12.dp),
            value = connection.path,
            onValueChange = { onConnectionChange(connection.copy(path = it)) },
            placeholder = { SingleLineText(SettingsRepository.DEFAULT_SENDSPIN_PATH) },
            label = { SingleLineText(stringResource(Res.string.settings_path)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            enabled = connection.enabled,
        )
    }
}

@Composable
private fun SingleLineText(text: String) {
    Text(
        text = text,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
    )
}

private const val MAX_PORT_LENGTH = 5

/** One decimal, rounded: "1.9". */
private fun Long.toMegabytes(): String {
    val tenths = (this * TENTHS + SettingsRepository.BYTES_PER_MB / 2) / SettingsRepository.BYTES_PER_MB
    return "${tenths / TENTHS}.${tenths % TENTHS}"
}

private const val TENTHS = 10

private fun String.toPortOrDefault(): Int = toIntOrNull() ?: SettingsRepository.DEFAULT_SENDSPIN_PORT

@Composable
private fun HiResAudioSection(
    settings: SendspinPlayerSettings,
    onBitDepthChange: (Int) -> Unit,
) {
    val available = settings.hiResAvailable()
    ListItem(
        headlineContent = { Text(stringResource(Res.string.settings_hi_res_audio)) },
        supportingContent = {
            Text(
                stringResource(
                    when {
                        !supportsHiResAudio -> Res.string.settings_hi_res_audio_unsupported
                        !available -> Res.string.settings_hi_res_audio_lossless_only
                        else -> Res.string.settings_hi_res_audio_hint
                    },
                ),
            )
        },
        trailingContent = {
            Switch(
                checked = settings.effectiveBitDepth() == SettingsRepository.BIT_DEPTH_HI_RES,
                onCheckedChange = { hiRes ->
                    onBitDepthChange(
                        if (hiRes) SettingsRepository.BIT_DEPTH_HI_RES else SettingsRepository.BIT_DEPTH_DEFAULT,
                    )
                },
                enabled = available,
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

/** Turning the mode on asks first: it helps only on a few outputs and costs memory and data. */
@Composable
private fun AudiophileModeSection(
    settings: SendspinPlayerSettings,
    onSampleRatesChange: (SampleRateRange) -> Unit,
) {
    var showWarning by rememberSaveable { mutableStateOf(false) }
    if (showWarning) {
        AlertDialog(
            onDismissRequest = { showWarning = false },
            title = { Text(stringResource(Res.string.settings_audiophile_mode_dialog_title)) },
            text = { Text(stringResource(Res.string.settings_audiophile_mode_dialog_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showWarning = false
                    onSampleRatesChange(SampleRateRange.HIGH)
                }) {
                    Text(stringResource(Res.string.settings_audiophile_mode_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showWarning = false }) {
                    Text(stringResource(Res.string.common_cancel))
                }
            },
        )
    }
    ListItem(
        headlineContent = { Text(stringResource(Res.string.settings_audiophile_mode)) },
        supportingContent = {
            Text(
                stringResource(
                    when {
                        settings.isLossless -> Res.string.settings_audiophile_mode_hint
                        else -> Res.string.settings_hi_res_audio_lossless_only
                    },
                ),
            )
        },
        trailingContent = {
            Switch(
                checked = settings.effectiveSampleRates() == SampleRateRange.HIGH,
                onCheckedChange = { high ->
                    when {
                        high -> showWarning = true
                        else -> onSampleRatesChange(SampleRateRange.STANDARD)
                    }
                },
                enabled = settings.isLossless,
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
private fun BufferSizeSection(
    settings: SendspinPlayerSettings,
    onBufferSecondsChange: (Int) -> Unit,
) {
    val seconds = settings.bufferSeconds
    val estimateBytes = seconds.toLong() * estimatedBytesPerSecond(
        settings.codecPreference,
        settings.effectiveBitDepth(),
        settings.effectiveSampleRates(),
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (isTelevisionDevice()) {
            TvTextPreference(
                label = stringResource(Res.string.settings_buffer_size),
                value = seconds.toString(),
                displayValue = stringResource(Res.string.settings_buffer_seconds_value, seconds),
                onSave = { text -> text.toIntOrNull()?.let(onBufferSecondsChange) },
                keyboardType = KeyboardType.Number,
                validate = {
                    it.toIntOrNull() in SettingsRepository.BUFFER_SECONDS_MIN..SettingsRepository.BUFFER_SECONDS_MAX
                },
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(Res.string.settings_buffer_size),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(Res.string.settings_buffer_seconds_value, seconds),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Slider(
                value = seconds.toFloat(),
                onValueChange = { onBufferSecondsChange(it.roundToInt()) },
                valueRange = SettingsRepository.BUFFER_SECONDS_MIN.toFloat()..SettingsRepository.BUFFER_SECONDS_MAX.toFloat(),
                steps = (SettingsRepository.BUFFER_SECONDS_MAX - SettingsRepository.BUFFER_SECONDS_MIN) /
                        SettingsRepository.BUFFER_SECONDS_STEP - 1,
            )
        }
        Text(
            text = stringResource(Res.string.settings_buffer_size_estimate, estimateBytes.toMegabytes()),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(Res.string.settings_buffer_size_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
