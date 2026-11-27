package io.music_assistant.client.data.roomcorrection

import kotlinx.coroutines.flow.Flow

/** The platform microphone with all voice processing off, for room measurements. */
internal interface MeasurementMicrophone {
    /** The capture protocol's `platform` value. */
    val platform: String

    /** The device model the capture protocol's hello names. */
    val model: String

    /** Records mono float PCM at [MEASUREMENT_SAMPLE_RATE] and throws [MicrophoneFailure] if its input is lost or changes. */
    fun record(): Flow<MeasurementCapture>
}

internal sealed interface MeasurementCapture {
    data object Started : MeasurementCapture

    /** [timestamp] is when the first sample was recorded in seconds on the recorder's clock, or NaN if unknown. */
    class Samples(val samples: FloatArray, val timestamp: Double) : MeasurementCapture
}

internal const val MEASUREMENT_SAMPLE_RATE = 48_000

/** A call, Siri or another app took the microphone, or the system silenced it. */
internal const val MIC_INTERRUPTED_FAILURE = "mic_interrupted"

/** The microphone's input changed, for example because a headset connected. */
internal const val MIC_ROUTE_CHANGED_FAILURE = "mic_route_changed"

internal class MicrophoneFailure(val code: String) : Exception(code)
