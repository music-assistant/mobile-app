package io.music_assistant.client.ui.compose.home

import io.music_assistant.client.data.model.client.Chapter
import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.client.QueueItems
import io.music_assistant.client.data.model.client.QueueTrack
import io.music_assistant.client.data.model.client.QueueWindow
import io.music_assistant.client.data.model.client.items.PlayableItem
import io.music_assistant.client.data.model.client.navigationChapters

/**
 * A single visual row in the queue list. Either a real queue item or a
 * display-only chapter seek target shown under the current audiobook.
 *
 * Chapters are never queue items; they carry no reorder/remove semantics.
 */
sealed interface QueueDisplayRow {
    val key: String

    data class QueueItem(
        val queueIndex: Int,
        val item: QueueTrack,
    ) : QueueDisplayRow {
        override val key: String = "queue:${item.id}"
    }

    data class ChapterItem(
        val parentQueueIndex: Int,
        val parentQueueItemId: String,
        val chapterIndex: Int,
        val chapter: Chapter,
    ) : QueueDisplayRow {
        // Keyed on the chapter's list index, not chapter.position: position is
        // server-supplied and not guaranteed unique, and a collision would crash
        // the LazyColumn with duplicate keys. The index is unique and stable.
        override val key: String = "chapter:$parentQueueItemId:$chapterIndex"
    }
}

/**
 * The rows of the loaded items in [range], in queue order, with chapter rows under the
 * current item when it is an audiobook with chapters. An index that is not loaded gives
 * no row. Position-independent: does not encode active state, so the result is stable
 * across playback ticks.
 */
fun QueueItems.buildDisplayRows(range: IntRange, currentItemId: String?): List<QueueDisplayRow> =
    loadedIn(range).flatMap { (queueIndex, item) ->
        buildList {
            add(QueueDisplayRow.QueueItem(queueIndex, item))
            if (item.id == currentItemId) {
                (item.track as? PlayableItem)?.navigationChapters().orEmpty()
                    .forEachIndexed { chapterIndex, chapter ->
                        add(
                            QueueDisplayRow.ChapterItem(
                                parentQueueIndex = queueIndex,
                                parentQueueItemId = item.id,
                                chapterIndex = chapterIndex,
                                chapter = chapter,
                            ),
                        )
                    }
            }
        }
    }

/**
 * The rows that the system media surfaces show for this player: the loaded items of the
 * window around the current item (see [QueueWindow.system]).
 */
fun PlayerData.systemQueueRows(): List<QueueDisplayRow> {
    val info = queueInfo ?: return emptyList()
    return queueItems?.buildDisplayRows(QueueWindow.system(info).range, info.currentItem?.id).orEmpty()
}

/**
 * The rows from the current queue item on (its chapter rows included), at most [limit].
 * Starts at the first row when nothing is current. Empty while the page of the current item
 * is not loaded, because the loaded rows before it are played.
 */
fun List<QueueDisplayRow>.upNext(currentItemId: String?, limit: Int): List<QueueDisplayRow> {
    val start = currentItemId?.let { id ->
        indexOfFirst { it is QueueDisplayRow.QueueItem && it.item.id == id }.takeIf { it >= 0 } ?: return emptyList()
    } ?: 0
    return drop(start).take(limit.coerceAtLeast(0))
}

/** Last chapter whose start is at or before [position]; null if [position] precedes all. */
internal fun List<Chapter>.activeChapter(position: Double): Chapter? =
    lastOrNull { it.start <= position }
