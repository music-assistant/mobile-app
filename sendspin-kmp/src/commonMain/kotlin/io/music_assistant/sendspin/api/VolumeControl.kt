package io.music_assistant.sendspin.api

import kotlinx.coroutines.flow.Flow

/**
 * The output level of the device, for the `volume` and `mute` player commands. Offer it in
 * [LocalPlayerConfig.volume]. Without it, the player accepts no player command, and the level
 * stays with the device.
 *
 * The player calls [setVolume] and [setMuted] from the session, so they must not block. It
 * reports every level that [levels] emits in `client/state`, also a change made on the device.
 */
public interface VolumeControl {
    /**
     * Cold: a collection emits the current level at once, and then each change. The player
     * collects it for the life of a connection, and cancelling the collection frees any
     * platform listener.
     */
    public fun levels(): Flow<VolumeLevel>

    /** [volume] is 0 to 100, as perceived loudness. A volume change must not clear the mute. */
    public fun setVolume(volume: Int)

    public fun setMuted(muted: Boolean)
}

/** [volume] is 0 to 100. [muted] is independent of it: a muted output keeps its volume. */
public data class VolumeLevel(
    val volume: Int,
    val muted: Boolean,
)
