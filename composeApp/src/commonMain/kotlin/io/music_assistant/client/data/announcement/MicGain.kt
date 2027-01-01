package io.music_assistant.client.data.announcement

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.tanh

/**
 * Raises mono s16le [pcm] by [gainDb]. Phones record speech at very different levels, so the
 * user sets the boost once. Samples above the knee bend smoothly toward full scale instead of
 * clipping, so a high boost on a loud voice stays clean. 0 dB returns [pcm] itself.
 */
internal fun applyMicGain(pcm: ByteArray, gainDb: Int): ByteArray {
    if (gainDb == 0) return pcm
    val gain = 10.0.pow(gainDb / DB_PER_DECADE)
    val out = ByteArray(pcm.size)
    for (i in 0 until pcm.size / 2) {
        val lo = 2 * i
        val sample = (pcm[lo].toInt() and BYTE_MASK) or (pcm[lo + 1].toInt() shl Byte.SIZE_BITS)
        val boosted = (softLimit(sample * gain / FULL_SCALE) * FULL_SCALE).roundToInt()
        out[lo] = boosted.toByte()
        out[lo + 1] = (boosted shr Byte.SIZE_BITS).toByte()
    }
    return out
}

/** Linear up to [KNEE], then a tanh curve that approaches but never reaches full scale. */
private fun softLimit(x: Double): Double = when {
    abs(x) <= KNEE -> x
    else -> sign(x) * (KNEE + (1 - KNEE) * tanh((abs(x) - KNEE) / (1 - KNEE)))
}

private const val DB_PER_DECADE = 20.0
private const val FULL_SCALE = 32_767.0
private const val BYTE_MASK = 0xFF

/** About −2 dBFS: speech peaks below it pass untouched. */
private const val KNEE = 0.8
