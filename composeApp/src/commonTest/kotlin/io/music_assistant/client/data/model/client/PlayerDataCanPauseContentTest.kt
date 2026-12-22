package io.music_assistant.client.data.model.client

import io.music_assistant.client.data.model.client.items.PlayableItem
import io.music_assistant.client.ui.compose.common.DataState
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Pins the web app's Stop rule: a live input without pause support and a radio stream end with Stop. */
class PlayerDataCanPauseContentTest {
    private fun playerData(item: PlayableItem? = null, mediaType: MediaType? = null): PlayerData {
        val base = PlayerDataFixtures.playerData()
        val queue = (base.queue as DataState.Data).data
        return base.copy(
            player = base.player.copy(currentMedia = mediaType?.let(::media)),
            queue = DataState.Data(
                queue.copy(
                    info = queue.info.copy(
                        currentItem = item?.let {
                            QueueTrack(id = "qi", track = it, isPlayable = true, format = null, provider = null)
                        },
                    ),
                ),
            ),
        )
    }

    private fun media(mediaType: MediaType) = PlayerMedia(
        title = "title", artist = null, album = null, imageUrl = null, duration = null,
        queueId = null, queueItemId = null, mediaType = mediaType, uri = null,
    )

    @Test
    fun aTrackCanPause() {
        assertTrue(playerData(testTrack(), MediaType.TRACK).canPauseContent)
    }

    @Test
    fun nothingPlayingCanPause() {
        assertTrue(playerData().canPauseContent)
    }

    @Test
    fun aRadioStreamCannotPause() {
        assertFalse(playerData(testRadio(), MediaType.RADIO).canPauseContent)
    }

    @Test
    fun aSourceFollowsItsOwnFlag() {
        assertFalse(playerData(testAudioSource(canPlayPause = false)).canPauseContent)
        assertTrue(playerData(testAudioSource(canPlayPause = true), MediaType.RADIO).canPauseContent)
    }

    @Test
    fun aQueueSourceFollowsItsOwnFlag() {
        val data = playerData(testTrack(), MediaType.TRACK)
        fun withQueueSource(source: PlayerSource) =
            data.copy(player = data.player.copy(sources = listOf(source)))

        assertFalse(
            withQueueSource(PlayerSource(id = data.player.id, canPlayPause = false)).canPauseContent,
        )
        assertTrue(
            withQueueSource(PlayerSource(id = data.player.id, canPlayPause = true)).canPauseContent,
        )
    }

    @Test
    fun aRadioStreamStaysStopOnAQueueThatCanPause() {
        val data = playerData(testRadio(), MediaType.RADIO).let { base ->
            base.copy(
                player = base.player.copy(
                    sources = listOf(PlayerSource(id = base.player.id, canPlayPause = true)),
                ),
            )
        }

        assertFalse(data.canPauseContent, "a radio stream cannot pause, whatever the queue reports")
    }

    @Test
    fun aQueueSourceWithoutTheFlagKeepsTheMediaDefault() {
        fun withQueueSource(data: PlayerData) =
            data.copy(player = data.player.copy(sources = listOf(PlayerSource(id = data.player.id))))

        assertTrue(withQueueSource(playerData(testTrack(), MediaType.TRACK)).canPauseContent)
        assertFalse(withQueueSource(playerData(testRadio(), MediaType.RADIO)).canPauseContent)
    }

    @Test
    fun anExternalSourceFollowsItsOwnFlag() {
        val uri = "spotify://audio_source/1"
        fun onInput(canPause: Boolean?) = playerData(mediaType = MediaType.TRACK).let {
            it.copy(
                player = it.player.copy(
                    activeSource = uri,
                    sources = listOf(PlayerSource(id = uri, canPlayPause = canPause)),
                ),
            )
        }

        assertTrue(onInput(canPause = true).canPauseContent)
        assertFalse(onInput(canPause = false).canPauseContent)
        assertFalse(onInput(canPause = null).canPauseContent, "a source without the flag only stops")
    }

    @Test
    fun seekFollowsTheExternalSourceAndIsOffForRadio() {
        val uri = "spotify://audio_source/1"
        fun onInput(canSeek: Boolean) = playerData(mediaType = MediaType.TRACK).let {
            it.copy(
                player = it.player.copy(
                    activeSource = uri,
                    sources = listOf(PlayerSource(id = uri, canSeek = canSeek)),
                ),
            )
        }

        assertTrue(onInput(canSeek = true).canSeekContent)
        assertFalse(onInput(canSeek = false).canSeekContent)
        assertTrue(playerData(testTrack(), MediaType.TRACK).canSeekContent)
        assertFalse(playerData(testRadio(), MediaType.RADIO).canSeekContent)
    }
}
