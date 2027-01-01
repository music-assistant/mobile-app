package io.music_assistant.client.data.model.server

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class PlayerState {
    @SerialName("idle")
    IDLE,

    @SerialName("paused")
    PAUSED,

    @SerialName("playing")
    PLAYING,
}

/**
 * The point at which a player's sleep timer stops playback. A value that a newer server adds
 * decodes to null, through `coerceInputValues`.
 */
@Serializable
enum class SleepTimerMode {
    @SerialName("duration")
    DURATION,

    @SerialName("end_of_item")
    END_OF_ITEM,

    @SerialName("end_of_chapter")
    END_OF_CHAPTER,
}

object PlayerFeature {
    const val POWER = "power"
    const val VOLUME_SET = "volume_set"
    const val VOLUME_MUTE = "volume_mute"
    const val PAUSE = "pause"
    const val SET_MEMBERS = "set_members"
    const val MULTI_DEVICE_DSP = "multi_device_dsp"
    const val SEEK = "seek"
    const val NEXT_PREVIOUS = "next_previous"
    const val PLAY_ANNOUNCEMENT = "play_announcement"
    const val ENQUEUE = "enqueue"
    const val GAPLESS_PLAYBACK = "gapless_playback"
    const val GAPLESS_DIFFERENT_SAMPLERATE = "gapless_different_samplerate"
    const val SELECT_SOURCE = "select_source"
}

@Serializable
enum class EventType {
    @SerialName("player_added")
    PLAYER_ADDED,

    @SerialName("player_updated")
    PLAYER_UPDATED,

    @SerialName("player_removed")
    PLAYER_REMOVED,

    @SerialName("player_settings_updated")
    PLAYER_SETTINGS_UPDATED,

    // Redundant for state: the server also calls `update_state()` on every timer
    // change, so `PLAYER_UPDATED` carries `sleep_timer_expires_at`. Listed only so
    // the event decoder ignores it quietly instead of logging an unknown type.
    @SerialName("player_sleep_timer_updated")
    PLAYER_SLEEP_TIMER_UPDATED,

    @SerialName("queue_added")
    QUEUE_ADDED,

    @SerialName("queue_updated")
    QUEUE_UPDATED,

    @SerialName("queue_items_updated")
    QUEUE_ITEMS_UPDATED,

    @SerialName("queue_time_updated")
    QUEUE_TIME_UPDATED,

    // Declared by the models package, but no server version sends it: a change of the
    // queue settings comes in `QUEUE_UPDATED`.
    @SerialName("queue_settings_updated")
    QUEUE_SETTINGS_UPDATED,

    @SerialName("application_shutdown")
    SHUTDOWN,

    @SerialName("core_state_updated")
    CORE_STATE_UPDATED,

    @SerialName("media_item_added")
    MEDIA_ITEM_ADDED,

    @SerialName("media_item_updated")
    MEDIA_ITEM_UPDATED,

    @SerialName("media_item_deleted")
    MEDIA_ITEM_DELETED,

    @SerialName("media_item_played")
    MEDIA_ITEM_PLAYED,

    @SerialName("playlog_updated")
    PLAYLOG_UPDATED,

    @SerialName("favorite_updated")
    FAVORITE_UPDATED,

    @SerialName("bookmarks_updated")
    BOOKMARKS_UPDATED,

    @SerialName("providers_updated")
    PROVIDERS_UPDATED,

    @SerialName("community_catalog_updated")
    COMMUNITY_CATALOG_UPDATED,

    @SerialName("provider_event")
    PROVIDER_EVENT,

    @SerialName("player_config_updated")
    PLAYER_CONFIG_UPDATED,

    @SerialName("player_dsp_config_updated")
    PLAYER_DSP_CONFIG_UPDATED,

    @SerialName("player_dsp_applied")
    PLAYER_DSP_APPLIED,

    @SerialName("player_options_updated")
    PLAYER_OPTIONS_UPDATED,

    @SerialName("dsp_presets_updated")
    DSP_PRESETS_UPDATED,

    @SerialName("sync_tasks_updated")
    SYNC_TASKS_UPDATED,

    @SerialName("tasks_updated")
    TASKS_UPDATED,

    @SerialName("music_sync_completed")
    MUSIC_SYNC_COMPLETED,

    @SerialName("room_correction_session_updated")
    ROOM_CORRECTION_SESSION_UPDATED,

    @SerialName("room_correction_profiles_updated")
    ROOM_CORRECTION_PROFILES_UPDATED,

    @SerialName("room_correction_setting_updated")
    ROOM_CORRECTION_SETTING_UPDATED,

    @SerialName("auth_session")
    AUTH_SESSION,

    @SerialName("connected")
    CONNECTED,

    @SerialName("disconnected")
    DISCONNECTED,

    @SerialName("*")
    ALL,
}
