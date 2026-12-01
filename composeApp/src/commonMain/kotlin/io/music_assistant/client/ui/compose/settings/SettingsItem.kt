package io.music_assistant.client.ui.compose.settings

import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun SettingsItem(title: String, onClick: () -> Unit) {
    Text(title, modifier = Modifier.clickable(onClick = onClick))
}
