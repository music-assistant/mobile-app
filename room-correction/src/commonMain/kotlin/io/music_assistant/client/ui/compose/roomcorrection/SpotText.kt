package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import io.music_assistant.client.data.model.server.roomcorrection.STAGE_MEASURING
import io.music_assistant.client.data.model.server.roomcorrection.SpotStatus
import io.music_assistant.client.data.roomcorrection.spotToRepeat
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_spot_again
import musicassistantclient.room_correction.generated.resources.room_correction_spot_done
import musicassistantclient.room_correction.generated.resources.room_correction_spot_done_last
import musicassistantclient.room_correction.generated.resources.room_correction_spot_done_room
import musicassistantclient.room_correction.generated.resources.room_correction_spot_go_back
import musicassistantclient.room_correction.generated.resources.room_correction_spot_left_out
import musicassistantclient.room_correction.generated.resources.room_correction_spot_left_out_last
import musicassistantclient.room_correction.generated.resources.room_correction_spot_redo
import musicassistantclient.room_correction.generated.resources.room_correction_spot_skipped_last
import musicassistantclient.room_correction.generated.resources.room_correction_spot_try_again
import musicassistantclient.room_correction.generated.resources.room_correction_where_back
import musicassistantclient.room_correction.generated.resources.room_correction_where_forward
import musicassistantclient.room_correction.generated.resources.room_correction_where_left
import musicassistantclient.room_correction.generated.resources.room_correction_where_right
import musicassistantclient.room_correction.generated.resources.room_correction_where_room_first
import musicassistantclient.room_correction.generated.resources.room_correction_where_room_other
import musicassistantclient.room_correction.generated.resources.room_correction_where_seat
import musicassistantclient.room_correction.generated.resources.room_correction_where_unknown
import org.jetbrains.compose.resources.StringResource

/** The title of the spot to measure next from the [hint] the server sends for it, null without a hint. */
internal fun spotTitle(hint: String?, room: Boolean): StringResource? = when (hint) {
    null -> null
    "seat" -> if (room) Res.string.room_correction_where_room_first else Res.string.room_correction_where_seat
    "left" -> Res.string.room_correction_where_left
    "right" -> Res.string.room_correction_where_right
    "forward" -> Res.string.room_correction_where_forward
    "back" -> Res.string.room_correction_where_back
    "room_other" -> Res.string.room_correction_where_room_other
    else -> Res.string.room_correction_where_unknown
}

/** How the spot measured last went. [spot] counts from 1. [kept] marks a spot that counts for the result. */
internal data class SpotOutcome(val text: StringResource, val spot: Int, val kept: Boolean, val continueNote: Boolean)

/** How the spot measured last went, while the session waits for the next one. */
internal fun spotOutcome(session: RoomCorrectionSession): SpotOutcome? {
    if (session.state != RoomCorrectionState.SPOT_DONE) return null
    val repeat = session.spotToRepeat
    // The user goes back to a kept spot, so the text of the last one would be about another place.
    if (repeat == null && session.measuredBefore) {
        return SpotOutcome(
            Res.string.room_correction_spot_redo,
            session.nextSpot + 1,
            kept = false,
            continueNote = false,
        )
    }
    val spot = repeat ?: session.spots.lastOrNull() ?: return null
    // After a skipped spot the page asks for the next one, unless it was the last.
    if (spot.status == SpotStatus.DROPPED && !session.allSpotsDone) return null
    val room = session.mode == RoomCorrectionViewModel.MODE_ROOM
    val text = when {
        // The note of this issue asks to move the microphone, so this text must not ask to stay.
        repeat != null && session.issues.any { it.code == SAME_SPOT } -> Res.string.room_correction_spot_try_again
        // A later spot was measured while this one was still checked.
        repeat != null && session.spots.any { it.index > repeat.index } -> Res.string.room_correction_spot_go_back
        repeat != null -> Res.string.room_correction_spot_again
        spot.status == SpotStatus.DROPPED -> Res.string.room_correction_spot_skipped_last
        spot.status == SpotStatus.FAILED && session.allSpotsDone -> Res.string.room_correction_spot_left_out_last
        spot.status == SpotStatus.FAILED -> Res.string.room_correction_spot_left_out
        session.allSpotsDone -> Res.string.room_correction_spot_done_last
        room -> Res.string.room_correction_spot_done_room
        else -> Res.string.room_correction_spot_done
    }
    return SpotOutcome(
        text,
        spot.index + 1,
        kept = spot.status == SpotStatus.OK,
        continueNote = repeat != null && session.canContinueAnyway,
    )
}

/** The issues the spots page shows: a note on a kept spot only when it advises something. */
internal fun shownIssues(session: RoomCorrectionSession): List<RoomCorrectionSession.Issue> =
    if (session.spots.isEmpty()) {
        session.issues
    } else {
        session.issues.filter {
            it.severity != SEVERITY_INFO || it.code in KEPT_SPOT_ADVICE || it.cause == NOISE_WEAK_SPEAKER
        }
    }

/**
 * The index of the kept spot that the issues of [session] are about, the last one when several have the same issues.
 * Null while a spot waits to be measured again.
 */
internal fun keptSpotWithIssues(session: RoomCorrectionSession): Int? = session.spots
    .takeIf { spots -> session.issues.isNotEmpty() && spots.none { it.status == SpotStatus.REPEAT } }
    ?.lastOrNull { it.status == SpotStatus.OK && it.issues == session.issues }
    ?.index

/** The spot to measure next was measured before, so the user goes back to it. */
internal val RoomCorrectionSession.measuredBefore: Boolean
    get() = spots.any { it.index == nextSpot }

/** No spot is left to measure. */
internal val RoomCorrectionSession.allSpotsDone: Boolean
    get() = idle && nextSpot >= spotsMax

/** Spots count from 1 on screen. */
internal fun currentSpot(session: RoomCorrectionSession): Int = minOf(session.nextSpot + 1, session.spotsMax)

/** How far the recording at the spot is by the server's clock, from 0 to 1, null without its progress. */
internal fun recordingFraction(session: RoomCorrectionSession): Float? =
    session.progress?.takeIf { it.stage == STAGE_MEASURING }?.fraction?.toFloat()

/** How far the sweeps of this spot are, from 0 to 1. The speakers take turns, one sweep each, then the level check. */
internal fun sweepProgress(session: RoomCorrectionSession): Float? {
    val sweep = session.sweep ?: return null
    if (sweep.levelCheck) return 1f
    val channel = session.channels.indexOf(sweep.channel).takeIf { it >= 0 } ?: return null
    val sweeps = session.channels.size * sweep.repeats
    return if (sweeps > 0) (sweep.repeat * session.channels.size + channel + 1).toFloat() / sweeps else null
}

/** Between two spots, with nothing playing or recording. */
internal val RoomCorrectionSession.idle: Boolean
    get() = state == RoomCorrectionState.READY || state == RoomCorrectionState.SPOT_DONE

private val KEPT_SPOT_ADVICE =
    setOf(PHONE_UNSTEADY, "speaker_rate_unsteady", "speaker_limiter", "level_dependent", SPEAKER_CHANGED)
