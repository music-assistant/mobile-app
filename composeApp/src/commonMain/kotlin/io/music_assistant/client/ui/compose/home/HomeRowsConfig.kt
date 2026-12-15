package io.music_assistant.client.ui.compose.home

import io.music_assistant.client.data.model.client.IdProvider
import io.music_assistant.client.data.model.client.RowsConfig
import io.music_assistant.client.data.model.client.arrangeRows
import io.music_assistant.client.data.model.client.items.Album
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Artist
import io.music_assistant.client.data.model.client.items.Audiobook
import io.music_assistant.client.data.model.client.items.Genre
import io.music_assistant.client.data.model.client.items.Playlist
import io.music_assistant.client.data.model.client.items.Podcast
import io.music_assistant.client.data.model.client.items.PodcastEpisode
import io.music_assistant.client.data.model.client.items.RadioStation
import io.music_assistant.client.data.model.client.items.RecommendationFolder
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.settings.SettingsRepository.LocalHomeRow
import io.music_assistant.client.ui.compose.common.items.lazyListKey

// Public rather than internal: `AutoLibrary` lives in the `androidApp` module and mirrors the
// home rows through these rules.

/**
 * [local], the home layout that this client kept before the server stored it, as [RowsConfig]
 * for the [folders] of the server. A local id is a folder `itemId`, so it applies to every folder
 * with that id; an id that matches no folder is kept as it is (the `shortcuts` row). A local
 * save holds every row it showed, so a shown row that the server marks default-off goes to
 * `shown`: the user keeps seeing what they saw.
 */
fun migratedDiscoverRows(local: List<LocalHomeRow>, folders: List<RecommendationFolder>): RowsConfig {
    val foldersById = folders.groupBy { it.itemId }
    val rows = local.flatMap { pref ->
        foldersById[pref.id]?.map { Triple(it.discoverRowId, pref.enabled, it.enabledByDefault) }
            ?: listOf(Triple(pref.id, pref.enabled, true))
    }.distinctBy { it.first }
    return RowsConfig(
        hidden = rows.filter { !it.second }.map { it.first },
        shown = rows.filter { it.second && !it.third }.map { it.first },
        order = rows.map { it.first },
    )
}

/** Types a home row renders; anything else in a row (sound effects, nested folders) is skipped. */
fun AppMediaItem.isHomeRowItem(): Boolean =
    this is Track ||
            this is Artist ||
            this is Album ||
            this is Playlist ||
            this is Audiobook ||
            this is Podcast ||
            this is PodcastEpisode ||
            this is RadioStation ||
            this is Genre

/**
 * The resolved recommendation [folders] the home page shows, in the user's order: rows with
 * something to render, deduped, arranged by [layout], visible only.
 */
fun visibleHomeFolders(
    folders: List<RecommendationFolder>,
    layout: RowsConfig,
): List<RecommendationFolder> = arrangeRows(
    rows = folders
        .filter { folder -> folder.items.orEmpty().any { it.isHomeRowItem() } }
        .distinctBy { it.lazyListKey() }
        .map(::FolderRow),
    layout = layout,
).mapNotNull { (row, visible) -> row.folder.takeIf { visible } }

private class FolderRow(val folder: RecommendationFolder) : IdProvider {
    override val id: String get() = folder.discoverRowId
    override val enabledByDefault: Boolean get() = folder.enabledByDefault
}
