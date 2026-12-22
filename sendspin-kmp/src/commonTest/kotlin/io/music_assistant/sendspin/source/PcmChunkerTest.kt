package io.music_assistant.sendspin.source

import io.music_assistant.sendspin.api.CaptureFormat
import io.music_assistant.sendspin.api.CapturedAudio
import kotlin.math.abs
import kotlin.test.Test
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
        val stale = (0 until 40).flatMap { chunker.chunk(block(resumed + it * 512L * 1_000_000 / 48_000)) }
            .count { it.captureTimeMicros < resumed }
        assertTrue(stale == 0, "$stale chunks of 20 ms carry a time from before the pause")
    }

    @Test
    fun aContinuousInputGivesContinuousTimes() {
        val chunker = PcmChunker(format)
        val times = (0 until 200).flatMap { chunker.chunk(block(it * 512L * 1_000_000 / 48_000)) }
            .map { it.captureTimeMicros }
        assertTrue(times.zipWithNext().all { (a, b) -> abs(b - a - 20_000) <= 50 }, "$times")
    }
}
