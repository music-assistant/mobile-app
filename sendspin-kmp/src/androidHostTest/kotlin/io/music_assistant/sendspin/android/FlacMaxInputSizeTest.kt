package io.music_assistant.sendspin.android

import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.AudioFormatSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FlacMaxInputSizeTest {
    private fun format(sampleRate: Int, bitDepth: Int) = AudioFormatSpec(AudioCodec.FLAC, 2, sampleRate, bitDepth)

    /** `fLaC`, the block header and a STREAMINFO with [maxBlock] as its maximum block size. */
    private fun header(maxBlock: Int) = ByteArray(42).also {
        it[10] = (maxBlock shr 8).toByte()
        it[11] = maxBlock.toByte()
    }

    @Test
    fun aHighResolutionFrameFitsUncompressed() {
        assertTrue(flacMaxInputSize(format(96_000, 24), header(8_192)) > 8_192 * 2 * 3)
        assertTrue(flacMaxInputSize(format(176_400, 24), header(16_384)) > 16_384 * 2 * 3)
        assertTrue(flacMaxInputSize(format(192_000, 16), header(16_384)) > 16_384 * 2 * 2)
    }

    @Test
    fun theLargestBlockSizeIsReadUnsigned() {
        assertTrue(flacMaxInputSize(format(192_000, 24), header(0xFFFF)) > 0xFFFF * 2 * 3)
    }

    @Test
    fun aSmallBlockOrNoHeaderKeepsTheDefault() {
        assertEquals(32_768, flacMaxInputSize(format(48_000, 24), header(4_608)))
        assertEquals(32_768, flacMaxInputSize(format(48_000, 24), null))
        assertEquals(32_768, flacMaxInputSize(format(48_000, 24), ByteArray(11)))
    }
}
