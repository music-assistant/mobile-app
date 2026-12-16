package io.music_assistant.client.ui.compose.item

import io.music_assistant.client.data.model.client.Bookmark
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.SubItemContext
import io.music_assistant.client.data.model.client.items.Album
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Audiobook
import io.music_assistant.client.data.model.client.items.Genre
import io.music_assistant.client.data.model.client.items.MediaCollection
import io.music_assistant.client.data.model.client.items.Playlist
import io.music_assistant.client.data.model.client.items.Podcast
import io.music_assistant.client.data.model.client.items.PodcastEpisode
import io.music_assistant.client.data.model.client.items.RadioStation
import io.music_assistant.client.data.model.client.items.Track

/**
 * The tabs an item-details screen can show. [sortContext] drives the sort chip (null = no sorting);
 * [viewMediaType] drives the list/grid view-mode toggle (null = no toggle). Which tabs an item type
 * exposes is [tabsFor]; the selected tab is owned by [ItemDetailsViewModel.State].
 */
enum class ItemDetailsTab(
    val sortContext: SubItemContext?,
    val viewMediaType: MediaType?,
) {
    ALBUM_TRACKS(SubItemContext.ALBUM_TRACKS, MediaType.TRACK),
    PLAYLIST_ITEMS(SubItemContext.PLAYLIST_ITEMS, MediaType.TRACK),
    RADIO_TRACKS(SubItemContext.RADIO_TRACKS, MediaType.TRACK),
    RADIO_VERSIONS(null, MediaType.RADIO),
    PODCAST_EPISODES(SubItemContext.PODCAST_EPISODES, MediaType.TRACK),

    /** The other episodes of the podcast of an episode; the same list and sort as [PODCAST_EPISODES]. */
    OTHER_EPISODES(SubItemContext.PODCAST_EPISODES, MediaType.TRACK),
    COLLECTION_ITEMS(SubItemContext.COLLECTION_ITEMS, MediaType.TRACK),
    CHAPTERS(null, null),
    GENRE_ARTISTS(null, MediaType.ARTIST),
    GENRE_ALBUMS(null, MediaType.ALBUM),
    GENRE_TRACKS(null, MediaType.TRACK),
    GENRE_PLAYLISTS(null, MediaType.PLAYLIST),
    GENRE_RADIOS(null, MediaType.RADIO),
    GENRE_PODCASTS(null, MediaType.PODCAST),
    GENRE_AUDIOBOOKS(null, MediaType.AUDIOBOOK),
    TRACK_ALBUMS(null, MediaType.ALBUM),
    TRACK_VERSIONS(null, MediaType.TRACK),
    SIMILAR_TRACKS(null, MediaType.TRACK),
}

/** [hasBookmarks] shows the chapters tab of an episode without chapters, for its bookmarks. */
fun tabsFor(
    item: AppMediaItem,
    startPositionSupported: Boolean = false,
    hasBookmarks: Boolean = false,
): List<ItemDetailsTab> = when (item) {
    is Album -> listOf(ItemDetailsTab.ALBUM_TRACKS)
    is Playlist -> listOf(ItemDetailsTab.PLAYLIST_ITEMS)
    is RadioStation -> listOf(ItemDetailsTab.RADIO_TRACKS, ItemDetailsTab.RADIO_VERSIONS)
    is Podcast -> listOf(ItemDetailsTab.PODCAST_EPISODES)
    is PodcastEpisode -> listOfNotNull(
        ItemDetailsTab.OTHER_EPISODES.takeIf { item.podcast != null },
        ItemDetailsTab.CHAPTERS.takeIf {
            hasBookmarks || (startPositionSupported && !item.metadata?.chapters.isNullOrEmpty())
        },
    )
    is Audiobook -> listOf(ItemDetailsTab.CHAPTERS)
    is MediaCollection -> listOf(ItemDetailsTab.COLLECTION_ITEMS)
    is Genre -> GENRE_TABS
    is Track -> listOf(ItemDetailsTab.TRACK_ALBUMS, ItemDetailsTab.TRACK_VERSIONS, ItemDetailsTab.SIMILAR_TRACKS)
    else -> emptyList()
}

/** The rows of `music/genres/overview`, in the order of the server. */
val GENRE_TABS = listOf(
    ItemDetailsTab.GENRE_ARTISTS,
    ItemDetailsTab.GENRE_ALBUMS,
    ItemDetailsTab.GENRE_TRACKS,
    ItemDetailsTab.GENRE_PLAYLISTS,
    ItemDetailsTab.GENRE_RADIOS,
    ItemDetailsTab.GENRE_PODCASTS,
    ItemDetailsTab.GENRE_AUDIOBOOKS,
)

/**
 * True for the item types that [ItemDetailsViewModel] loads (its `getItemById`); keep both in step.
 * Gates a navigation to `ItemDetails` from a place that can show any media type.
 */
val AppMediaItem.opensItemDetails: Boolean
    get() = mediaType in ITEM_DETAILS_TYPES

private val ITEM_DETAILS_TYPES = setOf(
    MediaType.ARTIST,
    MediaType.ALBUM,
    MediaType.PLAYLIST,
    MediaType.RADIO,
    MediaType.PODCAST,
    MediaType.PODCAST_EPISODE,
    MediaType.AUDIOBOOK,
    MediaType.GENRE,
    MediaType.COLLECTION,
)

/** The bookmark actions of the chapters tab; [ItemDetailsViewModel] implements them. */
interface BookmarkListActions {
    fun onBookmarkClick(bookmark: Bookmark)
    fun renameBookmark(bookmark: Bookmark, name: String)
    fun deleteBookmark(bookmark: Bookmark)
    fun onChapterFilterSelected(filter: ChapterFilter)

    /** For previews and tests: does nothing. */
    object None : BookmarkListActions {
        override fun onBookmarkClick(bookmark: Bookmark) = Unit
        override fun renameBookmark(bookmark: Bookmark, name: String) = Unit
        override fun deleteBookmark(bookmark: Bookmark) = Unit
        override fun onChapterFilterSelected(filter: ChapterFilter) = Unit
    }
}

/** What the chapters tab lists, like the web frontend: both, the chapters only, or the bookmarks only. */
enum class ChapterFilter { ALL, CHAPTERS, BOOKMARKS }

/**
 * The filters of a chapter list. [ChapterFilter.ALL] only while the chapters fit the bookmarks
 * ([chaptersFit]): a bookmark of another copy would land under the wrong chapter.
 */
fun chapterFilters(hasChapters: Boolean, hasBookmarks: Boolean, chaptersFit: Boolean): List<ChapterFilter> = when {
    hasChapters && hasBookmarks ->
        listOfNotNull(ChapterFilter.ALL.takeIf { chaptersFit }, ChapterFilter.CHAPTERS, ChapterFilter.BOOKMARKS)
    hasBookmarks -> listOf(ChapterFilter.BOOKMARKS)
    else -> listOf(ChapterFilter.CHAPTERS)
}
