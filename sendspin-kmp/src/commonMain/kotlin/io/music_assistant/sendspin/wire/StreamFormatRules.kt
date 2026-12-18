package io.music_assistant.sendspin.wire

import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.FormatRejection
import kotlin.io.encoding.Base64

private val FLAC = AudioCodec.FLAC.name.lowercase()
private val BIT_DEPTH_CODECS = setOf(FLAC, AudioCodec.PCM.name.lowercase())
private val FLAC_MARKER = "fLaC".encodeToByteArray()
private const val BLOCK_HEADER_OFFSET = 4
private const val STREAMINFO_OFFSET = 8
private const val STREAMINFO_BYTES = 34
private const val FLAC_HEADER_BYTES = STREAMINFO_OFFSET + STREAMINFO_BYTES
private const val BLOCK_TYPE_MASK = 0x7F
private const val STREAMINFO_TYPE = 0

/**
 * Spec 1.0.0-rc3: why the client must close on this `stream/start`, else null. Its format must be
 * one of [listed], and a FLAC `codec_header` must be the `fLaC` marker and one STREAMINFO block
 * that agrees with the format. Formats match on codec, channels and sample rate, and on bit depth
 * for PCM and FLAC. A missing header is not checked.
 */
internal fun StreamStartPlayer.formatRejection(listed: List<WireAudioFormat>): FormatRejection? = when {
    listed.none(::matches) -> FormatRejection.NotListed
    codec == FLAC && codecHeader?.let(::flacHeaderAgrees) == false -> FormatRejection.InvalidCodecHeader
    else -> null
}

private fun StreamStartPlayer.matches(format: WireAudioFormat) =
    format.codec == codec &&
        format.channels == channels &&
        format.sampleRate == sampleRate &&
        (codec !in BIT_DEPTH_CODECS || format.bitDepth == bitDepth)

/** The last-metadata-block flag is ignored: the length already rules out a second block. */
private fun StreamStartPlayer.flacHeaderAgrees(encoded: String): Boolean =
    runCatching { Base64.decode(encoded) }.getOrNull()
        ?.let(StreamInfo::parse) == StreamInfo(sampleRate, channels, bitDepth)

private data class StreamInfo(val sampleRate: Int, val channels: Int, val bitDepth: Int) {
    companion object {
        /**
         * STREAMINFO after 10 bytes of block and frame sizes: 20 bits sample rate,
         * 3 bits channels minus 1, 5 bits bits-per-sample minus 1.
         */
        @Suppress("MagicNumber")
        fun parse(header: ByteArray): StreamInfo? {
            if (header.size != FLAC_HEADER_BYTES || !header.copyOf(FLAC_MARKER.size).contentEquals(FLAC_MARKER)) {
                return null
            }
            val u = { index: Int -> header[index].toInt() and 0xFF }
            val type = u(BLOCK_HEADER_OFFSET) and BLOCK_TYPE_MASK
            val length = (u(5) shl 16) or (u(6) shl 8) or u(7)
            if (type != STREAMINFO_TYPE || length != STREAMINFO_BYTES) return null
            val at = STREAMINFO_OFFSET + 10
            return StreamInfo(
                sampleRate = (u(at) shl 12) or (u(at + 1) shl 4) or (u(at + 2) shr 4),
                channels = ((u(at + 2) shr 1) and 0x07) + 1,
                bitDepth = (((u(at + 2) and 0x01) shl 4) or (u(at + 3) shr 4)) + 1,
            )
        }
    }
}
