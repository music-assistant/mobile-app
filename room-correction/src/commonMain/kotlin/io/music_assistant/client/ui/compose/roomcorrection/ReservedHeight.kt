package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints

/** The variant at [shown] in the height of the tallest of [variants], so nothing below it moves when it changes. */
@Composable
internal fun ReservedHeight(shown: Int, variants: List<@Composable () -> Unit>, modifier: Modifier = Modifier) {
    Layout(contents = variants, modifier = modifier) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = measurables.maxOf { variant -> variant.maxOfOrNull { it.maxIntrinsicHeight(width) } ?: 0 }
            .coerceIn(constraints.minHeight, constraints.maxHeight)
        val placeables = measurables[shown].map { it.measure(Constraints.fixed(width, height)) }
        layout(width, height) { placeables.forEach { it.place(0, 0) } }
    }
}
