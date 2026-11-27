package io.music_assistant.client.roomcorrection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.data.model.client.Player
import io.music_assistant.client.data.model.client.QueueOption
import io.music_assistant.client.data.model.client.byId
import io.music_assistant.client.data.play.PlayDispatcher
import io.music_assistant.client.data.play.PlayRequest
import io.music_assistant.client.ui.compose.common.action.PlayerAction
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Plays, pauses and sets the volume of [playerId] while a result is listened to, and plays music picked for it. */
class ResultPlayerViewModel(
    private val playerId: String,
    private val dataSource: MainDataSource,
    private val playDispatcher: PlayDispatcher,
) : ViewModel() {
    val player: StateFlow<Player?> = dataSource.playersData
        .map { it.dataOrNull?.byId(playerId)?.player }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun playOrPause() {
        val action = if (player.value?.isPlaying == true) PlayerAction.Pause else PlayerAction.Play
        dataSource.playerAction(playerId, action)
    }

    fun setVolume(volume: Int) = dataSource.playerAction(playerId, PlayerAction.VolumeSet(volume.toDouble()))

    fun stepVolume(up: Boolean) =
        dataSource.playerAction(playerId, if (up) PlayerAction.VolumeUp else PlayerAction.VolumeDown)

    /** Plays the media at [uri] on the player now, ahead of the rest of its queue. */
    fun play(uri: String) = playDispatcher.play(PlayRequest(playerId, listOf(uri), QueueOption.PLAY))
}
