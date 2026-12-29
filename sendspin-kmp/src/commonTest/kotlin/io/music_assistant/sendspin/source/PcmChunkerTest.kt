package io.music_assistant.sendspin.source

import io.music_assistant.sendspin.api.CaptureFormat
import io.music_assistant.sendspin.api.CapturedAudio
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class PcmChunkerTest {
    private val format = CaptureFormat(sampleRate = 48_000, channels = 2, bitDepth = 24)

    private fun block(atMicros: Long, frames: Int = 512) =
        CapturedAudio(ByteArray(frames * format.bytesPerFrame), atMicros)

    /** An input that pauses, as the system audio of iOS does, resumes with a jump of the capture time. */
    @Test
    fun audioAfterAPauseKeepsItsOwnCaptureTime() {
        val chunker = PcmChunker(format)
        chunker.chunk(block(0))
        val resumed = 8_000_000L
        val times = (0 until 40).flatMap { chunker.chunk(block(resumed + it * 512L * 1_000_000 / 48_000)) }
            .map { it.captureTimeMicros }
        assertEquals(40 * 512 / 960, times.size, "every full chunk of 20 ms after the pause")
        assertEquals(resumed, times.first(), "the audio from before the pause is dropped")
        assertTrue(times.all { it >= resumed }, "$times")
    }

    @Test
    fun aContinuousInputGivesContinuousTimes() {
        val chunker = PcmChunker(format)
        val times = (0 until 200).flatMap { chunker.chunk(block(it * 512L * 1_000_000 / 48_000)) }
            .map { it.captureTimeMicros }
        assertEquals(200 * 512 / 960, times.size, "every full chunk of 20 ms")
        assertTrue(times.zipWithNext().all { (a, b) -> abs(b - a - 20_000) <= 50 }, "$times")
    }
}
