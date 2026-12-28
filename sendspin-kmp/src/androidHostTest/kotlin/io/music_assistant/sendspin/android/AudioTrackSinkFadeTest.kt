package io.music_assistant.sendspin.android

import android.content.Context
import android.media.AudioManager
import android.os.Looper
import android.os.SystemClock
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAudioTrack
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** A track that still plays audio fades out before it stops, and a resume gets the gain back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [AudioTrackSinkFadeTest.RecordingTrack::class])
class AudioTrackSinkFadeTest {
    /** Records the calls. The head stands still, so all written audio is still queued. */
    @Implements(android.media.AudioTrack::class)
    class RecordingTrack : ShadowAudioTrack() {
        @Implementation
        fun setVolume(gain: Float): Int {
            calls += "volume $gain"
            return 0
        }

        @Implementation
        fun pause() {
            calls += "pause"
        }

        @Implementation
        fun getPlayState(): Int = android.media.AudioTrack.PLAYSTATE_PLAYING

        @Implementation
        public override fun getPlaybackHeadPosition(): Int = 0
    }

    private val context: Context = RuntimeEnvironment.getApplication()
    private val audioManager = shadowOf(context.getSystemService(AudioManager::class.java))

    @BeforeTest
    fun clearCalls() = calls.clear()

    private fun open(): SinkHandle = AudioTrackSink(context, ElapsedRealtimeClock)
        .open(SinkFormat(sampleRate = 48_000, channels = 2, bitDepth = 16))
        .also { shadowOf(Looper.getMainLooper()).idle() }

    private fun SinkHandle.play() = write(ByteArray(1_920), 0, 1_920)

    @Test
    fun aPauseWithQueuedAudioFadesOutAndAResumeRestoresTheGain() {
        val handle = open()
        handle.play()
        val before = SystemClock.uptimeMillis()

        handle.pause()
        assertEquals(listOf("volume 0.0", "pause"), calls)
        assertEquals(50, SystemClock.uptimeMillis() - before, "the mixer gets time to ramp")

        handle.flush()
        handle.resume()
        assertEquals("volume 1.0", calls.last())
    }

    @Test
    fun aPauseWithNothingQueuedDoesNotWait() {
        open().pause()
        assertEquals(listOf("pause"), calls)
    }

    @Test
    fun aResumeKeepsTheDuckedGain() {
        val handle = open()
        assertNotNull(audioManager.lastAudioFocusRequest).listener
            .onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        handle.play()

        handle.pause()
        handle.resume()
        assertEquals(listOf("volume 0.2", "volume 0.0", "pause", "volume 0.2"), calls)
    }

    private companion object {
        val calls = mutableListOf<String>()
    }
}
