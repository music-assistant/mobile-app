package io.music_assistant.client.data.roomcorrection

import kotlinx.coroutines.flow.Flow

/** The platform microphone with all voice processing off, for room measurements. */
internal interface MeasurementMicrophone {
    /** The capture protocol's `platform` value. */
    val platform: String

    /** The device model the capture protocol's hello names. */
    val model: String

    /**
     * Records mono float PCM at [MEASUREMENT_SAMPLE_RATE] from a microphone connected to the phone when [external], and
     * throws [MicrophoneFailure] if its input is lost or changes.
     */
    fun record(external: Boolean): Flow<MeasurementCapture>
}

/** The input a recording runs on, [builtIn] for the phone's own microphone. */
internal data class CaptureInput(val name: String, val builtIn: Boolean)

internal sealed interface MeasurementCapture {
    /** [input] is null where the platform does not tell it, or not yet, which [InputKnown] follows up. */
    class Started(val input: CaptureInput?) : MeasurementCapture

    /** The platform told the [input] of the recording only after it started. */
    class InputKnown(val input: CaptureInput) : MeasurementCapture

    /** [timestamp] is when the first sample was recorded in seconds on the recorder's clock, or NaN if unknown. */
    class Samples(val samples: FloatArray, val timestamp: Double) : MeasurementCapture
}

internal const val MEASUREMENT_SAMPLE_RATE = 48_000

/** A call, Siri or another app took the microphone, or the system silenced it. */
internal const val MIC_INTERRUPTED_FAILURE = "mic_interrupted"

/** The microphone's input changed, for example because a headset connected. */
internal const val MIC_ROUTE_CHANGED_FAILURE = "mic_route_changed"

/** The phone's own microphone records where only a connected one may. */
internal const val BUILT_IN_MIC_FAILURE = "built_in_mic"

internal class MicrophoneFailure(val code: String) : Exception(code)
