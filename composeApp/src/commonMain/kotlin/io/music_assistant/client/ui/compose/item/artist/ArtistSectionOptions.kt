package io.music_assistant.client.ui.compose.item.artist

import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Artist
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.data.model.server.ProviderMapping
import io.music_assistant.client.data.model.server.ServerProviderInstance
import io.music_assistant.client.ui.compose.item.ItemList

internal const val ARTIST_TOPTRACKS_FEATURE = "artist_toptracks"
internal const val SIMILAR_ARTISTS_FEATURE = "similar_artists"

/** One group per provider instance: an instance can hold several mappings of the same artist. */
internal fun Artist.providerGroups(): List<List<ProviderMapping>> =
    providerMappings.orEmpty().groupBy { it.providerInstance }.values.toList()

/**
 * Top-tracks sources, as the web offers them. A library artist gets the merged library listing
 * first, then each mapped music provider and each metadata or plugin provider that serves top
 * tracks. A provider artist only has its own provider.
 */
internal fun Artist.topTracksOptions(providers: List<ServerProviderInstance>): List<ItemList> {
    if (!isLibraryItem) return providerGroups().map { ItemList.ArtistTopTracks(it) }
    return listOf(ItemList.ArtistLibraryTopTracks(itemId)) +
        capableProviders(providers, ARTIST_TOPTRACKS_FEATURE).map { ItemList.ArtistLibraryTopTracks(itemId, it) }
}

/**
 * Similar-artist sources, as the web offers them: for a library artist the merged listing
 * first, then each provider of [capableProviders]. A provider artist only has its own provider.
 */
internal fun Artist.similarArtistsOptions(providers: List<ServerProviderInstance>): List<ItemList> {
    if (!isLibraryItem) return listOf(ItemList.ArtistSimilarArtists(itemId, provider))
    return listOf(ItemList.ArtistSimilarArtists(itemId, provider)) +
        capableProviders(providers, SIMILAR_ARTISTS_FEATURE)
            .map { ItemList.ArtistSimilarArtists(itemId, provider, providerFilter = it) }
}

/** Each mapped music provider and each metadata or plugin provider with [feature]. */
private fun Artist.capableProviders(providers: List<ServerProviderInstance>, feature: String): List<String> {
    val mapped = providerMappings.orEmpty().map { it.providerInstance }.toSet()
    val capable = providers.filter { it.available && feature in it.supportedFeatures }
    val music = capable.filter { it.type == "music" && it.instanceId in mapped }
    val discovery = capable.filter { it.type == "metadata" || it.type == "plugin" }
    return (music + discovery).map { it.instanceId }
}

/**
 * The artist's own tracks, newest first by album year, as the web lists them when no top-tracks
 * source answers. Tracks without a known year go last.
 */
internal fun List<AppMediaItem>.newestFirstByAlbumYear(): List<AppMediaItem> =
    filterIsInstance<Track>().sortedWith(compareByDescending<Track> { it.album?.year ?: 0 })
