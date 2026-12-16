package io.music_assistant.client.data.model.client

import io.music_assistant.client.data.model.client.items.AudioSource
import io.music_assistant.client.ui.compose.common.DataState

data class PlayerData(
    val player: Player,
    val queue: DataState<Queue>,
    val parentBind: ParentBind?,
    val childrenBinds: List<ChildBind>,
    val isLocal: Boolean = false,
    val pendingPlay: Boolean = false,
    /** A play request for this player's queue is in flight, from this app or from any client. */
    val playRequestPending: Boolean = false,
) {
    val playerId = player.id
    val queueInfo = (queue as? DataState.Data)?.data?.info
    val queueItems = (queue as? DataState.Data)?.data?.items
    val queueId = queueInfo?.id
    val queueOrPlayerId = queueId ?: player.id

    /** A bound child makes this a group for volume: the slider and the volume keys send group commands. */
    val usesGroupVolume: Boolean
        get() = childrenBinds.any { it.isBound }

    /** The source that plays in place of the queue, or null while a queue plays. */
    val externalSource: PlayerSource? get() = player.externalSource

    /** The key of the playback position in `PlayerPositionTracker`: the queue, or the external source. */
    val positionKey: String? get() = queueId ?: externalSource?.let { player.sourcePositionKey }

    /**
     * False for a source without pause support and for a radio stream, like the web app:
     * the player then offers Stop instead of Pause.
     */
    val canPauseContent: Boolean
        get() {
            val track = queueInfo?.currentItem?.track
            val source = externalSource
            return when {
                track is AudioSource -> track.canPlayPause
                source != null -> source.canPlayPause
                else -> player.currentMedia?.mediaType != MediaType.RADIO
            }
        }

    /** False for a radio stream, and for a source in place of the queue that cannot seek. */
    val canSeekContent: Boolean
        get() = externalSource?.canSeek ?: (player.currentMedia?.mediaType != MediaType.RADIO)

    fun updateFrom(other: PlayerData): PlayerData {
        return PlayerData(
            player = other.player,
            // A loaded queue stays until the new data carries one.
            queue = if (queue is DataState.Data) (other.queue as? DataState.Data) ?: queue else other.queue,
            parentBind = other.parentBind,
            childrenBinds = other.childrenBinds,
            isLocal = other.isLocal,
            pendingPlay = other.pendingPlay,
            playRequestPending = other.playRequestPending,
        )
    }

    data class ChildBind(
        val id: String,
        val parentId: String,
        val volume: Float?,
        val volumeSliderAccessible: Boolean,
        /** The member only steps volume: the group sheet shows step buttons instead of a slider. */
        val volumeStepAccessible: Boolean = false,
        val isMuted: Boolean?,
        val name: String,
        /** The shared-icons id of the player, like [Player.icon]. */
        val icon: String? = null,
        val isBound: Boolean,
        val isManageable: Boolean,
    )

    data class ParentBind(
        val id: String,
        val name: String,
        val isPlaying: Boolean,
        val isGroup: Boolean,
    )
}

fun List<PlayerData>.byId(id: String): PlayerData? = firstOrNull { it.playerId == id }
