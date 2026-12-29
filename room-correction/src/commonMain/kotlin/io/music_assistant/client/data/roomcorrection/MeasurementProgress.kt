package io.music_assistant.client.data.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState

/** True from the start of a measurement until it has a result or ends. */
internal val RoomCorrectionSession.measuring: Boolean
    get() = state in MEASURING_STATES

private val MEASURING_STATES = setOf(
    RoomCorrectionState.WAITING_FOR_MIC,
    RoomCorrectionState.LEVEL,
    RoomCorrectionState.PHONE_CHECK,
    RoomCorrectionState.READY,
)
