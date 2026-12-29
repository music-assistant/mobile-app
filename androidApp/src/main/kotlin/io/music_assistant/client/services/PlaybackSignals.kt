package io.music_assistant.client.services

import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.utils.mapState
import kotlinx.coroutines.flow.StateFlow

/** A displayed player plays: the media service holds the Wi-Fi lock and survives a task removal. */
val MainDataSource.isAnythingPlaying: StateFlow<Boolean>
    get() = anyReachablePlayer { it.player.isPlaying }

/** A displayed player has a current queue item: the media service keeps running. */
val MainDataSource.doesAnythingHavePlayableItem: StateFlow<Boolean>
    get() = anyReachablePlayer { it.queueInfo?.currentItem != null }

/**
 * A player plays an item of its queue: the media service starts on it. A stream reports
 * "playing" before its queue arrives, and a player on an external source plays with no
 * queue item, so [isAnythingPlaying] alone would start a service with nothing to present.
 */
val MainDataSource.isAnyQueueItemPlaying: StateFlow<Boolean>
    get() = anyReachablePlayer { it.player.isPlaying && it.queueInfo?.currentItem != null }

/**
 * Away from home, the local player is displayed also while the server cannot reach it. Its stale
 * queue or "playing" state must not keep the media service or the Wi-Fi lock.
 */
private fun MainDataSource.anyReachablePlayer(predicate: (PlayerData) -> Boolean): StateFlow<Boolean> =
    displayedPlayers.mapState { players -> players.any { it.player.isSelectable && predicate(it) } }
