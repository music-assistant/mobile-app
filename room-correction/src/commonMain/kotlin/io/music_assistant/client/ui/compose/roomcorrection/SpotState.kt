package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import io.music_assistant.client.data.model.server.roomcorrection.SpotStatus
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_spot_analyzing
import musicassistantclient.room_correction.generated.resources.room_correction_spot_current
import musicassistantclient.room_correction.generated.resources.room_correction_spot_dropped
import musicassistantclient.room_correction.generated.resources.room_correction_spot_failed
import musicassistantclient.room_correction.generated.resources.room_correction_spot_ok
import musicassistantclient.room_correction.generated.resources.room_correction_spot_pending
import musicassistantclient.room_correction.generated.resources.room_correction_spot_repeat
import org.jetbrains.compose.resources.StringResource

/** What the map shows for a spot, with the [label] that is read out. */
internal enum class SpotState(val label: StringResource) {
    OK(Res.string.room_correction_spot_ok),
    ANALYZING(Res.string.room_correction_spot_analyzing),
    CURRENT(Res.string.room_correction_spot_current),
    REPEAT(Res.string.room_correction_spot_repeat),
    DROPPED(Res.string.room_correction_spot_dropped),
    FAILED(Res.string.room_correction_spot_failed),
    PENDING(Res.string.room_correction_spot_pending),
}

/** What the map shows for the spot at [index], from 0. */
internal fun spotStatus(session: RoomCorrectionSession, index: Int): SpotState {
    val latest = session.spots.firstOrNull { it.index == index }
    val sweeping = session.state == RoomCorrectionState.MEASURING
    // The server makes a kept spot the next one only when the user measures it again.
    val again = latest?.status == SpotStatus.OK
    return when {
        index == session.nextSpot && (sweeping || latest == null || again) -> SpotState.CURRENT
        latest?.status == SpotStatus.OK -> SpotState.OK
        latest?.status == SpotStatus.ANALYZING -> SpotState.ANALYZING
        latest?.status == SpotStatus.DROPPED -> SpotState.DROPPED
        latest?.status == SpotStatus.REPEAT -> SpotState.REPEAT
        latest?.status == SpotStatus.FAILED -> SpotState.FAILED
        else -> SpotState.PENDING
    }
}
