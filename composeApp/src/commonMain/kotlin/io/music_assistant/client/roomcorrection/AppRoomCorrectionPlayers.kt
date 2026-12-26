package io.music_assistant.client.roomcorrection

import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.server.AudioDspDetails
import io.music_assistant.client.data.roomcorrection.RoomCorrectionPlayer
import io.music_assistant.client.data.roomcorrection.RoomCorrectionPlayers
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.utils.mapState
import kotlinx.coroutines.flow.StateFlow

internal class AppRoomCorrectionPlayers(playersData: StateFlow<DataState<List<PlayerData>>>) : RoomCorrectionPlayers {
    override val players: StateFlow<List<RoomCorrectionPlayer>?> =
        playersData.mapState { it.dataOrNull?.toRoomCorrectionPlayers() }
}

private fun List<PlayerData>.toRoomCorrectionPlayers(): List<RoomCorrectionPlayer> {
    // A stream names every player it reaches, so the output of a grouped player can sit on another one.
    val outputs = flatMap { it.queueInfo?.currentItem?.audioProcessingChain?.outputs.orEmpty() }
    return map { data ->
        val dsp = outputs.firstOrNull { data.playerId in it.playerIds.orEmpty() }?.dsp
        RoomCorrectionPlayer(
            id = data.playerId,
            name = data.player.nameAndSuffix,
            isGroup = data.player.isGroup,
            pausedInGroup = dsp?.state == AudioDspDetails.STATE_DISABLED_BY_UNSUPPORTED_GROUP,
        )
    }
}
