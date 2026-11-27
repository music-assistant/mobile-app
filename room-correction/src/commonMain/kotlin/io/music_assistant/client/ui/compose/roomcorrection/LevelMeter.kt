package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

/** A bar filled to [fraction] of its width, with [description] read out as its state and a line at [mark]. */
@Composable
internal fun LevelMeter(fraction: Float, color: Color, description: String, mark: Float? = null) {
    val markColor = MaterialTheme.colorScheme.onSurface
    Box(Modifier.fillMaxWidth()) {
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            color = color,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { stateDescription = description },
        )
        mark?.let {
            Canvas(Modifier.matchParentSize()) {
                val x = size.width * it.coerceIn(0f, 1f)
                val overhang = MARK_OVERHANG.toPx()
                drawLine(markColor, Offset(x, -overhang), Offset(x, size.height + overhang), MARK_WIDTH.toPx())
            }
        }
    }
}

private val MARK_OVERHANG = 4.dp
private val MARK_WIDTH = 2.dp
