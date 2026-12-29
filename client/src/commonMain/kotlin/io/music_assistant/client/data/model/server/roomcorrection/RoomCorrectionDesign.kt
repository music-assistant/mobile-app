package io.music_assistant.client.data.model.server.roomcorrection

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The sound a correction is designed for. The shelves move in [SOUND_STEP_DB] steps. */
@Serializable
data class Sound(
    @SerialName("preset") val preset: String = SOUND_NEUTRAL,
    @SerialName("bass_db") val bassDb: Double = 0.0,
    @SerialName("treble_db") val trebleDb: Double = 0.0,
)

@Serializable
data class Design(@SerialName("sound") val sound: Sound = Sound())

const val SOUND_NEUTRAL = "neutral"
const val SOUND_WARM = "warm"
const val SOUND_BRIGHT = "bright"
const val SOUND_REFERENCE = "reference"
const val SOUND_STEP_DB = 1.5
const val SOUND_MAX_DB = 15.0
