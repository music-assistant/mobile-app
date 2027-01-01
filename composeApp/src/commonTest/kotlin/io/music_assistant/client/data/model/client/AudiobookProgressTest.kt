package io.music_assistant.client.data.model.client

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AudiobookProgressTest {
    private val book = AppMediaItemFixtures.audiobook().copy(duration = 3600.0)

    @Test
    fun aStartedBookHasTheTimeLeftAfterItsResumePosition() {
        assertEquals(AudiobookProgress.Left(2700.0), book.copy(resumePositionMs = 900_000).listeningProgress())
    }

    @Test
    fun aFullyPlayedBookIsFinished() {
        assertEquals(
            AudiobookProgress.Finished,
            book.copy(fullyPlayed = true, resumePositionMs = 900_000).listeningProgress(),
        )
    }

    @Test
    fun aBookBeforeTheFirstListenHasNoProgress() {
        assertNull(book.copy(resumePositionMs = 0).listeningProgress())
        assertNull(book.listeningProgress())
    }

    @Test
    fun aBookWithoutADurationHasNoTimeLeft() {
        assertNull(book.copy(duration = null, resumePositionMs = 900_000).listeningProgress())
    }

    @Test
    fun aResumePositionPastTheEndLeavesNoTime() {
        assertEquals(AudiobookProgress.Left(0.0), book.copy(resumePositionMs = 4_000_000).listeningProgress())
    }
}
