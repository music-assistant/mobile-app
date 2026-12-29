package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Large buttons side by side for [items] in the colors of the app's segmented buttons, in two rows for more than three.
 * Each shows its [title] with its [hint] below it.
 */
@Composable
internal fun <T> Segments(
    items: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    title: @Composable (T) -> String,
    hint: @Composable (T) -> String,
    enabled: Boolean = true,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(SEGMENTS_RADIUS))
            .padding(SEGMENTS_GAP)
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(SEGMENTS_GAP),
    ) {
        items.chunked(segmentsPerRow(items.size)).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(SEGMENTS_GAP)) {
                row.forEach { item ->
                    Segment(
                        title = title(item),
                        hint = hint(item),
                        selected = selected == item,
                        enabled = enabled,
                        onClick = { onSelect(item) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

/** How many of [count] segments share a row, so the texts of each fit on a phone. */
internal fun segmentsPerRow(count: Int): Int =
    if (count > MAX_SEGMENTS_PER_ROW) (count + 1) / 2 else MAX_SEGMENTS_PER_ROW

@Composable
private fun Segment(
    title: String,
    hint: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(SEGMENTS_RADIUS - SEGMENTS_GAP),
        color = if (selected) colors.secondaryContainer else Color.Transparent,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface,
        modifier = modifier.semantics { role = Role.RadioButton },
    ) {
        Column(
            Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                hint,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val SEGMENTS_RADIUS = 16.dp
private val SEGMENTS_GAP = 4.dp
private const val MAX_SEGMENTS_PER_ROW = 3
