package io.music_assistant.sendspin.audio

import io.music_assistant.sendspin.api.SinkFormat

/**
 * Ramps the first [FADE_MILLIS] of interleaved little-endian PCM up from silence.
 * Audio after a seek starts in the middle of a wave, and the step from silence to
 * that sample is an audible click. [start] arms the ramp; it runs across blocks,
 * and later audio passes through unchanged.
 */
internal class FadeIn(format: SinkFormat) {
    private val bytesPerFrame = format.bytesPerFrame
    private val bytesPerSample = format.bitDepth / BITS_PER_BYTE
    private val fadeFrames = format.sampleRate * FADE_MILLIS / MILLIS_PER_SECOND

    /** Frames of the ramp already played; [fadeFrames] when the ramp is over. */
    private var position = fadeFrames

    fun start() {
        position = 0
    }

    /** Scales [length] bytes of [pcm] from [offset] in place. */
    fun apply(pcm: ByteArray, offset: Int, length: Int) {
        val frames = minOf(length / bytesPerFrame, fadeFrames - position)
        for (frame in 0 until frames) {
            val from = offset + frame * bytesPerFrame
            for (at in from until from + bytesPerFrame step bytesPerSample) scale(pcm, at, position)
            position++
        }
    }

    private fun scale(pcm: ByteArray, at: Int, gain: Int) {
        val top = bytesPerSample - 1
        // The top byte is read signed, which sign-extends the sample.
        var sample = pcm[at + top].toLong() shl (top * BITS_PER_BYTE)
        for (i in 0 until top) sample = sample or ((pcm[at + i].toLong() and BYTE_MASK) shl (i * BITS_PER_BYTE))
        val scaled = sample * gain / fadeFrames
        for (i in 0 until bytesPerSample) pcm[at + i] = (scaled shr (i * BITS_PER_BYTE)).toByte()
    }

    private companion object {
        /** Long enough to hide the step, short enough to keep the attack of a word. */
        const val FADE_MILLIS = 10
        const val MILLIS_PER_SECOND = 1_000
        const val BITS_PER_BYTE = 8
        const val BYTE_MASK = 0xFFL
    }
}
