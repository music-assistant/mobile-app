package io.music_assistant.client.roomcorrection

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** What [playerId] plays, with a music picker, and its volume, for the result page of room correction. */
@Composable
internal fun RoomCorrectionPlayerControls(playerId: String, playerName: String) {
    val player = koinViewModel<ResultPlayerViewModel> { parametersOf(playerId) }
    val playerState by player.player.collectAsStateWithLifecycle()
    NowPlaying(playerState, playerName, onPlayOrPause = player::playOrPause, onPick = player::play)
    PlayerVolume(playerState, onVolume = player::setVolume, onStep = player::stepVolume)
}
