package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** A [title] with a [text] below it, tinted by [tone], filling the height it is given. */
@Composable
internal fun HintCard(title: String, text: String, tone: HintTone) {
    val colors = MaterialTheme.colorScheme
    val (container, accent) = when (tone) {
        HintTone.NEUTRAL -> colors.surfaceContainerHigh to colors.onSurface
        HintTone.GOOD -> colors.primaryContainer to colors.onPrimaryContainer
        HintTone.WARNING -> colors.tertiaryContainer to colors.onTertiaryContainer
        HintTone.ERROR -> colors.errorContainer to colors.onErrorContainer
    }
    Card(
        modifier = Modifier
            .fillMaxSize()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = accent),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

internal enum class HintTone { NEUTRAL, GOOD, WARNING, ERROR }
