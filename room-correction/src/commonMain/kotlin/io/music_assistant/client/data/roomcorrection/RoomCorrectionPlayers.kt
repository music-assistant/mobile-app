package io.music_assistant.client.data.roomcorrection

import kotlinx.coroutines.flow.StateFlow

/** The players of the server, which the app supplies. */
public interface RoomCorrectionPlayers {
    /** Null until they load. */
    public val players: StateFlow<List<RoomCorrectionPlayer>?>
}

/** [name] is the name the app shows. [pausedInGroup] is true while it plays without its DSP because of its group. */
public data class RoomCorrectionPlayer(
    val id: String,
    val name: String,
    val isGroup: Boolean = false,
    val pausedInGroup: Boolean = false,
)
