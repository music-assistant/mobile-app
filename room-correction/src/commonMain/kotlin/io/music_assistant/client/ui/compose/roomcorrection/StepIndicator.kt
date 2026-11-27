package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_step
import org.jetbrains.compose.resources.stringResource

/** One bar per step of the flow, filled up to [current] (from 1). */
@Composable
internal fun StepIndicator(current: Int, labels: List<String>) {
    val description = stringResource(Res.string.room_correction_step, current, labels.size, labels[current - 1])
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.indices.forEach { index ->
            val color = if (index < current) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
            Box(
                Modifier
                    .weight(1f)
                    .height(4.dp)
                    .background(color, RoundedCornerShape(2.dp)),
            )
        }
    }
}
