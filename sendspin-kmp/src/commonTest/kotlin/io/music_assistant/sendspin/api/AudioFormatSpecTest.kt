package io.music_assistant.sendspin.api

import kotlin.test.Test
import kotlin.test.assertEquals

class AudioFormatSpecTest {
    private fun List<AudioFormatSpec>.labels() = map { "${it.codec.name.lowercase()}/${it.sampleRate}/${it.bitDepth}" }

    @Test
    fun losslessCodecListsTheCdRateAfter48kHzSoTheFirstFormatStays48kHz() {
        assertEquals(
            listOf("flac/48000/24", "flac/48000/16", "flac/44100/24", "flac/44100/16", "pcm/48000/16"),
            advertisedFormats(listOf(AudioCodec.FLAC), bitDepth = 24) { true }.labels(),
        )
    }

    @Test
    fun opusStaysAt48kHzOnly() {
        assertEquals(
            listOf("opus/48000/16", "pcm/48000/16"),
            advertisedFormats(listOf(AudioCodec.OPUS), bitDepth = 24) { true }.labels(),
        )
    }

    @Test
    fun preferredPcmKeepsBothRatesWithoutADuplicateGuaranteedFormat() {
        assertEquals(
            listOf("pcm/48000/16", "pcm/44100/16"),
            advertisedFormats(listOf(AudioCodec.PCM), bitDepth = 16) { true }.labels(),
        )
    }

    @Test
    fun bufferCapacityStaysSizedFor48kHz() {
        val formats = advertisedFormats(listOf(AudioCodec.FLAC), bitDepth = 16) { true }
        assertEquals(10 * 192_000, bufferCapacityBytes(formats, seconds = 10))
    }

    @Test
    fun highRatesFollowTheStandardRatesForLosslessCodecsOnly() {
        assertEquals(
            listOf(
                "flac/48000/16",
                "flac/44100/16",
                "flac/88200/16",
                "flac/96000/16",
                "flac/176400/16",
                "flac/192000/16",
                "opus/48000/16",
                "pcm/48000/16",
            ),
            advertisedFormats(
                listOf(AudioCodec.FLAC, AudioCodec.OPUS),
                bitDepth = 16,
                rates = SampleRateRange.HIGH,
            ) { true }.labels(),
        )
    }

    @Test
    fun bufferCapacityAndEstimateAreSizedForTheHighestHighRate() {
        val formats = advertisedFormats(listOf(AudioCodec.FLAC), bitDepth = 24, rates = SampleRateRange.HIGH) { true }
        assertEquals(10 * 1_152_000, bufferCapacityBytes(formats, seconds = 10))
        assertEquals(1_152_000, estimatedBytesPerSecond(AudioCodec.FLAC, 24, SampleRateRange.HIGH))
        assertEquals(16_000, estimatedBytesPerSecond(AudioCodec.OPUS, 16, SampleRateRange.HIGH))
    }
}
