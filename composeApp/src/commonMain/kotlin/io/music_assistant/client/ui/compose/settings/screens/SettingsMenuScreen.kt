package io.music_assistant.client.ui.compose.settings.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.music_assistant.client.ui.compose.settings.AppSettingsNav
import io.music_assistant.client.ui.compose.settings.SettingsItem
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.settings_about
import musicassistantclient.composeapp.generated.resources.settings_about_subtitle
import musicassistantclient.composeapp.generated.resources.settings_car
import musicassistantclient.composeapp.generated.resources.settings_car_subtitle
import musicassistantclient.composeapp.generated.resources.settings_connection
import musicassistantclient.composeapp.generated.resources.settings_connection_subtitle
import musicassistantclient.composeapp.generated.resources.settings_interface
import musicassistantclient.composeapp.generated.resources.settings_interface_subtitle
import musicassistantclient.composeapp.generated.resources.settings_local_player
import musicassistantclient.composeapp.generated.resources.settings_local_player_subtitle
import musicassistantclient.composeapp.generated.resources.settings_logs
import musicassistantclient.composeapp.generated.resources.settings_logs_subtitle
import musicassistantclient.composeapp.generated.resources.settings_tap
import musicassistantclient.composeapp.generated.resources.settings_tap_subtitle
import org.jetbrains.compose.resources.stringResource

@Composable
fun SettingsMenuScreen(
    showCarSettings: Boolean,
    showTapSettings: Boolean,
    navigateTo: (AppSettingsNav) -> Unit,
    contentPadding: PaddingValues,
) {
    Surface(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 320.dp),
            contentPadding = contentPadding + PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                SettingsItem(
                    stringResource(Res.string.settings_connection),
                    subtitle = stringResource(Res.string.settings_connection_subtitle),
                    icon = Icons.Default.Lan,
                    onClick = { navigateTo(AppSettingsNav.Connection) },
                )
            }

            item {
                SettingsItem(
                    stringResource(Res.string.settings_local_player),
                    subtitle = stringResource(Res.string.settings_local_player_subtitle),
                    icon = Icons.Default.Tune,
                    onClick = { navigateTo(AppSettingsNav.Sendspin) },
                )
            }

            if (showCarSettings) {
                item {
                    SettingsItem(
                        stringResource(Res.string.settings_car),
                        subtitle = stringResource(Res.string.settings_car_subtitle),
                        icon = Icons.Default.DirectionsCar,
                        onClick = { navigateTo(AppSettingsNav.Car) },
                    )
                }
            }

            item {
                SettingsItem(
                    stringResource(Res.string.settings_interface),
                    subtitle = stringResource(Res.string.settings_interface_subtitle),
                    icon = Icons.Default.Palette,
                    onClick = { navigateTo(AppSettingsNav.Interface) },
                )
            }

            if (showTapSettings) {
                item {
                    SettingsItem(
                        stringResource(Res.string.settings_tap),
                        subtitle = stringResource(Res.string.settings_tap_subtitle),
                        icon = Icons.Default.TouchApp,
                        onClick = { navigateTo(AppSettingsNav.Tap) },
                    )
                }
            }

            item {
                SettingsItem(
                    stringResource(Res.string.settings_about),
                    subtitle = stringResource(Res.string.settings_about_subtitle),
                    icon = Icons.Default.Info,
                    onClick = { navigateTo(AppSettingsNav.About) },
                )
            }

            item {
                SettingsItem(
                    stringResource(Res.string.settings_logs),
                    subtitle = stringResource(Res.string.settings_logs_subtitle),
                    icon = Icons.Default.History,
                    onClick = { navigateTo(AppSettingsNav.Logs) },
                )
            }
        }
    }
}
