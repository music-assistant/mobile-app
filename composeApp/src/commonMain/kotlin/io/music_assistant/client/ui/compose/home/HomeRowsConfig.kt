package io.music_assistant.client.ui.compose.home

import io.music_assistant.client.data.model.client.DiscoverRows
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

/** A home row as [DiscoverRows] knows it. */
interface IdProvider {
    val id: String

    /** False for a row that stays hidden until the user shows it. */
    val enabledByDefault: Boolean get() = true
}

/**
 * [rows], in their default order, arranged by [layout]: each with its visibility, the visible
 * rows first in the user's order, then the hidden rows in the same order. The visible block
 * stays contiguous at the top, so the reorder constraint (index < enabled count) holds.
 */
fun <T : IdProvider> arrangeHomeRows(rows: List<T>, layout: DiscoverRows): List<Pair<T, Boolean>> {
    val unique = rows.distinctBy { it.id }
    val resolved = layout.resolve(unique.map { it.id }, unique.defaultHiddenIds())
    val byId = unique.associateBy { it.id }
    val arranged = resolved.order.mapNotNull { id -> byId[id]?.let { it to (id !in resolved.hidden) } }
    return arranged.filter { it.second } + arranged.filterNot { it.second }
}

/**
 * [layout] with the result of an edit of the home page: [edited] holds the row ids in the edited
 * order with their visibility, and [rows] the rows in their default order. Only the rows whose
 * visibility changed get a hidden or shown entry, and only the visible rows move, so the rows
 * of the web frontend and of offline providers keep their slots. A row that left the server
 * while the user edited is skipped.
 */
fun DiscoverRows.withHomeRowsEdit(rows: List<IdProvider>, edited: List<Pair<String, Boolean>>): DiscoverRows {
    val available = rows.map { it.id }.distinct()
    val current = resolve(available, rows.defaultHiddenIds())
    val known = edited.filter { (id, _) -> id in available }
    val toggled = known.fold(this) { layout, (id, visible) ->
        if (visible == (id !in current.hidden)) layout else layout.withHidden(id, hidden = !visible)
    }
    val shownOrder = known.filter { it.second }.map { it.first }
    val currentShownOrder = current.order.filter { it in shownOrder }
    return if (shownOrder == currentShownOrder) toggled else toggled.withOrder(shownOrder, available) ?: toggled
}

/**
 * [local], the home layout that this client kept before the server stored it, as [DiscoverRows]
 * for the [folders] of the server. A local id is a folder `itemId`, so it applies to every folder
 * with that id; an id that matches no folder is kept as it is (the `shortcuts` row). A local
 * save holds every row it showed, so a shown row that the server marks default-off goes to
 * `shown`: the user keeps seeing what they saw.
 */
fun migratedDiscoverRows(local: List<LocalHomeRow>, folders: List<RecommendationFolder>): DiscoverRows {
    val foldersById = folders.groupBy { it.itemId }
    val rows = local.flatMap { pref ->
        foldersById[pref.id]?.map { Triple(it.discoverRowId, pref.enabled, it.enabledByDefault) }
            ?: listOf(Triple(pref.id, pref.enabled, true))
    }.distinctBy { it.first }
    return DiscoverRows(
        hidden = rows.filter { !it.second }.map { it.first },
        shown = rows.filter { it.second && !it.third }.map { it.first },
        order = rows.map { it.first },
    )
}

private fun List<IdProvider>.defaultHiddenIds(): Set<String> =
    filterNot { it.enabledByDefault }.mapTo(mutableSetOf()) { it.id }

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
    layout: DiscoverRows,
): List<RecommendationFolder> = arrangeHomeRows(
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
