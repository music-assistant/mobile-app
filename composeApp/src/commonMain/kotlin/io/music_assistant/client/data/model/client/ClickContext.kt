package io.music_assistant.client.data.model.client

/**
 * The container page a list item is shown on. It decides how a tapped track plays and which
 * "Play from here" entry the long-press menu offers. Any other list has no context.
 */
enum class ClickContext { ALBUM, PLAYLIST, PODCAST }

/** Detail-screen tabs already carry a SubItemContext; map it to the container page it lists. */
fun SubItemContext.toClickContext(): ClickContext? = when (this) {
    SubItemContext.ALBUM_TRACKS -> ClickContext.ALBUM
    SubItemContext.PLAYLIST_ITEMS -> ClickContext.PLAYLIST
    SubItemContext.PODCAST_EPISODES -> ClickContext.PODCAST
    SubItemContext.ARTIST_TRACKS,
    SubItemContext.ARTIST_ALBUMS,
    SubItemContext.COLLECTION_ITEMS,
    SubItemContext.RADIO_TRACKS,
    SubItemContext.ARTIST_TOP_TRACKS,
    SubItemContext.ARTIST_ALL_ALBUMS,
    SubItemContext.ARTIST_LIBRARY_ALBUMS,
    SubItemContext.ARTIST_APPEARS_ON,
    SubItemContext.ARTIST_DISCOGRAPHY,
    SubItemContext.ARTIST_AUDIOBOOKS,
    SubItemContext.ARTIST_SIMILAR_ARTISTS,
    -> null
}
