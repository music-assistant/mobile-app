package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** A bar filled to [fraction], or a running bar while it is unknown. */
@Composable
internal fun FractionBar(fraction: Float?) {
    if (fraction == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    } else {
        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
    }
}
