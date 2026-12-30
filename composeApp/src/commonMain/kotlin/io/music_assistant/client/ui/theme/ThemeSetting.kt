package io.music_assistant.client.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable

/** The light or dark choice of the user. The names are stored, so do not rename an entry. */
enum class ThemeSetting {
    FollowSystem, Light, Dark
}

/** The darkness that this setting gives on this device. */
@Composable
fun ThemeSetting.isDark(): Boolean = when (this) {
    ThemeSetting.FollowSystem -> isSystemInDarkTheme()
    ThemeSetting.Light -> false
    ThemeSetting.Dark -> true
}
