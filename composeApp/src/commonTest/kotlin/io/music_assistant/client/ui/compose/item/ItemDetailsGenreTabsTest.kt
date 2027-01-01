package io.music_assistant.client.ui.compose.item

import io.music_assistant.client.data.model.client.items.Album
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Artist
import io.music_assistant.client.data.model.client.testArtist
import io.music_assistant.client.data.model.client.testAudiobook
import io.music_assistant.client.data.model.client.testGenre
import io.music_assistant.client.data.model.client.testPlaylist
import io.music_assistant.client.data.model.client.testPodcast
import io.music_assistant.client.data.model.client.testRadio
import io.music_assistant.client.data.model.client.testTrack
import io.music_assistant.client.ui.compose.common.DataState
import kotlin.test.Test
import kotlin.test.assertEquals

class ItemDetailsGenreTabsTest {
    private fun state(
        artists: DataState<List<Artist>> = DataState.Data(emptyList()),
        albums: DataState<List<Album>> = DataState.Data(emptyList()),
        others: DataState<List<AppMediaItem>> = DataState.Data(emptyList()),
    ) = ItemDetailsViewModel.State(
        itemState = DataState.Data(testGenre()),
        albumsState = albums,
        playableItemsState = DataState.NoData(),
        artistsState = artists,
        genreItemsState = others,
    )

    @Test
    fun `a genre with tracks only opens on the tracks tab`() {
        val state = state(others = DataState.Data(listOf(testTrack())))

        assertEquals(listOf(ItemDetailsTab.GENRE_TRACKS), state.tabs)
        assertEquals(ItemDetailsTab.GENRE_TRACKS, state.selectedTab)
    }

    @Test
    fun `a genre shows one tab for each row with items in server order`() {
        val state = state(
            artists = DataState.Data(listOf(testArtist())),
            others = DataState.Data(
                listOf(testAudiobook(), testPodcast(), testRadio(isEndless = true), testPlaylist(), testTrack()),
            ),
        )

        assertEquals(
            listOf(
                ItemDetailsTab.GENRE_ARTISTS,
                ItemDetailsTab.GENRE_TRACKS,
                ItemDetailsTab.GENRE_PLAYLISTS,
                ItemDetailsTab.GENRE_RADIOS,
                ItemDetailsTab.GENRE_PODCASTS,
                ItemDetailsTab.GENRE_AUDIOBOOKS,
            ),
            state.tabs,
        )
    }

    @Test
    fun `each genre tab lists the items of its media type only`() {
        val track = testTrack()
        val playlist = testPlaylist()
        val state = state(others = DataState.Data(listOf(track, playlist)))

        assertEquals(DataState.Data(listOf(track)), state.genreItems(ItemDetailsTab.GENRE_TRACKS))
        assertEquals(DataState.Data(listOf(playlist)), state.genreItems(ItemDetailsTab.GENRE_PLAYLISTS))
    }

    @Test
    fun `an empty genre keeps the artist and album tabs`() {
        assertEquals(listOf(ItemDetailsTab.GENRE_ARTISTS, ItemDetailsTab.GENRE_ALBUMS), state().tabs)
    }

    @Test
    fun `a loading genre shows the artist and album tabs only`() {
        val state = state(DataState.Loading(), DataState.Loading(), DataState.Loading())

        assertEquals(listOf(ItemDetailsTab.GENRE_ARTISTS, ItemDetailsTab.GENRE_ALBUMS), state.tabs)
        assertEquals(null, state.selectedTab)
    }

    @Test
    fun `a failed genre load shows the artist and album tabs only`() {
        val state = state(DataState.Error(), DataState.Error(), DataState.Error())

        assertEquals(listOf(ItemDetailsTab.GENRE_ARTISTS, ItemDetailsTab.GENRE_ALBUMS), state.tabs)
    }
}
