package io.music_assistant.client.data

import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.server.GrantedScopes
import io.music_assistant.client.data.model.server.PlayMediaSupport
import io.music_assistant.client.data.model.server.RefreshItemAccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

interface ItemDetailsMainDataSource {
    val refreshItemAccess: StateFlow<RefreshItemAccess>
    val playlistAccessSupported: StateFlow<Boolean>
    val externalItemsSupported: StateFlow<Boolean>
    val grantedScopes: StateFlow<GrantedScopes>
    val selectedPlayer: PlayerData?
    val playMediaSupport: StateFlow<PlayMediaSupport>

    /** The selected player changes, not only at the moment it is read. */
    val selectedPlayerFlow: Flow<PlayerData?> get() = flowOf(selectedPlayer)

    /** Live position (seconds) of a queue, ticking while it plays. */
    fun observePosition(queueId: String): Flow<Double> = flowOf(0.0)
}
