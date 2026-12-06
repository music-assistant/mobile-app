package io.music_assistant.client.ui.compose.settings.sections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.settings.ui.SettingsSection
import io.music_assistant.client.settings.ui.SettingsSectionTitle
import io.music_assistant.client.ui.compose.settings.LogsViewModel
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.cd_delete_crash_logs
import musicassistantclient.composeapp.generated.resources.settings_logs
import musicassistantclient.composeapp.generated.resources.settings_share_crash_logs
import musicassistantclient.composeapp.generated.resources.settings_share_logs
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun LogsSection(viewModel: LogsViewModel = koinViewModel(), showTitle: Boolean) {
    val hasCrashLog by viewModel.hasCrashLog.collectAsStateWithLifecycle()
    val isPreparingShare by viewModel.isPreparingShare.collectAsStateWithLifecycle()
    val shareLogsTitle = stringResource(Res.string.settings_share_logs)
    val shareCrashLogsTitle = stringResource(Res.string.settings_share_crash_logs)

    SettingsSection {
        if (showTitle) {
            SettingsSectionTitle(stringResource(Res.string.settings_logs))
        }

        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            enabled = !isPreparingShare,
            onClick = { viewModel.shareLogs(shareLogsTitle) },
        ) {
            if (isPreparingShare) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
                Spacer(modifier = Modifier.size(8.dp))
            }
            Text(stringResource(Res.string.settings_share_logs))
        }

        if (hasCrashLog) {
            Spacer(modifier = Modifier.size(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    enabled = !isPreparingShare,
                    onClick = { viewModel.shareCrashLog(shareCrashLogsTitle) },
                ) {
                    Text(stringResource(Res.string.settings_share_crash_logs))
                }
                OutlinedButton(
                    enabled = !isPreparingShare,
                    onClick = viewModel::deleteCrashLog,
                ) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = stringResource(Res.string.cd_delete_crash_logs),
                    )
                }
            }
        }
    }
}
