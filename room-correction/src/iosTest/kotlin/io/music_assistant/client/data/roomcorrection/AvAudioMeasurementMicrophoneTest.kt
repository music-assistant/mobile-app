package io.music_assistant.client.data.roomcorrection

import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionMixWithOthers
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVAudioSessionModeDefault
import platform.AVFAudio.AVAudioSessionModeMeasurement
import platform.AVFAudio.preferredSampleRate
import platform.AVFAudio.setPreferredSampleRate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalForeignApi::class)
class AvAudioMeasurementMicrophoneTest {
    private val session = AVAudioSession.sharedInstance()

    private fun set(category: String?, mode: String?, options: ULong, rate: Double) {
        assertTrue(session.setCategory(category, mode, options, null))
        assertTrue(session.setPreferredSampleRate(rate, null))
    }

    /** What the microphone sets for a recording. */
    private fun record() = set(AVAudioSessionCategoryPlayAndRecord, AVAudioSessionModeMeasurement, 0u, 48_000.0)

    @Test
    fun theSessionIsPutBackAfterARecording() {
        set(AVAudioSessionCategoryPlayback, AVAudioSessionModeDefault, AVAudioSessionCategoryOptionMixWithOthers, 44_100.0)
        val restore = AvAudioMeasurementMicrophone().saveSession(session)
        record()

        restore()

        assertEquals(AVAudioSessionCategoryPlayback, session.category)
        assertEquals(AVAudioSessionCategoryOptionMixWithOthers, session.categoryOptions)
        assertEquals(44_100.0, session.preferredSampleRate)
    }

    @Test
    fun playbackThatTookTheSessionDuringARecordingKeepsIt() {
        set(AVAudioSessionCategoryPlayback, AVAudioSessionModeDefault, AVAudioSessionCategoryOptionMixWithOthers, 44_100.0)
        val restore = AvAudioMeasurementMicrophone().saveSession(session)
        record()
        set(AVAudioSessionCategoryPlayback, AVAudioSessionModeDefault, 0u, 96_000.0)

        restore()

        assertEquals(0uL, session.categoryOptions)
        assertEquals(96_000.0, session.preferredSampleRate)
    }
}
