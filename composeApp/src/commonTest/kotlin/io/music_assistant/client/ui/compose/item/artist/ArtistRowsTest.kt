package io.music_assistant.client.ui.compose.item.artist

import io.music_assistant.client.data.model.client.AlbumType
import io.music_assistant.client.data.model.client.RowsConfig
import io.music_assistant.client.ui.compose.item.artist.ArtistRow.ALBUMS
import io.music_assistant.client.ui.compose.item.artist.ArtistRow.APPEARS_ON
import io.music_assistant.client.ui.compose.item.artist.ArtistRow.AUDIOBOOKS
import io.music_assistant.client.ui.compose.item.artist.ArtistRow.AUDIOBOOKS_ALL
import io.music_assistant.client.ui.compose.item.artist.ArtistRow.Audience
import io.music_assistant.client.ui.compose.item.artist.ArtistRow.DISCOGRAPHY
import io.music_assistant.client.ui.compose.item.artist.ArtistRow.DISCOGRAPHY_SECOND
import io.music_assistant.client.ui.compose.item.artist.ArtistRow.SINGLES_EPS
import io.music_assistant.client.ui.compose.item.artist.ArtistRow.TOP_TRACKS
import kotlin.test.Test
import kotlin.test.assertEquals

// The expected values follow the web frontend's components/artist/artistRows.ts.
class ArtistRowsTest {
    private val music = ArtistRow.available(Audience.MUSIC, isLibraryItem = true, libraryListings = true)

    @Test
    fun `a library singer has every music row in the web order`() {
        assertEquals(listOf(TOP_TRACKS, ALBUMS, SINGLES_EPS, APPEARS_ON, DISCOGRAPHY, DISCOGRAPHY_SECOND), music)
    }

    @Test
    fun `a provider singer has no library-only row`() {
        assertEquals(
            listOf(TOP_TRACKS, ALBUMS, SINGLES_EPS),
            ArtistRow.available(Audience.MUSIC, isLibraryItem = false, libraryListings = true),
        )
    }

    @Test
    fun `a server without the library listings has no appears on and no discography`() {
        assertEquals(
            listOf(TOP_TRACKS, ALBUMS, SINGLES_EPS),
            ArtistRow.available(Audience.MUSIC, isLibraryItem = true, libraryListings = false),
        )
    }

    @Test
    fun `an author has the audiobook rows and the library row only in the library`() {
        assertEquals(
            listOf(AUDIOBOOKS, AUDIOBOOKS_ALL),
            ArtistRow.available(Audience.AUDIOBOOK, isLibraryItem = true, libraryListings = false),
        )
        assertEquals(
            listOf(AUDIOBOOKS_ALL),
            ArtistRow.available(Audience.AUDIOBOOK, isLibraryItem = false, libraryListings = true),
        )
    }

    @Test
    fun `an empty layout shows every row`() {
        assertEquals(music, visibleArtistRows(music, RowsConfig()))
    }

    @Test
    fun `the layout hides and orders the rows and keeps the web rows it does not know`() {
        // An unsaved row goes right after its nearest earlier default sibling, as on the web.
        val layout = RowsConfig(
            hidden = listOf("albums", "bio"),
            order = listOf("bio", "discography", "top_tracks", "similar_artists"),
        )
        assertEquals(
            listOf(DISCOGRAPHY, DISCOGRAPHY_SECOND, TOP_TRACKS, SINGLES_EPS, APPEARS_ON),
            visibleArtistRows(music, layout),
        )
    }

    @Test
    fun `the second discography row hides with the first until the user shows it`() {
        val hidden = RowsConfig(hidden = listOf("discography"))
        assertEquals(listOf(TOP_TRACKS, ALBUMS, SINGLES_EPS, APPEARS_ON), visibleArtistRows(music, hidden))

        val shown = hidden.copy(shown = listOf("discography_second"))
        assertEquals(
            listOf(TOP_TRACKS, ALBUMS, SINGLES_EPS, APPEARS_ON, DISCOGRAPHY_SECOND),
            visibleArtistRows(music, shown),
        )
    }

    @Test
    fun `a discography row without saved types shows its default`() {
        assertEquals(listOf(AlbumType.ALBUM), DISCOGRAPHY.discographyTypes(emptyMap()))
        assertEquals(listOf(AlbumType.LIVE), DISCOGRAPHY_SECOND.discographyTypes(mapOf("discography" to listOf("ep"))))
    }

    @Test
    fun `saved discography types keep the web order and drop unknown values`() {
        assertEquals(
            listOf(AlbumType.EP, AlbumType.LIVE),
            DISCOGRAPHY.discographyTypes(mapOf("discography" to listOf("live", "unknown", "ep"))),
        )
        assertEquals(listOf(AlbumType.ALBUM), DISCOGRAPHY.discographyTypes(mapOf("discography" to listOf("unknown"))))
    }

    @Test
    fun `a ticked release type joins the saved types in the web order`() {
        assertEquals(listOf("album", "ep"), DISCOGRAPHY.withDiscographyTypeToggled(listOf("ep"), AlbumType.ALBUM))
        // No saved types means the row default.
        val toggled = DISCOGRAPHY_SECOND.withDiscographyTypeToggled(emptyList(), AlbumType.ALBUM)
        assertEquals(listOf("album", "live"), toggled)
    }

    @Test
    fun `the last ticked release type stays`() {
        assertEquals(listOf("album"), DISCOGRAPHY.withDiscographyTypeToggled(emptyList(), AlbumType.ALBUM))
        assertEquals(listOf("ep"), DISCOGRAPHY.withDiscographyTypeToggled(listOf("album", "ep"), AlbumType.ALBUM))
    }
}
