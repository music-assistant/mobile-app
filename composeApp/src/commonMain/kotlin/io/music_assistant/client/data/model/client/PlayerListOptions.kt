package io.music_assistant.client.data.model.client

/**
 * The `player_filter` of the signed-in user: the ids of the players to list. Empty lists every
 * player. The server applies the filter for a user without full access. For an admin it sends
 * every player, and the filter is a list filter only, like in the web frontend. The local player
 * always passes, because the server always lets a user use the player of its own connection.
 */
data class PlayerFilter(val ids: Set<String> = emptySet()) {
    val isActive: Boolean get() = ids.isNotEmpty()

    /** A filter can name an id that the player had before a merge ([Player.legacyIds]). */
    fun admits(data: PlayerData): Boolean =
        !isActive || data.isLocal || data.playerId in ids || data.player.legacyIds.any { it in ids }
}

/** What the player lists ([pageable], [listable]) leave out. */
data class PlayerListOptions(
    /** List a player that plays along with a leader, see [listable]. */
    val showGrouped: Boolean = false,
    val filter: PlayerFilter = PlayerFilter(),
    /** List the local player only, see [listable]. */
    val localOnly: Boolean = false,
)
