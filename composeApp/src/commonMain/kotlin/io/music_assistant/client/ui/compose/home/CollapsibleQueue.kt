// Compose layout values (sizes, alphas, animation durations) are visual design tokens.
@file:Suppress("MagicNumber")

package io.music_assistant.client.ui.compose.home

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import compose.icons.TablerIcons
import compose.icons.tablericons.GripVertical
import io.music_assistant.client.data.model.client.Bookmark
import io.music_assistant.client.data.model.client.Chapter
import io.music_assistant.client.data.model.client.ChapterListRow
import io.music_assistant.client.data.model.client.ImageType
import io.music_assistant.client.data.model.client.Queue
import io.music_assistant.client.data.model.client.QueueWindow
import io.music_assistant.client.data.model.client.activeItemId
import io.music_assistant.client.data.model.client.autoplayState
import io.music_assistant.client.data.model.client.chapterListRows
import io.music_assistant.client.data.model.client.chaptersFitBookmarks
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.PlayableItem
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.data.model.client.items.image
import io.music_assistant.client.data.model.client.navigationChapters
import io.music_assistant.client.imageloader.rememberArtworkRequest
import io.music_assistant.client.ui.compose.common.BookmarkRow
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.MenuItem
import io.music_assistant.client.ui.compose.common.NoOverscroll
import io.music_assistant.client.ui.compose.common.action.QueueAction
import io.music_assistant.client.ui.compose.common.icons.PlayIcon
import io.music_assistant.client.ui.compose.common.icons.TrackIcon
import io.music_assistant.client.ui.compose.common.items.DISABLED_ITEM_ALPHA
import io.music_assistant.client.ui.compose.common.items.localizedSubtitle
import io.music_assistant.client.ui.compose.common.items.rememberShareLinkLauncher
import io.music_assistant.client.ui.compose.common.items.shareLinkMenuOption
import io.music_assistant.client.ui.compose.common.painters.rememberPlaceholderPainter
import io.music_assistant.client.ui.contentColorByLuminance
import io.music_assistant.client.ui.utils.menuHeightBound
import io.music_assistant.client.utils.conditional
import io.music_assistant.client.utils.formatDuration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.action_add_to_playlist
import musicassistantclient.composeapp.generated.resources.action_start_endless_mix
import musicassistantclient.composeapp.generated.resources.cd_toggle_queue
import musicassistantclient.composeapp.generated.resources.common_delete
import musicassistantclient.composeapp.generated.resources.item_subtitle_unknown
import musicassistantclient.composeapp.generated.resources.queue_browse_library
import musicassistantclient.composeapp.generated.resources.queue_cannot_play
import musicassistantclient.composeapp.generated.resources.queue_empty
import musicassistantclient.composeapp.generated.resources.queue_ended
import musicassistantclient.composeapp.generated.resources.queue_error
import musicassistantclient.composeapp.generated.resources.queue_label
import musicassistantclient.composeapp.generated.resources.queue_label_with_position
import musicassistantclient.composeapp.generated.resources.queue_loading
import musicassistantclient.composeapp.generated.resources.queue_move_to_end
import musicassistantclient.composeapp.generated.resources.queue_no_items
import org.jetbrains.compose.resources.stringResource
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.time.DurationUnit

/**
 * The rows of a queue that a list shows, by queue index, or null when the list shows nothing.
 * [owner] is the list, so two lists of one queue do not end each other's window.
 */
typealias OnQueueViewport = (owner: Any, window: QueueWindow?) -> Unit

/** The Autoplay items are dimmed a little, so the user's own items stand out. */
private const val AUTOPLAY_ITEM_ALPHA = 0.8f

