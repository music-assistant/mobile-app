package io.music_assistant.client.data.model.client

import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Audiobook
import io.music_assistant.client.data.model.client.items.PodcastEpisode

/**
 * A bookmark of the user on one copy of an audiobook or a podcast episode. Its position fits that
 * copy only, so it plays and seeks on that copy.
 */
data class Bookmark(
    val name: String,
    /** Position in seconds. */
    val start: Double,
    val providerInstance: String,
    val itemId: String,
    val mediaType: MediaType,
    /** The user can rename and delete it: Music Assistant or a provider that edits bookmarks keeps it. */
    val editable: Boolean,
) {
    /** The uri of the copy that the bookmark belongs to. */
    val copyUri: String get() = bookmarkCopyUri(mediaType, providerInstance, itemId)

    /** A key that is unique in one list: the server keys a bookmark by its copy and its start. */
    val key: String get() = "$providerInstance|$itemId|$start"
}

/** The uri that the server names a copy by in `bookmarks_updated` (`create_uri`). */
fun bookmarkCopyUri(mediaType: MediaType, providerInstance: String, itemId: String): String =
    "$providerInstance://${mediaType.serverValue}/$itemId"

/** The item whose bookmarks a screen shows. A change to one of [copyUris] loads them again. */
data class BookmarkTarget(
    val mediaType: MediaType,
    val itemId: String,
    val provider: String,
    val copyUris: Set<String>,
)

/** The bookmark target of an audiobook or a podcast episode; null for every other item. */
fun AppMediaItem.bookmarkTarget(): BookmarkTarget? {
    if (this !is Audiobook && this !is PodcastEpisode) return null
    return BookmarkTarget(
        mediaType = mediaType,
        itemId = itemId,
        provider = provider,
        copyUris = buildSet {
            uri?.let(::add)
            add(bookmarkCopyUri(mediaType, provider, itemId))
            providerMappings.orEmpty().forEach { add(bookmarkCopyUri(mediaType, it.providerInstance, it.itemId)) }
        },
    )
}

/** Whether the copy of [bookmark] is an available copy of this item, so a play request can start it. */
fun AppMediaItem.canPlayBookmark(bookmark: Bookmark): Boolean =
    providerMappings.orEmpty().any {
        it.providerInstance == bookmark.providerInstance && it.itemId == bookmark.itemId && it.available
    } || (provider == bookmark.providerInstance && itemId == bookmark.itemId)

/**
 * The chapters of an item fit the bookmarks of its copies only when the item has one copy: another
 * copy can have chapters of its own, like in the web frontend.
 */
val AppMediaItem.chaptersFitBookmarks: Boolean get() = providerMappings.orEmpty().size <= 1

/** One row of a chapter list: a chapter, or a bookmark. */
sealed interface ChapterListRow {
    val key: String

    /** [index] is the index of the chapter in the chapter list of the item. */
    data class ChapterRow(val index: Int, val chapter: Chapter) : ChapterListRow {
        override val key: String get() = "chapter:$index"
    }

    data class BookmarkRow(val bookmark: Bookmark) : ChapterListRow {
        override val key: String get() = "bookmark:${bookmark.key}"
    }
}

/**
 * The chapters, each followed by the bookmarks inside it, like the web frontend. A bookmark before
 * the first chapter goes under the first chapter. Without chapters, or when the chapters do not
 * fit the bookmarks ([chaptersFit]), all bookmarks follow the chapters.
 */
fun chapterListRows(
    chapters: List<Chapter>,
    bookmarks: List<Bookmark>,
    chaptersFit: Boolean = true,
): List<ChapterListRow> {
    val ordered = bookmarks.sortedBy { it.start }.map(ChapterListRow::BookmarkRow)
    val chapterRows = chapters.mapIndexed(ChapterListRow::ChapterRow)
    if (chapters.isEmpty() || !chaptersFit) return chapterRows + ordered
    val starts = chapterRows.sortedBy { it.chapter.start }
    return buildList {
        chapterRows.forEach { row ->
            add(row)
            val order = starts.indexOf(row)
            val next = starts.getOrNull(order + 1)?.chapter?.start
            addAll(
                ordered.filter {
                    (order == 0 || it.bookmark.start >= row.chapter.start) &&
                        (next == null || it.bookmark.start < next)
                },
            )
        }
    }
}
