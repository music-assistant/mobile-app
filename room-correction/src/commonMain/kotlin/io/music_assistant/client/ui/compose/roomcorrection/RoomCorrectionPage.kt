package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState

/** [stepNumber] counts the steps of a measurement from 1. [microphone] tells that the page records. */
internal enum class Page(val stepNumber: Int? = null, val microphone: Boolean = false) {
    PROFILES,
    SETUP,
    LEVEL(stepNumber = 1, microphone = true),
    PHONE_CHECK(stepNumber = 2, microphone = true),
    ENDED,

    /** The session is in a state this app does not know, so it shows nothing of it and records nothing. */
    UPDATE_APP,
}

/**
 * [setup] shows the setup of a new measurement instead of the profiles while there is no [session].
 * [settingVolume] brings the volume step back after a microphone check.
 */
internal fun pageOf(
    session: RoomCorrectionSession?,
    setup: Boolean,
    settingVolume: Boolean,
): Page = when (session?.state) {
    null -> if (setup) Page.SETUP else Page.PROFILES
    RoomCorrectionState.FAILED, RoomCorrectionState.CANCELLED -> Page.ENDED
    RoomCorrectionState.LEVEL -> Page.LEVEL
    RoomCorrectionState.PHONE_CHECK -> Page.PHONE_CHECK
    RoomCorrectionState.WAITING_FOR_MIC, RoomCorrectionState.READY -> when {
        settingVolume && session.canSetVolume -> Page.LEVEL
        // The check has not run at this volume yet.
        session.checks.quiet == null && session.checks.level == null -> Page.LEVEL
        else -> Page.PHONE_CHECK
    }
    RoomCorrectionState.UNKNOWN -> Page.UPDATE_APP
}
