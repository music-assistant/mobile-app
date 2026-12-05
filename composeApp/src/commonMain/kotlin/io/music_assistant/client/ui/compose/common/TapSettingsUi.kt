package io.music_assistant.client.ui.compose.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.data.TapSettings
import org.koin.compose.koinInject

/**
 * The Tap & play settings of the server, so a tap on a list item plays or opens it like in the web
 * app. [TapSettings.DEFAULT] when nothing provides it.
 */
val LocalTapSettings = compositionLocalOf { TapSettings.DEFAULT }

/** Exposes [MainDataSource.tapSettings] via [LocalTapSettings]. Provide near the app root. */
@Composable
fun ProvideTapSettings(content: @Composable () -> Unit) {
    val settings by koinInject<MainDataSource>().tapSettings.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalTapSettings provides settings, content)
}
