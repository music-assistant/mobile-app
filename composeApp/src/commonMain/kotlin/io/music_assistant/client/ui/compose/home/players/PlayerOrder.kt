package io.music_assistant.client.ui.compose.home.players

import io.music_assistant.client.data.model.client.PlayerData

/**
 * Every player's id in the order the Players sheet saves: the local player first, then the
 * other players in the saved order (or by name until one is saved). Independent of the
 * availability grouping shown in the sheet, so a drag never writes the grouped display
 * order into the saved order.
 */
fun sheetPlayerOrder(players: List<PlayerData>, savedOrder: List<String>?): List<String> {
    val local = players.filter { it.isLocal }
    val others = players.filterNot { it.isLocal }
    val orderedOthers = if (savedOrder == null) {
        others.sortedBy { it.player.name }
    } else {
        others.sortedBy { player ->
            savedOrder.indexOf(player.playerId).takeIf { it >= 0 } ?: Int.MAX_VALUE
        }
    }
    return (local + orderedOthers).map { it.playerId }
}

/** A drag in the Players sheet only moves a row inside its availability group, never the local row. */
fun canReorderPlayer(moving: PlayerData?, target: PlayerData?): Boolean =
    moving != null &&
        target != null &&
        !moving.isLocal &&
        !target.isLocal &&
        moving.player.isAvailable == target.player.isAvailable

/**
 * The full player order to save after the user dragged [movedId] in a list that leaves some
 * players out.
 *
 * [fullOrder] is every player id in its order before the drag; [reorderedVisible] is the shown
 * ids in their new order. Only the dragged player moves: it goes right below the shown player
 * now above it, or to the top. Every other player, shown or not, keeps its place. Without this,
 * left-out players would be missing from the saved order and drop to the bottom of the list
 * once they are shown again.
 */
fun mergeReorderedPlayers(fullOrder: List<String>, reorderedVisible: List<String>, movedId: String): List<String> {
    val above = reorderedVisible.getOrNull(reorderedVisible.indexOf(movedId) - 1)
    return (fullOrder - movedId).toMutableList().apply {
        add(above?.let { indexOf(it) + 1 } ?: 0, movedId)
    }
}
