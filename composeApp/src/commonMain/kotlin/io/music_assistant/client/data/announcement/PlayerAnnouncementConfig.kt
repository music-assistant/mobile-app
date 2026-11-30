package io.music_assistant.client.data.announcement

import io.music_assistant.client.data.model.server.SERVER_2_11_SCHEMA
import io.music_assistant.client.data.model.server.ServerPlayerConfig
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.roundToInt

/**
 * The announcement settings of one player that the dialog follows. The server clamps a custom
 * volume into the player's announcement minimum and maximum. Before server 2.11 it also ignores a
 * custom volume when the volume strategy is "none"; from 2.11 an explicit volume applies under
 * "none" too. A player that cannot set an announcement volume (one that announces through
 * Home Assistant) gets the volume entries hidden. So [volumeRange] is what the player really
 * plays, and [volumeAdjustable] is false when a custom volume has no effect.
 */
data class PlayerAnnouncementConfig(
    val chime: Boolean? = null,
    val volumeRange: IntRange = FULL_VOLUME,
    val volumeAdjustable: Boolean = true,
) {
    companion object {
        val FULL_VOLUME = 0..100
    }
}

internal fun ServerPlayerConfig.toAnnouncementConfig(schemaVersion: Int?): PlayerAnnouncementConfig {
    fun level(key: String) = values[key]?.effective?.doubleOrNull?.roundToInt()
        ?.coerceIn(PlayerAnnouncementConfig.FULL_VOLUME)
    val strategy = values["announce_volume_strategy"]
    val max = level("announce_volume_max") ?: PlayerAnnouncementConfig.FULL_VOLUME.last
    // The server applies the minimum first and the maximum last, so the maximum wins a conflict.
    val min = (level("announce_volume_min") ?: PlayerAnnouncementConfig.FULL_VOLUME.first).coerceAtMost(max)
    val ignoredUnderNone = strategy?.stringValue == "none" && (schemaVersion ?: 0) < SERVER_2_11_SCHEMA
    return PlayerAnnouncementConfig(
        chime = values["tts_pre_announce"]?.booleanValue,
        volumeRange = min..max,
        volumeAdjustable = strategy?.hidden != true && !ignoredUnderNone && min < max,
    )
}
