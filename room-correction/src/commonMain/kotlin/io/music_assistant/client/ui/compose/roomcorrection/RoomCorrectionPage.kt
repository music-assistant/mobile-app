package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState

/** [stepNumber] counts the steps of a measurement from 1. [microphone] tells that the page records. */
internal enum class Page(val stepNumber: Int? = null, val microphone: Boolean = false) {
    PROFILES,
    SETUP,
    LEVEL(stepNumber = 1, microphone = true),
    ENDED,

    /** The session is in a state this app does not know, so it shows nothing of it and records nothing. */
    UPDATE_APP,
}

/** [setup] shows the setup of a new measurement instead of the profiles while there is no [session]. */
internal fun pageOf(session: RoomCorrectionSession?, setup: Boolean): Page = when (session?.state) {
    null -> if (setup) Page.SETUP else Page.PROFILES
    RoomCorrectionState.FAILED, RoomCorrectionState.CANCELLED -> Page.ENDED
    RoomCorrectionState.WAITING_FOR_MIC, RoomCorrectionState.READY, RoomCorrectionState.LEVEL -> Page.LEVEL
    RoomCorrectionState.UNKNOWN -> Page.UPDATE_APP
}
