package io.music_assistant.client.data.model.client

import io.music_assistant.client.data.model.server.ProviderMapping
import io.music_assistant.client.ui.compose.common.DataState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Mirrors the web frontend's tests for `resolveCurrentChapter`
 * (frontend tests/helpers/chapters.test.ts) so both clients agree on
 * chapter-boundary semantics.
 */
class ChapterProgressTest {
    private val chapters = listOf(
        Chapter(position = 1, name = "Intro", start = 0.0, end = 60.0),
        Chapter(position = 2, name = "Middle", start = 60.0, end = 120.0),
        Chapter(position = 3, name = "End", start = 120.0, end = null),
    )

    @Test
    fun resolvesChapterRangesAsHalfOpenIntervals() {
        assertEquals("Intro", resolveCurrentChapter(chapters, 0.0, 180.0)?.chapter?.name)
        assertEquals("Middle", resolveCurrentChapter(chapters, 60.0, 180.0)?.chapter?.name)
    }

    @Test
    fun usesMediaDurationForFinalOpenEndedChapter() {
        val resolved = resolveCurrentChapter(chapters, 150.0, 180.0)
        assertEquals(120.0, resolved?.start)
        assertEquals(180.0, resolved?.end)
        assertEquals(60.0, resolved?.duration)
    }

    @Test
    fun keepsOpenEndedFinalChapterActiveWithoutMediaDuration() {
        val resolved = resolveCurrentChapter(chapters, 150.0, null)
        assertEquals(120.0, resolved?.start)
        assertEquals(Double.POSITIVE_INFINITY, resolved?.end)
    }

    @Test
    fun keepsFinalChapterActiveAtExactMediaCompletion() {
        val resolved = resolveCurrentChapter(chapters, 180.0, 180.0)
        assertEquals(chapters[2], resolved?.chapter)
        assertEquals(120.0, resolved?.start)
        assertEquals(180.0, resolved?.end)
    }

    @Test
    fun returnsNullOutsideChapterRanges() {
        assertNull(resolveCurrentChapter(chapters, -1.0, 180.0))
        assertNull(resolveCurrentChapter(chapters, null, 180.0))
    }

    @Test
    fun returnsNullForMissingOrEmptyChapters() {
        assertNull(resolveCurrentChapter(null, 10.0, 180.0))
        assertNull(resolveCurrentChapter(emptyList(), 10.0, 180.0))
    }

    @Test
    fun resolvesChaptersByStartTimeWhenMetadataIsUnsorted() {
        val unsorted = listOf(chapters[2], chapters[0], chapters[1])
        assertEquals("Middle", resolveCurrentChapter(unsorted, 75.0, 180.0)?.chapter?.name)
    }

    @Test
    fun derivesEndFromNextChapterStartWhenChapterHasNoEnd() {
        val openEnded = listOf(
            Chapter(position = 1, name = "One", start = 0.0, end = null),
            Chapter(position = 2, name = "Two", start = 90.0, end = null),
        )
        val resolved = resolveCurrentChapter(openEnded, 30.0, 300.0)
        assertEquals("One", resolved?.chapter?.name)
        assertEquals(90.0, resolved?.end)
    }

    @Test
    fun skipsZeroLengthChapters() {
        val degenerate = listOf(
            Chapter(position = 1, name = "Empty", start = 60.0, end = 60.0),
            Chapter(position = 2, name = "Real", start = 60.0, end = 120.0),
        )
        assertEquals("Real", resolveCurrentChapter(degenerate, 60.0, 180.0)?.chapter?.name)
    }

    @Test
    fun mapsBetweenAbsoluteAndRelativePositions() {
        val resolved = resolveCurrentChapter(chapters, 75.0, 180.0)!!
        assertEquals(15.0, resolved.relativeSec(75.0))
        assertEquals(75.0, resolved.absoluteSec(15.0))
        // Clamped to the chapter bounds.
        assertEquals(0.0, resolved.relativeSec(30.0))
        assertEquals(120.0, resolved.absoluteSec(999.0))
    }

    @Test
    fun resumeChapterResolvesStoredResumePosition() {
        val book = testAudiobook().copy(chapters = chapters, duration = 180.0, resumePositionMs = 75_000)
        assertEquals(chapters[1], book.resumeChapter())
    }

    @Test
    fun resumeChapterIsNullWhenNotStartedOrFullyPlayed() {
        val book = testAudiobook().copy(chapters = chapters, duration = 180.0)
        assertNull(book.copy(resumePositionMs = null).resumeChapter())
        assertNull(book.copy(resumePositionMs = 0).resumeChapter())
        assertNull(book.copy(resumePositionMs = 75_000, fullyPlayed = true).resumeChapter())
    }

    @Test
    fun livePlaybackMarksTheCurrentChapterAndEarlierOnesPlayed() {
        val book = testAudiobook().copy(
            chapters = chapters,
            duration = 180.0,
            resumePositionMs = 75_000,
        )

        val playback = book.chapterPlayback(livePositionSec = 130.0, isLivePlayback = true)

        assertEquals(chapters[2], playback.currentChapter)
        assertNull(playback.resumeChapter)
        assertTrue(playback.isCurrent(chapters[2]))
        assertFalse(playback.isResume(chapters[2]))
        assertEquals(listOf(true, true, false), chapters.indices.map { playback.isPlayed(chapters, it) })
    }

