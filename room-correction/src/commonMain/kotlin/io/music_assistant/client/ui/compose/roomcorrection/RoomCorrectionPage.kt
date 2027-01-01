package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState

/** [stepNumber] counts the steps of a measurement from 1. [microphone] tells that the page records. */
internal enum class Page(val stepNumber: Int? = null, val microphone: Boolean = false) {
    PROFILES,
    SETUP,
    INTRO,

    /** The user turns the phone over here, and nothing records yet. */
    PREPARE(stepNumber = 1),

    /** Sets up a calibrated microphone, which records to tell what is connected. */
    CALIBRATION(stepNumber = 1, microphone = true),
    LEVEL(stepNumber = 2, microphone = true),
    PHONE_CHECK(stepNumber = 3, microphone = true),
    MEASURING(stepNumber = 4, microphone = true),

    /** The server no longer reads the microphone once the spots are measured. */
    COMPUTING(stepNumber = 4),
    RESULT,
    SOUND,
    NAME,
    ENDED,

    /** The session is in a state this app does not know, so it shows nothing of it and records nothing. */
    UPDATE_APP,
}

/** [settingVolume] brings the volume step back after a check or a refused spot. [preparing] asks to turn the phone over. */
internal fun pageOf(
    session: RoomCorrectionSession?,
    setup: Boolean,
    settingVolume: Boolean,
    naming: Boolean,
    intro: Boolean = false,
    preparing: Boolean = false,
    changingSound: Boolean = false,
    calibrated: Boolean = false,
): Page = when (session?.state) {
    null -> when {
        setup && intro -> Page.INTRO
        setup -> Page.SETUP
        else -> Page.PROFILES
    }
    RoomCorrectionState.FAILED, RoomCorrectionState.CANCELLED -> Page.ENDED
    RoomCorrectionState.RESULT, RoomCorrectionState.APPLIED -> when {
        naming -> Page.NAME
        changingSound -> Page.SOUND
        else -> Page.RESULT
    }
    RoomCorrectionState.COMPUTING -> Page.COMPUTING
    RoomCorrectionState.MEASURING -> Page.MEASURING
    RoomCorrectionState.LEVEL -> Page.LEVEL
    RoomCorrectionState.PHONE_CHECK -> Page.PHONE_CHECK
    // A new volume needs a new check, also between two spots.
    RoomCorrectionState.WAITING_FOR_MIC, RoomCorrectionState.READY, RoomCorrectionState.SPOT_DONE -> when {
        settingVolume && session.canSetVolume -> Page.LEVEL
        session.phoneChecked -> Page.MEASURING
        // The check has not run at this volume yet.
        session.checks.quiet == null && session.checks.level == null -> when {
            !preparing -> Page.LEVEL
            calibrated -> Page.CALIBRATION
            else -> Page.PREPARE
        }
        else -> Page.PHONE_CHECK
    }
    RoomCorrectionState.UNKNOWN -> Page.UPDATE_APP
}