/** The rows outside the viewport that the list keeps loaded, on each side. */
private const val VIEWPORT_OVERSCAN = 10

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CollapsibleQueue(
    modifier: Modifier = Modifier,
    queue: DataState<Queue>,
    isQueueExpanded: Boolean,
    onQueueExpandedSwitch: () -> Unit,
    onGoToLibrary: () -> Unit,
    queueAction: (QueueAction) -> Unit,
    tint: Color,
    isCurrentPage: Boolean = true,
    contentPadding: PaddingValues,
    onAddToPlaylist: ((AppMediaItem) -> Unit)? = null,
    /** Replaces this queue with an endless mix seeded by the item, like the item menus elsewhere. */
    onStartEndlessMix: ((AppMediaItem) -> Unit)? = null,
    onChapterClick: (Chapter) -> Unit = {},
    /** The bookmarks of the copy that plays; null shows none. */
    bookmarks: QueueBookmarks? = null,
    livePositionFlow: Flow<Double>? = null,
    onViewport: OnQueueViewport = { _, _ -> },
    /** The server masks Autoplay while repeat is on (see `AutoplayState.REPEAT_LOCKED`). */
    repeatLocksAutoplay: Boolean = false,
    /** Opens a container of the "Playing from" bar. */
    onOpenItem: (AppMediaItem) -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .animateContentSize(),
    ) {
        val defaultLabel = stringResource(Res.string.queue_label)
        // The position comes from the queue, not from the rows: only a few pages of rows are loaded.
        val info = (queue as? DataState.Data)?.data?.info
        val queueLabel = info?.itemCount?.takeIf { it > 0 }?.let { count ->
            info.currentIndex?.let { stringResource(Res.string.queue_label_with_position, it + 1, count) }
        } ?: defaultLabel

        val queueButtonContentColor = tint.contentColorByLuminance()
        Button(
            modifier = Modifier
                .let {
                    if (!isQueueExpanded) {
                        it.padding(contentPadding)
                    } else {
                        it
                    }
                }
                .fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = tint,
                contentColor = queueButtonContentColor,
            ),
            onClick = { onQueueExpandedSwitch() },
        ) {
            Text(
                text = queueLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(
                imageVector = if (isQueueExpanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                contentDescription = stringResource(Res.string.cd_toggle_queue),
            )
        }

        if (isQueueExpanded) {
            Queue(
                modifier = Modifier.fillMaxWidth().weight(1f),
                queue = queue,
                onGoToLibrary = onGoToLibrary,
                isQueueExpanded = isQueueExpanded,
                isCurrentPage = isCurrentPage,
                contentPadding = contentPadding,
                queueAction = queueAction,
                onAddToPlaylist = onAddToPlaylist,
                onStartEndlessMix = onStartEndlessMix,
                onChapterClick = onChapterClick,
                bookmarks = bookmarks,
                livePositionFlow = livePositionFlow,
                onViewport = onViewport,
                repeatLocksAutoplay = repeatLocksAutoplay,
                onOpenItem = onOpenItem,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Queue(
    modifier: Modifier = Modifier,
    queue: DataState<Queue>,
    onGoToLibrary: () -> Unit,
    isQueueExpanded: Boolean,
    isCurrentPage: Boolean,
    contentPadding: PaddingValues,
    queueAction: (QueueAction) -> Unit,
    onAddToPlaylist: ((AppMediaItem) -> Unit)? = null,
    /** Replaces this queue with an endless mix seeded by the item, like the item menus elsewhere. */
    onStartEndlessMix: ((AppMediaItem) -> Unit)? = null,
    onChapterClick: (Chapter) -> Unit = {},
    /** The bookmarks of the copy that plays; null shows none. */
    bookmarks: QueueBookmarks? = null,
    livePositionFlow: Flow<Double>? = null,
    onViewport: OnQueueViewport = { _, _ -> },
    /** The server masks Autoplay while repeat is on (see `AutoplayState.REPEAT_LOCKED`). */
    repeatLocksAutoplay: Boolean = false,
    /** Opens a container of the "Playing from" bar. */
    onOpenItem: (AppMediaItem) -> Unit = {},
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        NoOverscroll {
            // A row loads when it comes into view, so a loaded queue has no loading state.
            val message: String? = when (queue) {
                is DataState.Error -> stringResource(Res.string.queue_error)
                is DataState.Loading -> stringResource(Res.string.queue_loading)
                is DataState.NoData -> stringResource(Res.string.queue_no_items)
                is DataState.Stale, is DataState.Data -> null
            }

            message?.let {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } ?: run {
                val queueData = queue.dataOrNull ?: return@run
                val items = queueData.items

                if (items.isEmpty) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(
                            16.dp,
                            Alignment.CenterVertically,
                        ),
                    ) {
                        Text(
                            text = stringResource(Res.string.queue_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = onGoToLibrary,
                        ) {
                            Text(stringResource(Res.string.queue_browse_library))
                        }
                    }
                } else {
                    val info = queueData.info
                    val ended = info.ended
                    val currentItemId = info.activeItemId
                    // The queue index of the current item. Null when nothing is current, also
                    // after the queue ended: then every row reads as played.
                    val currentIndex = info.currentIndex?.takeUnless { ended }?.takeIf { it in 0..<items.itemCount }
                    val playedBefore = if (ended) items.itemCount else currentIndex ?: -1
                    val currentChapters = remember(currentIndex, info.currentItem) {
                        (info.currentItem?.track as? PlayableItem)?.navigationChapters().orEmpty().takeIf { currentIndex != null }.orEmpty()
                    }
                    val currentBookmarks = bookmarks?.bookmarks.orEmpty().takeIf { currentIndex != null }.orEmpty()
                    // The chapters of the current item, each followed by the bookmarks inside it.
                    val nestedRows = remember(currentChapters, currentBookmarks, info.currentItem) {
                        chapterListRows(
                            chapters = currentChapters,
                            bookmarks = currentBookmarks,
                            chaptersFit = (info.currentItem?.track as? AppMediaItem)?.chaptersFitBookmarks ?: true,
                        )
                    }
                    val sectionIndex = info.sectionIndex
                    val isEndlessMix = info.isDynamicPlaylist
                    // Drag origin/destination in real queue-index space, tracked from
                    // the reorder lambda's live reads. Never captured from a row's
                    // composition (which goes stale after the server echo resets the
                    // list), so the relative positionShift sent to the server stays
                    // correct across consecutive drags.
                    var dragStartIndex by remember { mutableStateOf<Int?>(null) }
                    var dragEndIndex by remember { mutableStateOf<Int?>(null) }
                    // The last drop, until the server echo or the next page change shows the order.
                    var droppedMove by remember { mutableStateOf<Pair<Int, Int>?>(null) }
                    LaunchedEffect(items) {
                        if (dragStartIndex == null) droppedMove = null
                    }
                    // The rows in the order the user sees: the latest items with the drag applied,
                    // so a page that loads or goes during a drag does not snap the dragged row back.
                    val optimistic = remember(items, dragStartIndex, dragEndIndex, droppedMove) {
                        val move = dragStartIndex?.let { from -> dragEndIndex?.let { to -> from to to } } ?: droppedMove
                        move?.let { (from, to) -> items.moved(from, to) } ?: items
                    }
                    val autoplayStart = remember(optimistic, sectionIndex, isEndlessMix) {
                        if (isEndlessMix) optimistic.itemCount else optimistic.autoplaySectionStart(sectionIndex)
                    }
                    val endNote = queueEndNote(
                        state = info.autoplayState(repeatLocksAutoplay),
                        playsLiveStream = info.playsLiveStream,
                        hasAutoplayItems = autoplayStart < optimistic.itemCount,
                    )
                    // Rows by queue index, so a page that comes in does not move the rows around it.
                    val layout =
                        remember(items.itemCount, currentIndex, nestedRows.size, autoplayStart, endNote != null) {
                        QueueRowLayout(
                            itemCount = items.itemCount,
                            currentIndex = currentIndex,
                            nestedCount = nestedRows.size,
                            autoplayStart = autoplayStart.takeIf { it < items.itemCount },
                            hasEndNote = endNote != null,
                        )
                    }
                    val playingFrom = remember(optimistic, info, sectionIndex, autoplayStart) {
                        if (isEndlessMix) {
                            info.sources
                        } else {
                            optimistic.playingFrom(
                                current = info.currentItem?.origin?.takeUnless { ended },
                                sectionIndex = sectionIndex,
                                autoplayStart = autoplayStart,
                            )
                        }
                    }
                    var menuItemId by remember(info.id) { mutableStateOf<String?>(null) }
                    val shareLink = rememberShareLinkLauncher()
                    val listState = rememberLazyListState()

                    // The pages of the rows on screen load on demand, and the window ends with the list.
                    val viewportOwner = remember { Any() }
                    val layoutState = rememberUpdatedState(layout)
                    LaunchedEffect(listState, info.id) {
                        snapshotFlow {
                            listState.layoutInfo.visibleItemsInfo.takeIf { it.isNotEmpty() }
                                ?.let { layoutState.value.queueIndices(it.first().index..it.last().index) }
                        }
                            .distinctUntilChanged()
                            .collect { range ->
                                onViewport(
                                    viewportOwner,
                                    range?.let {
                                        QueueWindow(info.id, (it.first - VIEWPORT_OVERSCAN)..(it.last + VIEWPORT_OVERSCAN))
                                    },
                                )
                            }
                    }
                    DisposableEffect(viewportOwner) {
                        onDispose { onViewport(viewportOwner, null) }
                    }

                    // Live position drives only the active-chapter highlight + scroll
                    // target. derivedStateOf scans per tick but notifies readers only
                    // at chapter boundaries, so the Queue body does not recompose every
                    // ~500ms. Read positionState.value only inside a derivedStateOf (see
                    // active, scrollReady); a direct body read recomposes every tick.
                    // Seeded null (not elapsedTime) so the open-scroll can distinguish a
                    // resolved live position from the stale server seed — see scrollReady.
                    val positionState: State<Double?>? = livePositionFlow
                        ?.collectAsStateWithLifecycle(initialValue = null)
                    // Stand-in until the live flow resolves, and for previews where it
                    // never does. Constant, so deliberately NOT a remember key below:
                    // keying on it would re-create the derivedStateOf every server tick.
                    val fallbackPosition = queueData.info.elapsedTime ?: 0.0
                    val active by remember(currentChapters, positionState) {
                        derivedStateOf {
                            currentChapters.activeChapter(positionState?.value ?: fallbackPosition)
                        }
                    }
                    val activeChapterIndex = currentChapters.indexOf(active)

                    val reorderableLazyListState =
                        rememberReorderableLazyListState(listState) { from, to ->
                            // Map the rows to queue indices from live State, never a captured
                            // value, so the mapping can't go stale against an optimistic
                            // mid-drag reorder.
                            val rows = layoutState.value
                            val fromQueueIndex = (rows.rowAt(from.index) as? QueueRowLayout.Row.Item)?.queueIndex
                                ?: return@rememberReorderableLazyListState
                            val toQueueIndex = (rows.rowAt(to.index) as? QueueRowLayout.Row.Item)?.queueIndex
                                ?: return@rememberReorderableLazyListState
                            // No current item must not block reorders.
                            if (rows.currentIndex?.let { toQueueIndex <= it } == true) {
                                return@rememberReorderableLazyListState
                            }
                            // First move of a drag records the true origin index.
                            if (dragStartIndex == null) dragStartIndex = fromQueueIndex
                            dragEndIndex = toQueueIndex
                        }

                    // Recomputed when the active chapter changes so a (re)open lands on the
                    // chapter playing now. The scroll itself (LaunchedEffect below) is
                    // intentionally NOT keyed on `active`, so crossing a chapter boundary
                    // mid-browse never yanks the user's scroll position.
                    val autoScrollIndex = remember(layout, nestedRows, active) {
                        val activeIdx = nestedRows.indexOfFirst {
                            it is ChapterListRow.ChapterRow && it.chapter == active
                        }
                        when {
                            active != null && activeIdx >= 0 -> layout.nestedRow(activeIdx) ?: -1
                            currentIndex != null -> layout.rowOf(currentIndex)
                            else -> -1
                        }
                    }

                    // Gate the one-shot open-scroll on a resolved live position when the
                    // current item has chapters: the elapsedTime seed can name the previous
                    // chapter just after a boundary, and the scroll never re-runs on later
                    // position changes (by design — see autoScrollIndex). No chapters → the
                    // target is position-independent, so scroll immediately. derivedStateOf
                    // so this flips once on resolution, not on every ~500ms tick.
                    val scrollReady by remember(currentChapters, positionState) {
                        derivedStateOf {
                            currentChapters.isEmpty() ||
                                positionState == null || positionState.value != null
                        }
                    }
                    LaunchedEffect(isQueueExpanded, isCurrentPage, currentItemId, scrollReady) {
                        val shouldScroll =
                            isQueueExpanded && isCurrentPage && scrollReady && autoScrollIndex >= 0
                        if (shouldScroll && !listState.isScrollInProgress) {
                            listState.animateScrollToItem(
                                index = autoScrollIndex,
                                scrollOffset = -100, // Offset to show some items above
                            )
                        }
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        if (ended) {
                            Text(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                text = stringResource(Res.string.queue_ended),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                        if (playingFrom.isNotEmpty()) {
                            QueuePlayingFromBar(isEndlessMix = isEndlessMix, items = playingFrom, onOpen = onOpenItem)
                        }
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .testTag(CollapsibleQueueSemantics.QUEUE_TAG),
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            contentPadding = contentPadding,
                        ) {
                            // A row that is not loaded is keyed by its slot, so the key changes
                            // once when its page comes in and never while it scrolls.
                            fun keyOf(row: QueueRowLayout.Row): String = when (row) {
                                is QueueRowLayout.Row.Nested -> "nested:$currentItemId:${nestedRows[row.index].key}"
                                QueueRowLayout.Row.AutoplayLabel -> "autoplay-label"
                                QueueRowLayout.Row.EndNote -> "end-note"
                                is QueueRowLayout.Row.Item ->
                                    optimistic[row.queueIndex]?.let { "queue:${it.id}" } ?: "slot:${row.queueIndex}"
                            }
                            items(
                                count = layout.rowCount,
                                key = { keyOf(layout.rowAt(it)) },
                            ) { rowIndex ->
                                val row = layout.rowAt(rowIndex)
                                when (row) {
                                    QueueRowLayout.Row.AutoplayLabel -> {
                                        QueueAutoplayLabelRow()
                                        return@items
                                    }
                                    QueueRowLayout.Row.EndNote -> {
                                        endNote?.let { QueueEndNoteRow(it) }
                                        return@items
                                    }
                                    else -> Unit
                                }
                                if (row is QueueRowLayout.Row.Nested) {
                                    when (val nested = nestedRows[row.index]) {
                                        is ChapterListRow.ChapterRow -> QueueChapterRow(
                                            chapter = nested.chapter,
                                            isActive = nested.chapter == active,
                                            isPlayed = activeChapterIndex >= 0 &&
                                                nested.index < activeChapterIndex,
                                            onClick = { onChapterClick(nested.chapter) },
                                        )

                                        is ChapterListRow.BookmarkRow -> bookmarks?.let { actions ->
                                            BookmarkRow(
                                                bookmark = nested.bookmark,
                                                enabled = true,
                                                tint = MaterialTheme.colorScheme.primary,
                                                onClick = { actions.onClick(nested.bookmark) },
                                                onRename = { actions.onRename(nested.bookmark) },
                                                onDelete = { actions.onDelete(nested.bookmark) },
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .padding(start = 72.dp),
                                            )
                                        }
                                    }
                                    return@items
                                }
                                val queueIndex = (row as QueueRowLayout.Row.Item).queueIndex
                                val item = optimistic[queueIndex]
                                if (item == null) {
                                    // Enabled, so a drag can pass over and land on a page that is not
                                    // loaded. The row has no drag handle, so it cannot start a drag.
                                    ReorderableItem(state = reorderableLazyListState, key = keyOf(row)) {
                                        QueuePlaceholderRow()
                                    }
                                    return@items
                                }
                                val isCurrent = item.id == currentItemId
                                val isPlayed = queueIndex < playedBefore
                                val isPlayable = item.isPlayable
                                val shareOption = shareLink?.let { shareLinkMenuOption(item.track as? Track, it) }

                                ReorderableItem(
                                    state = reorderableLazyListState,
                                    key = keyOf(row),  // MUST equal the LazyColumn item key
                                    enabled = isPlayable,  // Disable reordering for unplayable items
                                ) {
                                    Box {
                                        Row(
                                            modifier = Modifier
                                                .padding(vertical = 1.dp)
                                                .alpha(
                                                    when {
                                                        !isPlayable -> DISABLED_ITEM_ALPHA  // Gray out unplayable items
                                                        isPlayed -> 0.5f
                                                        item.addedByAutoplay && !isCurrent -> AUTOPLAY_ITEM_ALPHA
                                                        else -> 1f
                                                    },
                                                )
                                                .fillMaxWidth()
                                                .clip(shape = RoundedCornerShape(8.dp))
                                                .conditional(
                                                    condition = isPlayed && shareOption == null,
                                                    ifTrue = {
                                                        clickable(isPlayable) {  // Only clickable if playable
                                                            queueAction(
                                                                QueueAction.PlayQueueItem(
                                                                    info.id, item.id,
                                                                ),
                                                            )
                                                        }
                                                    },
                                                    ifFalse = {
                                                        combinedClickable(
                                                            onClick = {
                                                                if ((isPlayed || !isCurrent) && isPlayable) {
                                                                    queueAction(
                                                                        QueueAction.PlayQueueItem(
                                                                            info.id,
                                                                            item.id,
                                                                        ),
                                                                    )
                                                                }
                                                            },
                                                            onLongClick = {
                                                                menuItemId = item.id
                                                            },
                                                        )
                                                    },
                                                )
                                                .padding(horizontal = 12.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Start,
                                        ) {
                                            val placeholder = rememberPlaceholderPainter(
                                                backgroundColor = MaterialTheme.colorScheme.background,
                                                iconColor = MaterialTheme.colorScheme.secondary,
                                                icon = TrackIcon,
                                            )
                                            AsyncImage(
                                                modifier = Modifier
                                                    .padding(end = 8.dp)
                                                    .size(40.dp)
                                                    .clip(RoundedCornerShape(size = 4.dp)),
                                                placeholder = placeholder,
                                                fallback = placeholder,
                                                model = rememberArtworkRequest(item.track.image(ImageType.THUMB)?.url),
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                            )
                                            if (isCurrent) {
                                                Icon(
                                                    modifier = Modifier.padding(end = 8.dp)
                                                        .size(12.dp),
                                                    imageVector = PlayIcon,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.secondary,
                                                )
                                            }
                                            Column(
                                                modifier = Modifier.weight(1f).wrapContentHeight(),
                                            ) {
                                                Text(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    text = item.track.displayName,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = MaterialTheme.colorScheme.secondary,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = when {
                                                        isCurrent -> FontWeight.Bold
                                                        else -> FontWeight.Normal
                                                    },
                                                )
                                                Text(
                                                    modifier = Modifier.fillMaxWidth().alpha(0.7f),
                                                    text = if (isPlayable) {
                                                        (item.track as? AppMediaItem)?.localizedSubtitle()
                                                            ?: stringResource(Res.string.item_subtitle_unknown)
                                                    } else {
                                                        stringResource(Res.string.queue_cannot_play)
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = MaterialTheme.colorScheme.secondary,
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                            }
                                            if (!isCurrent && !isPlayed && isPlayable) {
                                                Icon(
                                                    modifier = Modifier
                                                        .draggableHandle(
                                                            onDragStopped = {
                                                                val from = dragStartIndex
                                                                val to = dragEndIndex
                                                                if (from != null && to != null) {
                                                                    droppedMove = from to to
                                                                    queueAction(
                                                                        QueueAction.MoveItem(
                                                                            info.id,
                                                                            item.id,
                                                                            from = from,
                                                                            to = to,
                                                                        ),
                                                                    )
                                                                }
                                                                dragStartIndex = null
                                                                dragEndIndex = null
                                                            },
                                                        )
                                                        .size(16.dp)
                                                        .testTag(CollapsibleQueueSemantics.DRAG_HANDLE_TAG),
                                                    imageVector = TablerIcons.GripVertical,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.secondary,
                                                )
                                            }
                                        }

                                        // Long-click menu
                                        DropdownMenu(
                                            modifier = Modifier.menuHeightBound(),
                                            expanded = menuItemId == item.id,
                                            onDismissRequest = { menuItemId = null },
                                        ) {
                                            shareOption?.MenuItem { menuItemId = null }
                                            if (!isPlayed) {
                                                val track = item.track as? Track
                                                val mixSeed = (item.track as? AppMediaItem)?.takeIf { it.canStartEndlessMix }
                                                if (mixSeed != null && onStartEndlessMix != null) {
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(stringResource(Res.string.action_start_endless_mix))
                                                        },
                                                        leadingIcon = {
                                                            Icon(
                                                                imageVector = Icons.Default.CellTower,
                                                                contentDescription = null,
                                                            )
                                                        },
                                                        onClick = {
                                                            onStartEndlessMix(mixSeed)
                                                            menuItemId = null
                                                        },
                                                    )
                                                }
                                                if (track != null && onAddToPlaylist != null) {
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(stringResource(Res.string.action_add_to_playlist))
                                                        },
                                                        leadingIcon = {
                                                            Icon(
                                                                imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                                                contentDescription = null,
                                                            )
                                                        },
                                                        onClick = {
                                                            onAddToPlaylist(track)
                                                            menuItemId = null
                                                        },
                                                    )
                                                }
                                                if (!isCurrent) {
                                                    DropdownMenuItem(
                                                        text = { Text(stringResource(Res.string.queue_move_to_end)) },
                                                        leadingIcon = {
                                                            Icon(
                                                                imageVector = Icons.Default.VerticalAlignBottom,
                                                                contentDescription = null,
                                                            )
                                                        },
                                                        onClick = {
                                                            queueAction(QueueAction.MoveToEnd(info.id, item.id))
                                                            menuItemId = null
                                                        },
                                                    )
                                                }
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(Res.string.common_delete)) },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = Icons.Default.Delete,
                                                            contentDescription = null,
                                                        )
                                                    },
                                                    onClick = {
                                                        queueAction(
                                                            QueueAction.RemoveItems(
                                                                info.id,
                                                                listOf(item.id),
                                                            ),
                                                        )
                                                        menuItemId = null
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The bookmarks of the copy that plays, with their actions. The queue shows them among the chapter
 * rows of the current item; a tap seeks.
 */
class QueueBookmarks(
    val bookmarks: List<Bookmark>,
    val onClick: (Bookmark) -> Unit,
    val onRename: (Bookmark) -> Unit,
    val onDelete: (Bookmark) -> Unit,
)

/**
 * Display-only chapter row nested under the current audiobook. Tap-to-seek only:
 * no image, drag handle, menu, or delete. Kept private to this file so it cannot
 * be mistaken for a real queue item elsewhere.
 */
@Composable
private fun QueueChapterRow(
    chapter: Chapter,
    isActive: Boolean,
    isPlayed: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isPlayed) 0.5f else 1f)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(start = 72.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = chapter.name,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
            color = if (isActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.secondary
            },
        )

        if (chapter.end != null) {
            Text(
                text = chapter.duration.formatDuration(DurationUnit.SECONDS),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f),
            )
        }
    }
}

/**
 * The row of an item whose page is not loaded yet. It is laid out like a loaded row, with blank
 * text in the same styles, so it has the same height and the list does not jump when the page comes.
 */
@Composable
private fun QueuePlaceholderRow() {
    val shade = MaterialTheme.colorScheme.surfaceVariant
    Row(
        modifier = Modifier
            .padding(vertical = 1.dp)
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .testTag(CollapsibleQueueSemantics.PLACEHOLDER_TAG),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .padding(end = 8.dp)
                .size(40.dp)
                .clip(RoundedCornerShape(size = 4.dp))
                .background(shade),
        )
        Column(modifier = Modifier.weight(1f).wrapContentHeight()) {
            Text(
                modifier = Modifier.fillMaxWidth(0.6f).clip(RoundedCornerShape(4.dp)).background(shade),
                text = " ",
                maxLines = 1,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                modifier = Modifier.fillMaxWidth(0.4f).clip(RoundedCornerShape(4.dp)).background(shade),
                text = " ",
                maxLines = 1,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

object CollapsibleQueueSemantics {
    const val QUEUE_TAG: String = "CollapsibleQueue"
    const val PLACEHOLDER_TAG: String = "CollapsibleQueuePlaceholder"
    const val DRAG_HANDLE_TAG: String = "CollapsibleQueueDragHandle"
}
