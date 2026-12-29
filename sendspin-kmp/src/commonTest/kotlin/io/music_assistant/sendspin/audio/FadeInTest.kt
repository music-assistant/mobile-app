package io.music_assistant.sendspin.audio

import io.music_assistant.sendspin.api.SinkFormat
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class FadeInTest {
    /** 1 kHz mono: the 10 ms ramp is 10 frames. */
    private fun format(bitDepth: Int) = SinkFormat(sampleRate = 1_000, channels = 1, bitDepth = bitDepth)

    private fun pcm(bytesPerSample: Int, vararg samples: Int) =
        ByteArray(samples.size * bytesPerSample) {
            (samples[it / bytesPerSample] shr (it % bytesPerSample * 8)).toByte()
        }

    @Test
    fun rampsAcrossBlocksAndThenPassesThrough() {
        val fade = FadeIn(format(16)).apply { start() }
        val a = pcm(2, *IntArray(6) { -1_000 }).also { fade.apply(it, 0, it.size) }
        val b = pcm(2, *IntArray(6) { -1_000 }).also { fade.apply(it, 0, it.size) }
        assertContentEquals(pcm(2, 0, -100, -200, -300, -400, -500), a)
        assertContentEquals(pcm(2, -600, -700, -800, -900, -1_000, -1_000), b)
    }

    @Test
    fun scales24BitFullScaleWithoutOverflow() {
        val block = pcm(3, -8_388_608, -8_388_608, 8_388_607)
        FadeIn(format(24)).apply { start() }.apply(block, 0, block.size)
        assertContentEquals(pcm(3, 0, -838_860, 1_677_721), block)
    }

    @Test
    fun touchesOnlyTheGivenRange() {
        val block = pcm(2, 500, 500, 500)
        FadeIn(format(16)).apply { start() }.apply(block, 2, 2)
        assertContentEquals(pcm(2, 500, 0, 500), block)
    }

    @Test
    fun doesNothingUntilStarted() {
        val block = pcm(2, 500)
        FadeIn(format(16)).apply(block, 0, block.size)
        assertEquals(500, block[0].toInt() and 0xFF or (block[1].toInt() shl 8))
    }
}
