package io.music_assistant.client.data.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import io.music_assistant.client.data.model.server.roomcorrection.SpotStatus

/** True from the start of a measurement until it has a result or ends. */
internal val RoomCorrectionSession.measuring: Boolean
    get() = state in MEASURING_STATES

/** True while a measurement still records. Once the server computes the result, it needs no microphone. */
internal val RoomCorrectionSession.needsMicrophone: Boolean
    get() = measuring && state != RoomCorrectionState.COMPUTING

private val MEASURING_STATES = setOf(
    RoomCorrectionState.WAITING_FOR_MIC,
    RoomCorrectionState.LEVEL,
    RoomCorrectionState.PHONE_CHECK,
    RoomCorrectionState.READY,
    RoomCorrectionState.MEASURING,
    RoomCorrectionState.SPOT_DONE,
    RoomCorrectionState.COMPUTING,
)

/** The spot at [RoomCorrectionSession.nextSpot] when its analysis asked to measure it again. */
internal val RoomCorrectionSession.spotToRepeat: RoomCorrectionSession.Spot?
    get() = spots.firstOrNull { it.index == nextSpot }?.takeIf { it.status == SpotStatus.REPEAT }

/** The spots that count for the result: those analyzed fine and those still being analyzed. */
internal val RoomCorrectionSession.keptSpots: Int
    get() = spots.count { it.status == SpotStatus.OK || it.status == SpotStatus.ANALYZING }
