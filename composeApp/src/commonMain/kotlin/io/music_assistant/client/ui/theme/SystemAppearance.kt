package io.music_assistant.client.ui.theme

import androidx.compose.runtime.Composable

/** Gives the parts that the platform draws (system bars, native sheets) the look of [theme]. */
@Composable
expect fun SystemAppearance(theme: ThemeSetting)
