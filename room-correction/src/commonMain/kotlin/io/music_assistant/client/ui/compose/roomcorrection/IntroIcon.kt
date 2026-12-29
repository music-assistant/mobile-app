package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

@Composable
internal fun IntroIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(ICON_SIZE))
}

private val ICON_SIZE = 40.dp
