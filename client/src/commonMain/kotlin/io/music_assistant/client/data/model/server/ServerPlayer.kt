package io.music_assistant.client.data.model.server

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Server-side player payload.
 *
 * This arrives from a server that evolves independently of the app: new player
 * types, new volume-control identifiers, new providers can all appear without a
 * client update. Non-essential fields carry safe defaults so a single
 * missing-or-renamed field doesn't take down deserialization of the whole
 * `ServerPlayer` (and by extension, whatever event or RPC carries it). Combined
 * with `coerceInputValues = true` in [myJson], unknown enum variants degrade to
 * `null` rather than aborting the decoding.
 *
 * `playerId` is the one field kept required — without it there's no identity
 * and nothing useful we can do with the payload.
 */
@Serializable
data class ServerPlayer(
    @SerialName("player_id") val playerId: String,
    @SerialName("provider") val provider: String = "",
    @SerialName("type") val type: String? = null,
    // @SerialName("name") val name: String,
    @SerialName("available") val available: Boolean = false,
    /**
     * True while the player waits for an interactive setup step (pairing, password).
     * The server serializes such a player with `available = false` too, so this is the
     * only way to tell "asleep" from "not set up yet".
     */
    @SerialName("needs_setup") val needsSetup: Boolean? = null,
    // @SerialName("device_info") val deviceInfo: DeviceInfo,
    @SerialName("supported_features") val supportedFeatures: List<String> = emptyList(),
    @SerialName("can_group_with") val canGroupWith: List<String>? = null,
    @SerialName("enabled") val enabled: Boolean = true,
    // @SerialName("elapsed_time") val elapsedTime: Double? = null,
    // @SerialName("elapsed_time_last_updated") val elapsedTimeLastUpdated: Double? = null,
    @SerialName("current_media") val currentMedia: ServerPlayerMedia? = null,
    @SerialName("state") val state: PlayerState? = null,
    // @SerialName("powered") val powered: Boolean? = null,
    @SerialName("volume_level") val volumeLevel: Float? = null,
    @SerialName("volume_muted") val volumeMuted: Boolean? = null,
    @SerialName("group_members") val groupMembers: Set<String>? = null,
    @SerialName("static_group_members") val staticGroupMembers: Set<String>? = null,
    @SerialName("active_source") val activeSource: String? = null,
    @SerialName("source_list") val sourceList: List<ServerPlayerSource> = emptyList(),
    @SerialName("active_group") val activeGroup: String? = null,
    @SerialName("synced_to") val syncedTo: String? = null,
    @SerialName("group_volume") val groupVolume: Float? = null,
    @SerialName("group_volume_muted") val groupVolumeMuted: Boolean? = null,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("hidden") val hidden: Boolean? = null,
    @SerialName("hide_in_ui") val hideInUi: Boolean? = null,
    // Nullable: distinguishes "server didn't send one" from a real value, and tolerates a
    // missing key or explicit null without failing the whole player's deserialization.
    @SerialName("icon") val icon: String? = null,
    @SerialName("power_control") val powerControl: String? = null,
    @SerialName("powered") val powered: Boolean? = null,
    @SerialName("volume_control") val volumeControl: String = "",
    @SerialName("mute_control") val muteControl: String? = null,
    // @SerialName("enabled_by_default") val enabledByDefault: Boolean? = null,
    // @SerialName("needs_poll") val needsPoll: Boolean? = null,
    // @SerialName("poll_interval") val pollInterval: Int? = null,
    // @SerialName("extra_data") val extraData: Map<String, String>? = null,
    @SerialName("announcement_in_progress") val announcementInProgress: Boolean? = null,
    /** Unix (UTC) timestamp in seconds at which the sleep timer stops playback. */
    @SerialName("sleep_timer_expires_at") val sleepTimerExpiresAt: Double? = null,
    /** The point at which the sleep timer stops playback, null without a timer (schema 105). */
    @SerialName("sleep_timer_mode") val sleepTimerMode: SleepTimerMode? = null,
    /** The ids the player had before a merge, which a user `player_filter` can still name (server 2.11). */
    @SerialName("legacy_ids") val legacyIds: Set<String> = emptySet(),
    /** The protocols that can play on this player, its own one included. */
    @SerialName("output_protocols") val outputProtocols: List<ServerOutputProtocol> = emptyList(),
)

@Serializable
data class ServerOutputProtocol(
    @SerialName("protocol_domain") val domain: String? = null,
    @SerialName("available") val available: Boolean = true,
)

// @Serializable
// data class DeviceInfo(
//    @SerialName("model") val model: String,
//    @SerialName("manufacturer") val manufacturer: String,
//    @SerialName("software_version") val softwareVersion: String? = null,
//    @SerialName("model_id") val modelId: String? = null,
//    @SerialName("manufacturer_id") val manufacturerId: String? = null,
//    @SerialName("ip_address") val ipAddress: String? = null,
//    @SerialName("mac_address") val macAddress: String? = null,
//    @SerialName("address") val address: String? = null,
// )

@Serializable
data class ServerPlayerMedia(
    @SerialName("uri") val uri: String? = null,
    @SerialName("media_type") val mediaType: String,
    @SerialName("title") val title: String? = null,
    @SerialName("artist") val artist: String? = null,
    @SerialName("album") val album: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("duration") val duration: Double? = null,
    @SerialName("elapsed_time") val elapsedTime: Double? = null,
    @SerialName("elapsed_time_last_updated") val elapsedTimeLastUpdated: Double? = null,
    @SerialName("source_id") val sourceId: String? = null,
    @SerialName("queue_item_id") val queueItemId: String? = null,
    // @SerialName("palette") val palette: MediaItemPalette? = null,
//    @SerialName("custom_data") val customData: JsonObject? = null,
)

/**
 * An entry of the source list of a player: its queue, a live input, or an input of the device.
 * [id] is nullable because the 2.10 Bluesound provider sends a null id for an unknown input;
 * a required field would fail the decode of every player in `players/all` (#1478).
 */
@Serializable
data class ServerPlayerSource(
    @SerialName("id") val id: String? = null,
    @SerialName("name") val name: String = "",
    @SerialName("passive") val passive: Boolean = false,
    @SerialName("can_play_pause") val canPlayPause: Boolean = false,
    @SerialName("can_seek") val canSeek: Boolean = false,
    @SerialName("can_next_previous") val canNextPrevious: Boolean = false,
)
