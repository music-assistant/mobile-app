package io.music_assistant.client.data.announcement

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MicGainTest {
    private fun pcm(vararg samples: Int) = ByteArray(samples.size * 2).also { bytes ->
        samples.forEachIndexed { i, s ->
            bytes[2 * i] = s.toByte()
            bytes[2 * i + 1] = (s shr 8).toByte()
        }
    }

    private fun ByteArray.samples() = (0 until size / 2).map { i ->
        (this[2 * i].toInt() and 0xFF) or (this[2 * i + 1].toInt() shl 8)
    }

    @Test
    fun `zero gain returns the frame itself`() {
        val frame = pcm(1000, -1000)
        assertSame(frame, applyMicGain(frame, 0))
    }

    @Test
    fun `quiet speech below the knee gets the exact linear boost`() {
        // 20 dB is 10x; 1000 becomes 10000, still under the knee (about 26000).
        assertEquals(listOf(10_000, -10_000, 0), applyMicGain(pcm(1000, -1000, 0), 20).samples())
    }

    @Test
    fun `a loud sample bends below full scale instead of wrapping`() {
        val out = applyMicGain(pcm(30_000, -30_000), 24).samples()
        assertTrue(out[0] in 26_000..32_767, "positive peak ${out[0]}")
        assertTrue(out[1] in -32_767..-26_000, "negative peak ${out[1]}")
    }

    @Test
    fun `the limiter keeps the order of sample levels`() {
        val out = applyMicGain(pcm(2_000, 4_000, 8_000, 16_000, 32_767), 24).samples()
        // Deep in the curve the loudest samples meet at full scale, so the order is not strict.
        assertEquals(out.sorted(), out)
    }
}
