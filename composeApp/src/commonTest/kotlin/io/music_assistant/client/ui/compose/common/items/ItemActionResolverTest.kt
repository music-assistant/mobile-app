package io.music_assistant.client.ui.compose.common.items

import io.music_assistant.client.data.model.client.ClickContext
import io.music_assistant.client.data.model.client.QueueOption
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.RecommendationFolder
import io.music_assistant.client.data.model.client.testAlbum
import io.music_assistant.client.data.model.client.testArtist
import io.music_assistant.client.data.model.client.testAudiobook
import io.music_assistant.client.data.model.client.testGenre
import io.music_assistant.client.data.model.client.testPlaylist
import io.music_assistant.client.data.model.client.testPodcast
import io.music_assistant.client.data.model.client.testPodcastEpisode
import io.music_assistant.client.data.model.client.testTrack
import io.music_assistant.client.data.model.server.PlayMediaSupport
import io.music_assistant.client.data.model.server.PlayMediaSupport.Companion.ALL
import io.music_assistant.client.data.play.PlayMode
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.action_play_album_from_here
import musicassistantclient.composeapp.generated.resources.action_play_from_here
import musicassistantclient.composeapp.generated.resources.action_play_playlist_from_here
import musicassistantclient.composeapp.generated.resources.action_play_podcast_from_here
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ItemActionResolverTest {
    // Regression: surfacing PLAY_FROM_HERE in the car per-kind tap dropdown renders the action
    // with a null context. title()/icon() must fall back rather than throw (they used to).
    @Test
    fun `play from here title falls back to generic for context-less surfaces`() {
        assertEquals(ItemAction.PlayFromHere.title(null), Res.string.action_play_from_here)
        assertEquals(
            ItemAction.PlayFromHere.title(ClickContext.ALBUM),
            Res.string.action_play_album_from_here,
        )
        assertEquals(
            ItemAction.PlayFromHere.title(ClickContext.PLAYLIST),
            Res.string.action_play_playlist_from_here,
        )
    }

    @Test
    fun `play from here icon resolves for context-less surfaces without throwing`() {
        // Just must not throw; album/playlist keep their specific icons (covered by the title test's
        // parity). A null context returns the generic list-play icon.
        ItemAction.PlayFromHere.icon(null)
    }

    @Test
    fun `long-click menu starts with play now`() {
        val actions = playbackBlock(testTrack(), context = null, support = ALL)
        assertEquals(ItemAction.Play(QueueOption.REPLACE), actions.first())
    }

    @Test
    fun `play-button overflow lists every queue option and start endless mix`() {
        val actions = resolvePlayButtonActions(testTrack(), ALL)
        assertEquals(fiveQueueOptions, actions.take(5))
        assertTrue(ItemAction.StartEndlessMix in actions, "tracks can start endless mix")
    }

    @Test
    fun `play-button overflow drops start endless mix when unavailable`() {
        val actions = resolvePlayButtonActions(testPodcastEpisode(), ALL)
        assertFalse(ItemAction.StartEndlessMix in actions)
        assertEquals(
            listOf(
                ItemAction.Play(QueueOption.REPLACE),
                ItemAction.Play(QueueOption.PLAY),
                ItemAction.Play(QueueOption.NEXT),
                ItemAction.Play(QueueOption.ADD),
                ItemAction.Play(QueueOption.REPLACE_NEXT),
            ),
            actions,
        )
    }

    @Test
    fun `play-button overflow is empty for a non-playable item`() {
        assertEquals(emptyList(), resolvePlayButtonActions(testTrack(isPlayable = false), ALL))
    }

    private fun playbackBlock(item: AppMediaItem, context: ClickContext?, support: PlayMediaSupport) =
        resolveLongClickActions(
            item = item,
            clickContext = context,
            canEditLibrary = true,
            dislikeSupported = false,
            librarySupported = false,
            canAddToPlaylist = false,
            canRemoveFromPlaylist = false,
            progressSupported = false,
            playMediaSupport = support,
        )

    private val fiveQueueOptions = listOf(
        QueueOption.REPLACE,
        QueueOption.PLAY,
        QueueOption.NEXT,
        QueueOption.ADD,
        QueueOption.REPLACE_NEXT,
    ).map { ItemAction.Play(it) }

    @Test
    fun `a playable browse folder offers the five queue options and play shuffled`() {
        val folder = RecommendationFolder(
            itemId = "audio/disc1",
            provider = "fs",
            name = "Disc 1",
            uri = "fs://folder/audio/disc1",
            images = emptyMap(),
            isPlayable = true,
        )
        assertEquals(fiveQueueOptions + ItemAction.PlayShuffled, playbackBlock(folder, null, ALL))
        assertEquals(fiveQueueOptions, playbackBlock(folder, null, PlayMediaSupport.NONE))
    }

    @Test
    fun `play shuffled is offered for containers only`() {
        assertTrue(ItemAction.PlayShuffled in playbackBlock(testAlbum(), null, ALL))
        assertTrue(ItemAction.PlayShuffled in playbackBlock(testArtist(), null, ALL))
        assertTrue(ItemAction.PlayShuffled in playbackBlock(testPlaylist(), null, ALL))
        assertTrue(ItemAction.PlayShuffled in playbackBlock(testGenre(), null, ALL))
        assertFalse(ItemAction.PlayShuffled in playbackBlock(testTrack(), null, ALL))
        assertFalse(ItemAction.PlayShuffled in playbackBlock(testPodcast(), null, ALL))
        assertFalse(ItemAction.PlayShuffled in playbackBlock(testAudiobook(), null, ALL))
    }

    @Test
    fun `play from beginning needs an episode with progress and server support`() {
        val fresh = testPodcastEpisode()
        val started = testPodcastEpisode(resumePositionMs = 90_000L)
        val finished = testPodcastEpisode(fullyPlayed = true)
        assertFalse(ItemAction.PlayFromBeginning in playbackBlock(fresh, null, ALL))
        assertTrue(ItemAction.PlayFromBeginning in playbackBlock(started, null, ALL))
        assertTrue(ItemAction.PlayFromBeginning in playbackBlock(finished, null, ALL))
        assertFalse(ItemAction.PlayFromBeginning in playbackBlock(finished, null, PlayMediaSupport.NONE))
        // An audiobook keeps its resume position: the server flag is for episodes only.
        assertFalse(ItemAction.PlayFromBeginning in playbackBlock(testAudiobook(), null, ALL))
    }

    @Test
    fun `an episode in its podcast offers play from here to latest`() {
        val episode = testPodcastEpisode()
        assertTrue(ItemAction.PlayFromHere in playbackBlock(episode, ClickContext.PODCAST, ALL))
        assertFalse(ItemAction.PlayFromHere in playbackBlock(episode, null, ALL))
        assertEquals(
            ItemAction.PlayFromHere.title(ClickContext.PODCAST),
            Res.string.action_play_podcast_from_here,
        )
    }

    @Test
    fun `each playback action maps to one play mode and the rest to none`() {
        assertEquals(PlayMode(QueueOption.REPLACE_NEXT), ItemAction.Play(QueueOption.REPLACE_NEXT).toPlayMode())
        assertEquals(
            ItemAction.PlayShuffled.toPlayMode(),
            PlayMode(QueueOption.REPLACE, shuffle = true),
        )
        assertEquals(
            ItemAction.PlayFromBeginning.toPlayMode(),
            PlayMode(QueueOption.PLAY, startFromBeginning = true),
        )
        assertEquals(
            ItemAction.PlayFromHere.toPlayMode(),
            PlayMode(QueueOption.REPLACE, fromHereInParent = true),
        )
        assertEquals(
            ItemAction.StartEndlessMix.toPlayMode(),
            PlayMode(QueueOption.REPLACE, endlessMix = true),
        )
        assertEquals(null, ItemAction.AddToLibrary.toPlayMode())
    }

    private val libraryWrites = setOf(
        ItemAction.AddToLibrary,
        ItemAction.RemoveFromLibrary,
        ItemAction.Favorite,
        ItemAction.Unfavorite,
        ItemAction.Dislike,
        ItemAction.RemoveDislike,
        ItemAction.AddToPlaylist,
        ItemAction.RemoveFromPlaylist,
        ItemAction.MarkPlayed,
        ItemAction.MarkUnplayed,
    )

    private fun longClickWrites(canEditLibrary: Boolean) = resolveLongClickActions(
        item = testPodcastEpisode(),
        canEditLibrary = canEditLibrary,
        dislikeSupported = true,
        librarySupported = true,
        canAddToPlaylist = true,
        canRemoveFromPlaylist = true,
        progressSupported = true,
        playMediaSupport = ALL,
    ).filter { it in libraryWrites }

    @Test
    fun `long-click menu offers library writes only with library write scope`() {
        assertTrue(longClickWrites(canEditLibrary = true).isNotEmpty())
        assertEquals(emptyList(), longClickWrites(canEditLibrary = false))
    }

    @Test
    fun `long-click menu keeps playback actions without library write scope`() {
        val actions = resolveLongClickActions(
            item = testTrack(),
            canEditLibrary = false,
            dislikeSupported = false,
            librarySupported = true,
            canAddToPlaylist = true,
            canRemoveFromPlaylist = true,
            progressSupported = true,
            playMediaSupport = ALL,
        )
        assertTrue(ItemAction.Play(QueueOption.REPLACE) in actions)
    }

    @Test
    fun `detail overflow is empty without library write scope`() {
        val overflow = { canEditLibrary: Boolean ->
            resolveDetailOverflowActions(
                item = testTrack(),
                canEditLibrary = canEditLibrary,
                dislikeSupported = false,
                librarySupported = true,
                canAddToPlaylist = true,
            )
        }
        assertTrue(overflow(true).isNotEmpty())
        assertEquals(emptyList(), overflow(false))
    }

    @Test
    fun `favorite menu has a like pair and a dislike pair on server 2_11`() {
        assertEquals(listOf(ItemAction.Favorite, ItemAction.Dislike), favoriteActions(null, dislikeSupported = true))
        assertEquals(listOf(ItemAction.Unfavorite, ItemAction.Dislike), favoriteActions(true, dislikeSupported = true))
        assertEquals(
            listOf(ItemAction.Favorite, ItemAction.RemoveDislike),
            favoriteActions(false, dislikeSupported = true),
        )
    }

    // An older server sends false for "not a favorite", so it is never a dislike there.
    @Test
    fun `favorite menu is a like toggle without dislike support`() {
        assertEquals(listOf(ItemAction.Favorite), favoriteActions(false, dislikeSupported = false))
        assertEquals(listOf(ItemAction.Unfavorite), favoriteActions(true, dislikeSupported = false))
    }

    @Test
    fun `favorite entries set the state that they name`() {
        assertEquals(true, ItemAction.Favorite.favorite)
        assertEquals(false, ItemAction.Dislike.favorite)
        assertEquals(null, ItemAction.Unfavorite.favorite)
        assertEquals(null, ItemAction.RemoveDislike.favorite)
    }

    @Test
    fun `track selection offers the queue options and add to playlist with library write`() {
        val queueOptions = listOf(
            QueueOption.REPLACE,
            QueueOption.PLAY,
            QueueOption.NEXT,
            QueueOption.ADD,
            QueueOption.REPLACE_NEXT,
        ).map { ItemAction.Play(it) }

        assertEquals(queueOptions + ItemAction.AddToPlaylist, resolveSelectionActions(canEditLibrary = true))
        assertEquals(queueOptions, resolveSelectionActions(canEditLibrary = false))
        // A selection that holds an item that goes into no playlist, such as an external track.
        assertEquals(queueOptions, resolveSelectionActions(canEditLibrary = true, canAddToPlaylist = false))
    }

    @Test
    fun `track selection on an editable playlist offers remove with library write`() {
        val withRemove = resolveSelectionActions(canEditLibrary = true, canRemoveFromPlaylist = true)
        assertEquals(listOf(ItemAction.AddToPlaylist, ItemAction.RemoveFromPlaylist), withRemove.takeLast(2))

        val readOnly = resolveSelectionActions(canEditLibrary = false, canRemoveFromPlaylist = true)
        assertFalse(ItemAction.RemoveFromPlaylist in readOnly)
    }
}
