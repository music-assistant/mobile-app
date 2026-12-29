package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.ui.utils.formatDecimal
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

internal fun formatFrequency(hz: Double): String =
    if (hz < HZ_PER_KHZ) "${hz.toInt()} Hz" else "${formatDecimal(hz / HZ_PER_KHZ, 1)} kHz"

// The range ends are points of the analysis grid, such as 299.25 Hz.
internal fun roundToTwoDigits(hz: Double): Double {
    val scale = 10.0.pow(floor(log10(hz)) - 1)
    return (hz / scale).roundToInt() * scale
}

private const val HZ_PER_KHZ = 1000.0
