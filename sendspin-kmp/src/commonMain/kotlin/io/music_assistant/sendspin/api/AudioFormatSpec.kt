// PCM bit-depth literals (16/24) and sample-rate bounds are audio-format standards;
// naming them `BIT_DEPTH_16` etc. doesn't add clarity over the literal.
@file:Suppress("MagicNumber")

package io.music_assistant.sendspin.api

public data class AudioFormatSpec(
    val codec: AudioCodec,
    val channels: Int,
    val sampleRate: Int,
    val bitDepth: Int,
) {
    init {
        require(channels in 1..32) { "Channels must be between 1 and 32" }
        require(sampleRate in 1..384_000) { "Sample rate must be between 1 and 384000 Hz" }
        require(bitDepth in setOf(16, 24)) { "Bit depth must be 16 or 24" }
    }
}

/** The default advertised rate, and the only one of Opus. */
internal const val ADVERTISED_SAMPLE_RATE = 48_000

/** The CD rate, advertised for the lossless codecs so a server can send 44.1 kHz audio without resampling it. */
internal const val CD_SAMPLE_RATE = 44_100
internal const val ADVERTISED_CHANNELS = 2

/** About 96 kbit/s (the libopus default for stereo) plus chunk headers. */
private const val OPUS_BYTES_PER_SECOND = 16_000

/**
 * The sample rates advertised for FLAC and PCM. Opus is always 48 kHz. 48 kHz stays first,
 * because a server that does not match the source rate sends the first format.
 */
public enum class SampleRateRange(internal val rates: List<Int>) {
    /** 48 and 44.1 kHz: every output plays them, and the Android mixer runs at one of them. */
    STANDARD(listOf(ADVERTISED_SAMPLE_RATE, CD_SAMPLE_RATE)),

    /**
     * Also 88.2 to 192 kHz, for an output that plays them without a resample (a USB DAC).
     * Up to four times the data of [STANDARD].
     */
    HIGH(listOf(ADVERTISED_SAMPLE_RATE, CD_SAMPLE_RATE, 88_200, 96_000, 176_400, 192_000)),
}

/**
 * Wire bytes per second of [codec] at [bitDepth] at the highest rate of [rates], as a
 * buffer bound: FLAC is counted as raw PCM, its worst case. Opus is always 16-bit.
 */
public fun estimatedBytesPerSecond(
    codec: AudioCodec,
    bitDepth: Int,
    rates: SampleRateRange = SampleRateRange.STANDARD,
): Int = bytesPerSecond(codec, rates.rates.max(), bitDepth)

private fun bytesPerSecond(codec: AudioCodec, sampleRate: Int, bitDepth: Int): Int = when (codec) {
    AudioCodec.OPUS -> OPUS_BYTES_PER_SECOND
    AudioCodec.FLAC, AudioCodec.PCM -> sampleRate * ADVERTISED_CHANNELS * bitDepth / 8
}

/**
 * `supported_formats` in preference order: each preferred codec at [bitDepth]
 * (24-bit then 16-bit for the lossless codecs) at each rate of [rates], then
 * 16-bit PCM at 48 kHz, the format every spec server must produce.
 */
internal fun advertisedFormats(
    codecs: List<AudioCodec>,
    bitDepth: Int,
    rates: SampleRateRange = SampleRateRange.STANDARD,
    supports: (AudioCodec) -> Boolean,
): List<AudioFormatSpec> {
    fun spec(codec: AudioCodec, rate: Int, depth: Int) = AudioFormatSpec(codec, ADVERTISED_CHANNELS, rate, depth)
    val preferred = codecs.filter(supports).flatMap { codec ->
        val lossless = codec != AudioCodec.OPUS
        val depths = if (lossless && bitDepth == 24) listOf(24, 16) else listOf(16)
        val codecRates = if (lossless) rates.rates else listOf(ADVERTISED_SAMPLE_RATE)
        codecRates.flatMap { rate -> depths.map { spec(codec, rate, it) } }
    }
    val guaranteed = spec(AudioCodec.PCM, ADVERTISED_SAMPLE_RATE, 16).takeIf { supports(AudioCodec.PCM) }
    return (preferred + listOfNotNull(guaranteed)).distinct()
}

/** `buffer_capacity`: [seconds] of the heaviest advertised format, so a fallback format still gets them. */
internal fun bufferCapacityBytes(formats: List<AudioFormatSpec>, seconds: Int): Int =
    seconds * (formats.maxOfOrNull { bytesPerSecond(it.codec, it.sampleRate, it.bitDepth) } ?: 0)
