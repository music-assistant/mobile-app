package io.music_assistant.client.data

import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.server.GrantedScopes
import io.music_assistant.client.data.model.server.PlayMediaSupport
import io.music_assistant.client.data.model.server.RefreshItemAccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

class FakeItemDetailsMainDataSource(
    override val selectedPlayer: PlayerData? = null,
    override val playMediaSupport: StateFlow<PlayMediaSupport> =
        MutableStateFlow(PlayMediaSupport.NONE),
) : ItemDetailsMainDataSource {
    override val selectedPlayerFlow: Flow<PlayerData?> = flowOf(selectedPlayer)

    override fun observePosition(queueId: String): Flow<Double> = flowOf(0.0)
    override val refreshItemAccess: StateFlow<RefreshItemAccess> =
        MutableStateFlow(RefreshItemAccess.NONE)

    override val playlistAccessSupported: StateFlow<Boolean> =
        MutableStateFlow(false)

    override val externalItemsSupported: StateFlow<Boolean> =
        MutableStateFlow(false)

    override val grantedScopes: StateFlow<GrantedScopes> =
        MutableStateFlow(GrantedScopes.NONE)
}
