package io.music_assistant.client.data.roomcorrection

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** A `musicassistant://app/room-correction` link from the QR code the web app shows. */
@Serializable
public sealed interface RoomCorrectionLink {
    /** `?session_id=<id>`: a running measurement that this phone records for. */
    @Serializable
    public data class Session(val sessionId: String) : RoomCorrectionLink

    /** `?player_id=<id>`: a player to measure. */
    @Serializable
    public data class Player(val playerId: String) : RoomCorrectionLink
}

/** The links that arrive while the app runs, which the app supplies. */
public interface RoomCorrectionLinks {
    public val pending: StateFlow<RoomCorrectionLink?>

    public fun consume(link: RoomCorrectionLink)
}