    @Test
    fun storedResumeMarksTheResumeChapterAndEarlierOnesPlayed() {
        val book = testAudiobook().copy(
            chapters = chapters,
            duration = 180.0,
            resumePositionMs = 75_000,
        )

        val playback = book.chapterPlayback()

        assertEquals(chapters[1], playback.resumeChapter)
        assertNull(playback.currentChapter)
        assertTrue(playback.isResume(chapters[1]))
        assertEquals(listOf(true, false, false), chapters.indices.map { playback.isPlayed(chapters, it) })
    }

    @Test
    fun fullyPlayedBookMarksEveryChapterPlayed() {
        val book = testAudiobook().copy(
            chapters = chapters,
            duration = 180.0,
            fullyPlayed = true,
        )

        val playback = book.chapterPlayback()

        assertTrue(playback.fullyPlayed)
        assertNull(playback.boundaryChapter)
        assertEquals(listOf(true, true, true), chapters.indices.map { playback.isPlayed(chapters, it) })
    }

    private fun podcastEpisodeWithChapters(
        fullyPlayed: Boolean? = null,
        resumePositionMs: Long? = null,
    ) = testPodcastEpisode(fullyPlayed = fullyPlayed, resumePositionMs = resumePositionMs).copy(
        metadata = Metadata(
            explicit = false,
            images = emptyList(),
            releaseDate = null,
            chapters = chapters,
            lyrics = null,
            lrcLyrics = null,
        ),
        duration = 180.0,
    )

    @Test
    fun podcastEpisodeChaptersAreListedAndResolveTheStoredResumeChapter() {
        val episode = podcastEpisodeWithChapters(resumePositionMs = 75_000)

        assertEquals(chapters, episode.navigationChapters())
        assertEquals(chapters[1], episode.resumeChapter())
    }

    @Test
    fun podcastEpisodeLivePlaybackMarksCurrentAndPlayedChapters() {
        val episode = podcastEpisodeWithChapters(resumePositionMs = 75_000)

        val playback = episode.chapterPlayback(livePositionSec = 130.0, isLivePlayback = true)

        assertEquals(chapters[2], playback.currentChapter)
        assertTrue(playback.isCurrent(chapters[2]))
        assertEquals(listOf(true, true, false), chapters.indices.map { playback.isPlayed(chapters, it) })
    }

    @Test
    fun podcastEpisodeStoredProgressAndFullyPlayedStateMarkChapters() {
        val started = podcastEpisodeWithChapters(resumePositionMs = 75_000)
        val finished = podcastEpisodeWithChapters(fullyPlayed = true, resumePositionMs = 75_000)

        val stored = started.chapterPlayback()
        val done = finished.chapterPlayback()

        assertEquals(chapters[1], stored.resumeChapter)
        assertEquals(listOf(true, false, false), chapters.indices.map { stored.isPlayed(chapters, it) })
        assertTrue(done.fullyPlayed)
        assertEquals(listOf(true, true, true), chapters.indices.map { done.isPlayed(chapters, it) })
    }

    @Test
    fun currentQueueItemMatchesOnlyTheSelectedPlayersBook() {
        val book = testAudiobook().copy(itemId = "book", provider = "test")
        val other = book.copy(itemId = "other")
        val queue = with(PlayerDataFixtures) {
            listOf(book.toQueueTrack(id = "q")).toQueue()
        }
        val player = with(PlayerDataFixtures) { playerData(queue) }
        val endedPlayer = player.copy(
            queue = DataState.Data(queue.copy(info = queue.info.copy(ended = true))),
        )

        assertTrue(book.isCurrentQueueItem(player))
        assertFalse(other.isCurrentQueueItem(player))
        assertFalse(book.isCurrentQueueItem(null))
        assertFalse(book.isCurrentQueueItem(endedPlayer))
    }

    @Test
    fun currentQueueItemMatchesProviderCopyThroughUriOrLibraryMapping() {
        val mapping = ProviderMapping(
            itemId = "provider-book",
            providerDomain = "plex",
            providerInstance = "plex--1",
        )
        val libraryBook = testAudiobook().copy(
            itemId = "library-book",
            provider = "library",
            uri = "library://audiobook/library-book",
            providerMappings = listOf(mapping),
        )
        val providerBook = libraryBook.copy(
            itemId = "provider-book",
            provider = "plex",
            uri = "plex://audiobook/provider-book",
        )
        val sameUriBook = testAudiobook().copy(
            itemId = "other-provider-book",
            provider = "other",
            uri = libraryBook.uri,
        )
        val queue = with(PlayerDataFixtures) {
            listOf(libraryBook.toQueueTrack(id = "q")).toQueue()
        }
        val player = with(PlayerDataFixtures) { playerData(queue) }

        assertTrue(providerBook.isCurrentQueueItem(player))
        assertTrue(sameUriBook.isCurrentQueueItem(player))
    }
}
