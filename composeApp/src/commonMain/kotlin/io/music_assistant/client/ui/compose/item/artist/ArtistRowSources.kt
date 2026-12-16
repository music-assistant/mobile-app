package io.music_assistant.client.ui.compose.item.artist

import io.music_assistant.client.data.model.server.ServerProviderInstance
import io.music_assistant.client.ui.compose.item.ItemList

/**
 * A choice of the source picker of an artist row. [Automatic] is the web's "auto" of a release
 * row: the library while it has releases, else the first provider that has some.
 */
sealed interface RowSourceChoice {
    data object Automatic : RowSourceChoice

    data class Fixed(val itemList: ItemList) : RowSourceChoice
}

/**
 * The value of this source in the `artist.rowSources` user preference, as the web stores it:
 * `all` for the merged top tracks, `library` for the library releases, else a provider instance
 * id. Null for a list that has no saved source.
 */
val ItemList.rowSource: String?
    get() = when (this) {
        is ItemList.ArtistLibraryTopTracks -> providerFilter ?: ALL_SOURCE
        is ItemList.ArtistLibrary -> LIBRARY_SOURCE
        is ItemList.ArtistAlbums -> providerMappings.first().providerInstance
        else -> null
    }

/**
 * The option of [options] that the [saved] source names: the same source, else another account
 * of the same streaming service, as the web picks it. Null when none, so the row keeps its default.
 * [providers] is asked only when no option is the saved source itself.
 */
suspend fun savedSourceOption(
    options: List<ItemList>,
    saved: String,
    providers: suspend () -> List<ServerProviderInstance>,
): ItemList? = options.firstOrNull { it.rowSource == saved } ?: run {
    val byId = providers().associateBy { it.instanceId }
    val service = byId[saved]?.takeIf { it.isStreamingProvider == true }?.domain ?: return null
    options.firstOrNull { option ->
        option.rowSource?.let(byId::get)?.let { it.isStreamingProvider == true && it.domain == service } == true
    }
}

private const val ALL_SOURCE = "all"
private const val LIBRARY_SOURCE = "library"
