package io.music_assistant.client.data.model.client

import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.server.ServerProviderInstance

/**
 * A provider instance that can create a playlist, the same choice as the web frontend offers.
 * A create request without a provider goes to `builtin` on every server 2.x.
 */
data class PlaylistTarget(
    val instanceId: String,
    val name: String,
    /** The item types that a playlist on this provider can hold, in server feature order. */
    val mediaTypes: List<MediaType>,
    /** True if one playlist can hold more than one of [mediaTypes]. */
    val mixed: Boolean,
    /** True for `builtin` and a streaming service: a playlist there holds an item of any provider. */
    val holdsAnyProvider: Boolean,
    /** `playlist_tracks_edit`: items can be added after the create. */
    val editable: Boolean,
) {
    /** True if a new playlist here can hold all [items], by type and by provider. */
    fun accepts(items: List<AppMediaItem>): Boolean {
        val types = items.playlistTypes()
        return editable && types.isNotEmpty() && mediaTypes.containsAll(types) &&
            (mixed || types.size == 1) &&
            (holdsAnyProvider || items.all { item -> item.providerMappings.orEmpty().any { it.providerInstance == instanceId } })
    }

    /**
     * The `media_types` of a new playlist. A mixed playlist takes all [mediaTypes]. Otherwise the
     * type of [items] decides, and for an empty playlist the [chosen] type does.
     */
    fun mediaTypesFor(items: List<AppMediaItem>, chosen: MediaType?): List<MediaType> = when {
        mixed -> mediaTypes
        items.isNotEmpty() -> items.playlistTypes().toList()
        else -> listOfNotNull(chosen?.takeIf { it in mediaTypes } ?: mediaTypes.firstOrNull())
    }

    /** The type choices of an empty new playlist. Empty if no choice is necessary. */
    val typeChoices: List<MediaType> get() = if (mixed || mediaTypes.size < 2) emptyList() else mediaTypes

    companion object {
        private const val BUILTIN_DOMAIN = "builtin"
        private const val TRACKS_EDIT = "playlist_tracks_edit"
        private const val CREATE_MIXED = "playlist_create_mixed"

        // `playlist_create` is the deprecated name of `playlist_create_tracks`.
        private val createFeatures = listOf(
            "playlist_create" to MediaType.TRACK,
            "playlist_create_tracks" to MediaType.TRACK,
            "playlist_create_audiobooks" to MediaType.AUDIOBOOK,
            "playlist_create_podcast_episodes" to MediaType.PODCAST_EPISODE,
            "playlist_create_radios" to MediaType.RADIO,
        )

        /** The available providers that can create a playlist, `builtin` first, then by name. */
        fun from(providers: List<ServerProviderInstance>): List<PlaylistTarget> = providers
            .filter { it.available }
            .sortedWith(compareBy({ it.domain != BUILTIN_DOMAIN }, { it.name.lowercase() }))
            .mapNotNull { provider ->
                createFeatures
                    .filter { (feature, _) -> feature in provider.supportedFeatures }
                    .map { it.second }
                    .distinct()
                    .takeIf { it.isNotEmpty() }
                    ?.let { types ->
                        PlaylistTarget(
                            instanceId = provider.instanceId,
                            name = provider.name,
                            mediaTypes = types,
                            mixed = CREATE_MIXED in provider.supportedFeatures,
                            holdsAnyProvider = provider.domain == BUILTIN_DOMAIN || provider.isStreamingProvider == true,
                            editable = TRACKS_EDIT in provider.supportedFeatures,
                        )
                    }
            }
    }
}

/** A playlist to create. A null [target] leaves the provider to the server, which uses `builtin`. */
data class NewPlaylist(
    val name: String,
    val target: PlaylistTarget? = null,
    val mediaTypes: List<MediaType> = emptyList(),
)

// The server unwraps an album into its tracks.
private fun List<AppMediaItem>.playlistTypes(): Set<MediaType> =
    mapTo(LinkedHashSet()) { if (it.mediaType == MediaType.ALBUM) MediaType.TRACK else it.mediaType }
