package io.music_assistant.client.ui.compose.item.artist

import io.music_assistant.client.data.model.client.AlbumType
import io.music_assistant.client.data.model.client.IdProvider
import io.music_assistant.client.data.model.client.RowsConfig
import io.music_assistant.client.data.model.client.arrangeRows

/**
 * The rows of the artist page that this client renders, in the default order of the web
 * frontend (`components/artist/artistRows.ts`). [key] is the id in the `artist.rows` user
 * preference. The web rows that this client does not render (`bio`, `provider_mappings`,
 * `artwork`) keep their saved state, because [RowsConfig] keeps every id. The biography stays in
 * the page header.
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
    SIMILAR_ARTISTS("similar_artists", Audience.MUSIC),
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
    fun discographyTypes(saved: Map<String, List<String>>): List<AlbumType> =
        DISCOGRAPHY_TYPES.filter { it.serverValue in saved[key].orEmpty() }
            .ifEmpty { DEFAULT_DISCOGRAPHY_TYPES[this].orEmpty() }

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

/** [available] in the user's order, without the rows that [layout] hides. */
fun visibleArtistRows(available: List<ArtistRow>, layout: RowsConfig): List<ArtistRow> =
    arrangeArtistRows(available, layout).filter { it.second }.map { it.first }

// A row that follows a hidden row starts hidden, like a default-off row.
private class ArtistRowEntry(val row: ArtistRow, override val enabledByDefault: Boolean) : IdProvider {
    override val id: String get() = row.key
}
