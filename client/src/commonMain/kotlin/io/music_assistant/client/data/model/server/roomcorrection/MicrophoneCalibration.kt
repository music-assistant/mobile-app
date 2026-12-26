package io.music_assistant.client.data.model.server.roomcorrection

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A calibration file of a measurement microphone, stored on the server. */
@Serializable
data class MicrophoneCalibration(
    @SerialName("calibration_id") val id: String,
    @SerialName("name") val name: String = "",
)
