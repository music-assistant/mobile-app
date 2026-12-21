package io.music_assistant.client.ui.compose.item.artist

import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Artist
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.data.model.server.ProviderMapping
import io.music_assistant.client.data.model.server.ServerProviderInstance
import io.music_assistant.client.ui.compose.item.ItemList

internal const val ARTIST_TOPTRACKS_FEATURE = "artist_toptracks"
internal const val ARTIST_ALBUMS_FEATURE = "artist_albums"

/** One group per provider instance: an instance can hold several mappings of the same artist. */
internal fun Artist.providerGroups(): List<List<ProviderMapping>> =
    providerMappings.orEmpty().groupBy { it.providerInstance }.values.toList()

/**
 * The [providerGroups] of the instances in [providers], the list that the user may see, that
 * offer [feature] when one is given. The server keeps the mappings of a music source that is
 * hidden from the user and refuses a listing on it, so the web offers only these instances.
 */
internal fun Artist.visibleProviderGroups(
    providers: List<ServerProviderInstance>,
    feature: String? = null,
): List<List<ProviderMapping>> {
    val visible = providers.filter { feature == null || feature in it.supportedFeatures }
        .mapTo(HashSet()) { it.instanceId }
    return providerGroups().filter { it.first().providerInstance in visible }
}

/**
 * Top-tracks sources, as the web offers them. A library artist gets the merged library listing
 * first, then each mapped music provider and each metadata or plugin provider that serves top
 * tracks. A provider artist only has its own provider.
 */
internal fun Artist.topTracksOptions(providers: List<ServerProviderInstance>): List<ItemList> {
    if (!isLibraryItem) return providerGroups().map { ItemList.ArtistTopTracks(it) }

    val mapped = providerMappings.orEmpty().map { it.providerInstance }.toSet()
    val capable = providers.filter { it.available && ARTIST_TOPTRACKS_FEATURE in it.supportedFeatures }
    val music = capable.filter { it.type == "music" && it.instanceId in mapped }
    val discovery = capable.filter { it.type == "metadata" || it.type == "plugin" }
    return listOf(ItemList.ArtistLibraryTopTracks(itemId)) +
        (music + discovery).map { ItemList.ArtistLibraryTopTracks(itemId, it.instanceId) }
}

/**
 * The artist's own tracks, newest first by album year, as the web lists them when no top-tracks
 * source answers. Tracks without a known year go last.
 */
internal fun List<AppMediaItem>.newestFirstByAlbumYear(): List<AppMediaItem> =
    filterIsInstance<Track>().sortedWith(compareByDescending<Track> { it.album?.year ?: 0 })
