package io.music_assistant.client.data.model.client

import io.music_assistant.client.data.model.client.items.AudioSource
import io.music_assistant.client.data.model.client.items.Track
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

    /** Whether the position at [positionKey] moves. See [QueueInfo.advancesOn]. */
    val positionAdvances: Boolean get() = queueInfo?.advancesOn(player) ?: player.isPlaying

    /** The key of the playback position in `PlayerPositionTracker`: the queue, or the external source. */
    val positionKey: String? get() = queueId ?: externalSource?.let { player.sourcePositionKey }

    /**
     * False for a source without pause support and for a radio stream, like the web app:
     * the player then offers Stop instead of Pause. A queue whose own source entry reports
     * that it cannot pause (a Web Broadcast station) offers Stop too, while a radio stream
     * stays Stop even when its queue could pause.
     */
    val canPauseContent: Boolean
        get() {
            val track = queueInfo?.currentItem?.track
            val source = externalSource
            return when {
                track is AudioSource -> track.canPlayPause
                source != null -> source.canPlayPause
                player.activeSourceEntry?.canPlayPause == false -> false
                else -> player.currentMedia?.mediaType != MediaType.RADIO
            }
        }

    /** False for a radio stream, and for a source in place of the queue that cannot seek. */
    val canSeekContent: Boolean
        get() = externalSource?.canSeek ?: (player.currentMedia?.mediaType != MediaType.RADIO)

    /**
     * [PlayerMedia.subtitle] with the album year. The year comes from the queue, so it shows only
     * while the queue and the player report the same item, and only next to an album name.
     */
    val subtitleWithYear: String?
        get() {
            val media = player.currentMedia ?: return null
            val year = queueInfo?.currentItem
                ?.takeIf { it.id == media.queueItemId && !media.album.isNullOrBlank() }
                ?.let { it.track as? Track }?.album?.year
            return listOfNotNull(media.subtitle, year).joinToString(" • ").ifEmpty { null }
        }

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

/** The players with a page in the pager: the [listable] players that the app can act on. */
fun List<PlayerData>.pageable(options: PlayerListOptions): List<PlayerData> =
    listable(options).filter { it.player.isSelectable || options.localOnly && it.isLocal }

/**
 * The players with a row in the player list, also those that the app cannot act on. A player
 * that the [PlayerListOptions.filter] does not admit is left out, unless the filter admits no
 * player that the app can act on: then the pager would be empty, and with it the way to the
 * Players sheet and its "Show filtered players" option. Unless [PlayerListOptions.showGrouped],
 * a player that plays along with a leader the app can act on is left out, so a group shows as
 * its leader. The local player always stays.
 *
 * With [PlayerListOptions.localOnly], the list is the local player, also while the server cannot
 * reach it, so a lost audio link does not bring the other players back. It offers its group
 * members, so that they can leave, and no new ones. Without a local player the list is the usual one.
 */
fun List<PlayerData>.listable(options: PlayerListOptions): List<PlayerData> {
    if (options.localOnly) {
        firstOrNull { it.isLocal }?.let { local ->
            return listOf(local.copy(childrenBinds = local.childrenBinds.filter { it.isBound }))
        }
    }
    val admitted = filter(options.filter::admits).takeIf { list -> list.any { it.player.isSelectable } } ?: this
    if (options.showGrouped) return admitted
    val selectableIds = admitted.filter { it.player.isSelectable }.mapTo(mutableSetOf()) { it.playerId }
    return admitted.filter { it.isLocal || it.player.leaderId !in selectableIds }
}
