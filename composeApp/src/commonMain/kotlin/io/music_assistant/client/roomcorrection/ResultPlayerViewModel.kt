package io.music_assistant.client.roomcorrection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.client.QueueOption
import io.music_assistant.client.data.model.client.byId
import io.music_assistant.client.data.play.PlayDispatcher
import io.music_assistant.client.data.play.PlayRequest
import io.music_assistant.client.ui.compose.common.action.PlayerAction
import io.music_assistant.client.ui.compose.home.players.mainTransport
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Controls [playerId] while a result is listened to, and plays music picked for it. */
class ResultPlayerViewModel(
    private val playerId: String,
    private val dataSource: MainDataSource,
    private val playDispatcher: PlayDispatcher,
) : ViewModel() {
    val player: StateFlow<PlayerData?> = dataSource.playersData
        .map { it.dataOrNull?.byId(playerId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Plays, pauses or stops, whichever [mainTransport] offers for what the player has. */
    fun useMainTransport() {
        player.value?.let { dataSource.playerAction(it, it.mainTransport().action) }
    }

    fun setVolume(volume: Int) = dataSource.playerAction(playerId, PlayerAction.VolumeSet(volume.toDouble()))

    fun stepVolume(up: Boolean) =
        dataSource.playerAction(playerId, if (up) PlayerAction.VolumeUp else PlayerAction.VolumeDown)

    /** Plays the media at [uri] on the player now, ahead of the rest of its queue. */
    fun play(uri: String) = playDispatcher.play(PlayRequest(playerId, listOf(uri), QueueOption.PLAY))
}
