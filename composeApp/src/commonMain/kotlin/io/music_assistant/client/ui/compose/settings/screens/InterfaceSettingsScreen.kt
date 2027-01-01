package io.music_assistant.client.ui.compose.settings.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.settings.ui.SettingsScreen
import io.music_assistant.client.settings.ui.SettingsSection
import io.music_assistant.client.settings.ui.SettingsSectionTitle
import io.music_assistant.client.ui.compose.settings.SettingsViewModel
import io.music_assistant.client.ui.theme.AccentColor
import io.music_assistant.client.ui.theme.ThemeSetting
import io.music_assistant.client.ui.theme.ThemeViewModel
import io.music_assistant.client.ui.theme.accentColorScheme
import io.music_assistant.client.ui.theme.isDark
import io.music_assistant.client.utils.supportsVolumeKeyRouting
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.accent_color_blue
import musicassistantclient.composeapp.generated.resources.accent_color_default
import musicassistantclient.composeapp.generated.resources.accent_color_green
import musicassistantclient.composeapp.generated.resources.accent_color_indigo
import musicassistantclient.composeapp.generated.resources.accent_color_orange
import musicassistantclient.composeapp.generated.resources.accent_color_pink
import musicassistantclient.composeapp.generated.resources.accent_color_purple
import musicassistantclient.composeapp.generated.resources.accent_color_red
import musicassistantclient.composeapp.generated.resources.accent_color_teal
import musicassistantclient.composeapp.generated.resources.accent_color_wallpaper
import musicassistantclient.composeapp.generated.resources.accent_color_yellow
import musicassistantclient.composeapp.generated.resources.settings_accent_color
import musicassistantclient.composeapp.generated.resources.settings_allow_landscape
import musicassistantclient.composeapp.generated.resources.settings_allow_landscape_hint
import musicassistantclient.composeapp.generated.resources.settings_misc
import musicassistantclient.composeapp.generated.resources.settings_theme
import musicassistantclient.composeapp.generated.resources.settings_theme_dark
import musicassistantclient.composeapp.generated.resources.settings_theme_light
import musicassistantclient.composeapp.generated.resources.settings_theme_system
import musicassistantclient.composeapp.generated.resources.settings_volume_keys_control_player
import musicassistantclient.composeapp.generated.resources.settings_volume_keys_control_player_hint
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun InterfaceSettingsScreen(
    contentPadding: PaddingValues,
    themeViewModel: ThemeViewModel,
    settingsViewModel: SettingsViewModel,
) {
    SettingsScreen(contentPadding = contentPadding) {
        val theme by themeViewModel.theme.collectAsStateWithLifecycle()
        ThemeSection(current = theme, onChange = themeViewModel::setTheme)

        val currentAccent by themeViewModel.accentColor.collectAsStateWithLifecycle(AccentColor.DEFAULT)
        AccentColorSection(
            current = currentAccent,
            darkTheme = theme.isDark(),
            onChange = themeViewModel::setAccentColor,
        )

        val allowLandscape by settingsViewModel.allowLandscapeOnAllDevices.collectAsStateWithLifecycle()
        val volumeKeysControlPlayer by settingsViewModel.volumeKeysControlSelectedPlayer.collectAsStateWithLifecycle()

        MiscSettingsSection(
            allowLandscape = allowLandscape,
            volumeKeysControlPlayer = volumeKeysControlPlayer,
            onAllowLandscapeToggled = settingsViewModel::setAllowLandscapeOnAllDevices,
            onVolumeKeysControlPlayerToggled = settingsViewModel::setVolumeKeysControlSelectedPlayer,
        )
    }
}

@Composable
private fun ThemeSection(current: ThemeSetting, onChange: (ThemeSetting) -> Unit) {
    SettingsSection {
        SettingsSectionTitle(stringResource(Res.string.settings_theme))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            ThemeSetting.entries.forEachIndexed { index, theme ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = ThemeSetting.entries.size),
                    onClick = { onChange(theme) },
                    selected = theme == current,
                    label = { Text(stringResource(theme.label)) },
                )
            }
        }
    }
}

/**
 * One swatch for each [AccentColor] that this platform can give, in the primary color that the
 * accent gives in [darkTheme]. The line under the swatches names the current choice.
 */
@Composable
private fun AccentColorSection(
    current: AccentColor,
    darkTheme: Boolean,
    onChange: (AccentColor) -> Unit,
) {
    SettingsSection {
        SettingsSectionTitle(stringResource(Res.string.settings_accent_color))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccentColor.entries.forEach { accent ->
                accentColorScheme(accent, darkTheme)?.let { scheme ->
                    AccentSwatch(
                        scheme = scheme,
                        label = stringResource(accent.label),
                        selected = accent == current,
                        onClick = { onChange(accent) },
                    )
                }
            }
        }
        Text(
            modifier = Modifier.padding(top = 12.dp),
            text = stringResource(current.label),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AccentSwatch(
    scheme: ColorScheme,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val border =
        if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outline
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(scheme.primary)
            .border(width = if (selected) 3.dp else 1.dp, color = border, shape = CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = scheme.onPrimary)
        }
    }
}

@Composable
private fun MiscSettingsSection(
    allowLandscape: Boolean,
    volumeKeysControlPlayer: Boolean,
    onAllowLandscapeToggled: (Boolean) -> Unit,
    onVolumeKeysControlPlayerToggled: (Boolean) -> Unit,
) {
    SettingsSection {
        SettingsSectionTitle(stringResource(Res.string.settings_misc))
        CheckboxSetting(
            checked = allowLandscape,
            onCheckedChange = onAllowLandscapeToggled,
            label = stringResource(Res.string.settings_allow_landscape),
            hint = stringResource(Res.string.settings_allow_landscape_hint),
        )
        if (supportsVolumeKeyRouting) {
            CheckboxSetting(
                checked = volumeKeysControlPlayer,
                onCheckedChange = onVolumeKeysControlPlayerToggled,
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

private val ThemeSetting.label: StringResource
    get() = when (this) {
        ThemeSetting.FollowSystem -> Res.string.settings_theme_system
        ThemeSetting.Light -> Res.string.settings_theme_light
        ThemeSetting.Dark -> Res.string.settings_theme_dark
    }

private val AccentColor.label: StringResource
    get() = when (this) {
        AccentColor.DEFAULT -> Res.string.accent_color_default
        AccentColor.WALLPAPER -> Res.string.accent_color_wallpaper
        AccentColor.RED -> Res.string.accent_color_red
        AccentColor.ORANGE -> Res.string.accent_color_orange
        AccentColor.YELLOW -> Res.string.accent_color_yellow
        AccentColor.GREEN -> Res.string.accent_color_green
        AccentColor.TEAL -> Res.string.accent_color_teal
        AccentColor.BLUE -> Res.string.accent_color_blue
        AccentColor.INDIGO -> Res.string.accent_color_indigo
        AccentColor.PURPLE -> Res.string.accent_color_purple
        AccentColor.PINK -> Res.string.accent_color_pink
    }
