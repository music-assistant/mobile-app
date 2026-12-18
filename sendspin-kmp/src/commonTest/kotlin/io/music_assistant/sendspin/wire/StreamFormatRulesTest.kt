package io.music_assistant.sendspin.wire

import io.music_assistant.sendspin.api.FormatRejection
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StreamFormatRulesTest {
    private val listed = listOf(
        WireAudioFormat("flac", 2, 48_000, 24),
        WireAudioFormat("pcm", 2, 44_100, 16),
        WireAudioFormat("opus", 2, 48_000, 16),
    )

    @Test
    fun aListedFormatPasses() {
        assertNull(start("pcm", 44_100, 2, 16).formatRejection(listed))
        assertNull(start("flac", 48_000, 2, 24, flacHeader(48_000, 2, 24)).formatRejection(listed))
    }

    @Test
    fun opusMatchesWithoutTheBitDepth() {
        assertNull(start("opus", 48_000, 2, 24).formatRejection(listed))
    }

    @Test
    fun anUnlistedRateChannelCountOrBitDepthIsRejected() {
        assertEquals(FormatRejection.NotListed, start("pcm", 48_000, 2, 16).formatRejection(listed))
        assertEquals(FormatRejection.NotListed, start("pcm", 44_100, 1, 16).formatRejection(listed))
        assertEquals(FormatRejection.NotListed, start("pcm", 44_100, 2, 24).formatRejection(listed))
        assertEquals(FormatRejection.NotListed, start("pcm", 0, 2, 16).formatRejection(listed))
    }

    @Test
    fun aMissingFlacHeaderIsNotChecked() {
        assertNull(start("flac", 48_000, 2, 24).formatRejection(listed))
    }

    @Test
    fun theLastMetadataBlockFlagIsIgnored() {
        assertNull(start("flac", 48_000, 2, 24, flacHeader(48_000, 2, 24, last = false)).formatRejection(listed))
    }

    @Test
    fun aFlacHeaderThatDisagreesWithTheFormatIsRejected() {
        assertEquals(FormatRejection.InvalidCodecHeader, stereo48k24(flacHeader(44_100, 2, 24)))
        assertEquals(FormatRejection.InvalidCodecHeader, stereo48k24(flacHeader(48_000, 1, 24)))
        assertEquals(FormatRejection.InvalidCodecHeader, stereo48k24(flacHeader(48_000, 2, 20)))
    }

    @Test
    fun aFlacHeaderOfAnotherShapeIsRejected() {
        val header = Base64.decode(flacHeader(48_000, 2, 24))
        val withComment = Base64.encode(header + byteArrayOf(0x84.toByte(), 0, 0, 0))
        assertEquals(FormatRejection.InvalidCodecHeader, stereo48k24(withComment))
        val noMarker = Base64.encode(header.copyOfRange(4, 42))
        assertEquals(FormatRejection.InvalidCodecHeader, stereo48k24(noMarker))
        assertEquals(FormatRejection.InvalidCodecHeader, stereo48k24("not base64!"))
    }

    /** A FLAC stream/start of a listed format, with [header]. */
    private fun stereo48k24(header: String) = start("flac", 48_000, 2, 24, header).formatRejection(listed)

    private fun start(codec: String, rate: Int, channels: Int, bitDepth: Int, header: String? = null) =
        StreamStartPlayer(codec, rate, channels, bitDepth, header)

    /** `fLaC`, a STREAMINFO block header, and STREAMINFO with only rate, channels and depth set. */
    private fun flacHeader(rate: Int, channels: Int, bitDepth: Int, last: Boolean = true): String {
        val blockHeader = byteArrayOf(if (last) 0x80.toByte() else 0, 0, 0, 34)
        val packed = (rate shl 12) or ((channels - 1) shl 9) or ((bitDepth - 1) shl 4)
        val info = ByteArray(34).also { bytes ->
            (0..3).forEach { bytes[10 + it] = (packed ushr (24 - 8 * it)).toByte() }
        }
        return Base64.encode("fLaC".encodeToByteArray() + blockHeader + info)
    }
}
