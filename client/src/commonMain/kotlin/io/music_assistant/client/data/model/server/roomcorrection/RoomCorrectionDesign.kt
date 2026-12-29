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

/** The sound and the design options, by option name, a correction is designed for. */
@Serializable
data class Design(
    @SerialName("sound") val sound: Sound = Sound(),
    @SerialName("options") val options: Map<String, Boolean> = emptyMap(),
)

const val SOUND_NEUTRAL = "neutral"
const val SOUND_WARM = "warm"
const val SOUND_BRIGHT = "bright"
const val SOUND_REFERENCE = "reference"
const val SOUND_STEP_DB = 1.5
const val SOUND_MAX_DB = 15.0

const val OPTION_FULL_RANGE = "full_range"
const val OPTION_STRONG_CORRECTION = "strong_correction"
const val OPTION_RINGING_CORRECTION = "ringing_correction"
const val OPTION_DIP_LIFT = "dip_lift"
const val OPTION_PAIR_CANCEL = "pair_cancel"
const val OPTION_RESPECT_SPEAKER_BASS = "respect_speaker_bass"
const val OPTION_IGNORE_MIC_LIMITS = "ignore_mic_limits"
const val OPTION_VIRTUAL_BASS = "virtual_bass"
