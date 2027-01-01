package io.music_assistant.client.ui.compose.item.artist

import io.music_assistant.client.data.model.client.AlbumType
import io.music_assistant.client.data.model.client.IdProvider
import io.music_assistant.client.data.model.client.RowsConfig
import io.music_assistant.client.data.model.client.arrangeRows
import io.music_assistant.client.data.model.client.withRowsEdit

/**
 * The rows of the artist page that this client renders, in the default order of the web
 * frontend (`components/artist/artistRows.ts`). [key] is the id in the `artist.rows` user
 * preference. The web rows that this client does not render (`bio`, `similar_artists`,
 * `provider_mappings`, `artwork`) keep their saved state, because [RowsConfig] keeps every id.
 */
enum class ArtistRow(
    val key: String,
    val audience: Audience,
    // The server lists the row for a library artist only.
    val libraryOnly: Boolean = false,
    // Hidden while this other row is, until the user shows or hides this one.
    val hiddenWith: ArtistRow? = null,
) {
    TOP_TRACKS("top_tracks", Audience.MUSIC),
    ALBUMS("albums", Audience.MUSIC),
    SINGLES_EPS("singles_eps", Audience.MUSIC),
    APPEARS_ON("appears_on", Audience.MUSIC, libraryOnly = true),
    DISCOGRAPHY("discography", Audience.MUSIC, libraryOnly = true),
    DISCOGRAPHY_SECOND("discography_second", Audience.MUSIC, libraryOnly = true, hiddenWith = DISCOGRAPHY),
    AUDIOBOOKS("audiobooks", Audience.AUDIOBOOK, libraryOnly = true),
    AUDIOBOOKS_ALL("audiobooks_all", Audience.AUDIOBOOK),
    ;

    /** A singer has the music rows, an author or a narrator the audiobook rows. */
    enum class Audience { MUSIC, AUDIOBOOK }

    val isDiscography: Boolean get() = this == DISCOGRAPHY || this == DISCOGRAPHY_SECOND

    /**
     * The release types of a discography row in [saved], the `artist.discographyTypes` user
     * preference by row key: the known types in the web's order, or the row default when none.
     */
    fun discographyTypes(saved: Map<String, List<String>>): List<AlbumType> = discographyTypes(saved[key].orEmpty())

    /**
     * The saved types of this discography row with [type] ticked or unticked, as the server
     * stores them. The last ticked type stays, so a row never shows nothing, like the web.
     */
    fun withDiscographyTypeToggled(saved: List<String>, type: AlbumType): List<String> {
        val types = discographyTypes(saved)
        val toggled = when {
            type !in types -> DISCOGRAPHY_TYPES.filter { it in types || it == type }
            types.size == 1 -> types
            else -> types - type
        }
        return toggled.map { it.serverValue }
    }

    private fun discographyTypes(saved: List<String>): List<AlbumType> =
        DISCOGRAPHY_TYPES.filter { it.serverValue in saved }.ifEmpty { DEFAULT_DISCOGRAPHY_TYPES[this].orEmpty() }

    companion object {
        /** The release types a discography row can show, in the web's order. */
        val DISCOGRAPHY_TYPES = listOf(
            AlbumType.ALBUM,
            AlbumType.SINGLE,
            AlbumType.EP,
            AlbumType.COMPILATION,
            AlbumType.LIVE,
            AlbumType.SOUNDTRACK,
        )

        private val DEFAULT_DISCOGRAPHY_TYPES = mapOf(
            DISCOGRAPHY to listOf(AlbumType.ALBUM),
            DISCOGRAPHY_SECOND to listOf(AlbumType.LIVE),
        )

        /**
         * The rows an artist can have, in the default order: the rows of its [audience], without
         * the library-only rows for a provider artist, and without the rows that need
         * [libraryListings] (appears on, discography) when the server does not list them.
         */
        fun available(audience: Audience, isLibraryItem: Boolean, libraryListings: Boolean): List<ArtistRow> =
            entries.filter { row ->
                row.audience == audience &&
                    (!row.libraryOnly || isLibraryItem) &&
                    (row.audience == Audience.AUDIOBOOK || row !in LISTING_ROWS || libraryListings)
            }

        private val LISTING_ROWS = setOf(APPEARS_ON, DISCOGRAPHY, DISCOGRAPHY_SECOND)
    }
}

/** [available] arranged by [layout], each with its visibility; the visible rows come first. */
fun arrangeArtistRows(available: List<ArtistRow>, layout: RowsConfig): List<Pair<ArtistRow, Boolean>> =
    arrangeRows(available.map { ArtistRowEntry(it, it.hiddenWith?.key !in layout.hidden) }, layout)
        .map { (entry, visible) -> entry.row to visible }

/**
 * The layout with the result of an edit of the artist page: [edited] holds the rows in the
 * edited order with their visibility. A row that follows a hidden row and stays hidden with it
 * gets no entry, so it shows again with that row, like on the web.
 */
fun RowsConfig.withArtistRowsEdit(available: List<ArtistRow>, edited: List<Pair<ArtistRow, Boolean>>): RowsConfig {
    val visible = edited.toMap()
    val rows = available.map { ArtistRowEntry(it, it.hiddenWith?.let(visible::get) ?: true) }
    return withRowsEdit(rows, edited.map { (row, shown) -> row.key to shown })
}

/** [available] in the user's order, without the rows that [layout] hides. */
fun visibleArtistRows(available: List<ArtistRow>, layout: RowsConfig): List<ArtistRow> =
    arrangeArtistRows(available, layout).filter { it.second }.map { it.first }

// A row that follows a hidden row starts hidden, like a default-off row.
private class ArtistRowEntry(val row: ArtistRow, override val enabledByDefault: Boolean) : IdProvider {
    override val id: String get() = row.key
}
