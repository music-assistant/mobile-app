package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState

/** [stepNumber] counts the steps of a measurement from 1. [microphone] tells that the page records. */
internal enum class Page(val stepNumber: Int? = null, val microphone: Boolean = false) {
    PROFILES,
    SETUP,
    LEVEL(stepNumber = 1, microphone = true),
    PHONE_CHECK(stepNumber = 2, microphone = true),
    MEASURING(stepNumber = 3, microphone = true),

    /** The server no longer reads the microphone once the spots are measured. */
    COMPUTING(stepNumber = 3),
    RESULT,
    NAME,
    ENDED,

    /** The session is in a state this app does not know, so it shows nothing of it and records nothing. */
    UPDATE_APP,
}

/** [settingVolume] brings the volume step back after a microphone check or a refused spot. */
internal fun pageOf(
    session: RoomCorrectionSession?,
    setup: Boolean,
    settingVolume: Boolean,
    naming: Boolean,
): Page = when (session?.state) {
    null -> if (setup) Page.SETUP else Page.PROFILES
    RoomCorrectionState.FAILED, RoomCorrectionState.CANCELLED -> Page.ENDED
    RoomCorrectionState.RESULT, RoomCorrectionState.APPLIED -> if (naming) Page.NAME else Page.RESULT
    RoomCorrectionState.COMPUTING -> Page.COMPUTING
    RoomCorrectionState.MEASURING -> Page.MEASURING
    RoomCorrectionState.LEVEL -> Page.LEVEL
    RoomCorrectionState.PHONE_CHECK -> Page.PHONE_CHECK
    // A new volume needs a new check, also between two spots.
    RoomCorrectionState.WAITING_FOR_MIC, RoomCorrectionState.READY, RoomCorrectionState.SPOT_DONE -> when {
        settingVolume && session.canSetVolume -> Page.LEVEL
        session.phoneChecked -> Page.MEASURING
        // The check has not run at this volume yet.
        session.checks.quiet == null && session.checks.level == null -> Page.LEVEL
        else -> Page.PHONE_CHECK
    }
    RoomCorrectionState.UNKNOWN -> Page.UPDATE_APP
}
