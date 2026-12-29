package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** A drawing of [base] lines in the text color with its [accent] in the primary color. */
@Composable
internal fun TwoToneIcon(base: DrawableResource, accent: DrawableResource, modifier: Modifier = Modifier) {
    Box(modifier.clearAndSetSemantics {}) {
        Icon(painterResource(base), contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
        Icon(painterResource(accent), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}
