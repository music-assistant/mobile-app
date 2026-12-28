package io.music_assistant.sendspin.android

import android.content.Context
import android.os.SystemClock
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

/** The mixer needs time to fade a paused track before the flush that follows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioTrackSinkFadeTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val handle: SinkHandle = AudioTrackSink(context, ElapsedRealtimeClock)
        .open(SinkFormat(sampleRate = 48_000, channels = 2, bitDepth = 16))

    /** Robolectric moves its clock only on a sleep. */
    private fun waitOf(block: () -> Unit): Long {
        val before = SystemClock.uptimeMillis()
        block()
        return SystemClock.uptimeMillis() - before
    }

    @Test
    fun aPauseWaitsForTheFadeOnlyWhileTheTrackHasAudio() {
        assertEquals(0, waitOf { handle.pause() }, "nothing to fade")
        handle.resume()

        handle.write(ByteArray(1_920), 0, 1_920)
        assertEquals(50, waitOf { handle.pause() })

        handle.flush()
        assertEquals(0, waitOf { handle.pause() }, "the flush dropped the audio")
    }

    @Test
    fun aCloseDoesNotWait() {
        handle.write(ByteArray(1_920), 0, 1_920)
        assertEquals(0, waitOf { handle.close() }, "a format switch must not get a longer gap")
    }
}
