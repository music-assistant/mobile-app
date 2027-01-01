package io.music_assistant.client.ui.compose.item

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Audiobook
import io.music_assistant.client.data.model.client.items.MediaCollection
import io.music_assistant.client.ui.compose.common.icons.BookshelfIcon
import kotlinx.serialization.json.contentOrNull
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.item_volume
import org.jetbrains.compose.resources.stringResource

private fun Audiobook.volume(title: String) = source.metadata?.collections
    ?.firstNotNullOfOrNull { membership ->
        membership.sequence?.contentOrNull?.trim()?.takeIf { membership.title == title && it.isNotEmpty() }
    }

@Composable
internal fun AudiobookSeries(
    book: Audiobook,
    series: List<MediaCollection>,
    accentColor: Color,
    navigate: (AppMediaItem) -> Unit,
) {
    series.forEach { collection ->
        val books = collection.items.filterIsInstance<Audiobook>()
        val current = books.indexOfFirst { it.itemId == book.itemId && it.provider == book.provider }
        if (current < 0) return@forEach
        key(book.itemId, collection.itemId) {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = Color.Transparent),
                border = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { navigate(collection) }
                        .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = if (books.size > 1) 0.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(BookshelfIcon, null, Modifier.size(26.dp), tint = accentColor)
                    val volume = book.volume(collection.name)?.let { stringResource(Res.string.item_volume, it) }
                    Text(
                        text = listOfNotNull(collection.name, volume).joinToString(" · "),
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                        textAlign = TextAlign.Start,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = accentColor)
                }
                if (books.size > 1) {
                    val others = books.filterIndexed { index, _ -> index != current }
                    SeriesBooks(others, current, collection.name, navigate)
                }
            }
        }
    }
}

@Composable
private fun SeriesBooks(books: List<Audiobook>, current: Int, title: String, navigate: (AppMediaItem) -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (current - 1).coerceAtLeast(0))
    LazyRow(
        state = state,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 4.dp)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val rtl = layoutDirection == LayoutDirection.Rtl
                val width = 16.dp.toPx()
                if (if (rtl) state.canScrollForward else state.canScrollBackward) {
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), endX = width),
                        blendMode = BlendMode.DstIn,
                    )
                }
                if (if (rtl) state.canScrollBackward else state.canScrollForward) {
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - width),
                        blendMode = BlendMode.DstIn,
                    )
                }
            },
    ) {
        items(books) { other ->
            SuggestionChip(
                onClick = { navigate(other) },
                label = {
                    other.volume(title)?.let { number ->
                        Text(number, fontWeight = FontWeight.Bold)
                        Text(" | ", color = MaterialTheme.colorScheme.outline)
                    }
                    Text(other.name, maxLines = 1)
                },
            )
        }
    }
}
