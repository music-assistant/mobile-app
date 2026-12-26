package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_cancel
import musicassistantclient.room_correction.generated.resources.room_correction_continue
import musicassistantclient.room_correction.generated.resources.room_correction_continue_anyway
import musicassistantclient.room_correction.generated.resources.room_correction_level_good_title
import musicassistantclient.room_correction.generated.resources.room_correction_level_hint_good
import musicassistantclient.room_correction.generated.resources.room_correction_level_hint_not_heard
import musicassistantclient.room_correction.generated.resources.room_correction_level_hint_too_loud
import musicassistantclient.room_correction.generated.resources.room_correction_level_hint_too_quiet
import musicassistantclient.room_correction.generated.resources.room_correction_level_intro
import musicassistantclient.room_correction.generated.resources.room_correction_level_listening
import musicassistantclient.room_correction.generated.resources.room_correction_level_listening_title
import musicassistantclient.room_correction.generated.resources.room_correction_level_not_heard_title
import musicassistantclient.room_correction.generated.resources.room_correction_level_not_playing
import musicassistantclient.room_correction.generated.resources.room_correction_level_not_playing_title
import musicassistantclient.room_correction.generated.resources.room_correction_level_play
import musicassistantclient.room_correction.generated.resources.room_correction_level_play_again
import musicassistantclient.room_correction.generated.resources.room_correction_level_stop
import musicassistantclient.room_correction.generated.resources.room_correction_level_stopped
import musicassistantclient.room_correction.generated.resources.room_correction_level_stopped_title
import musicassistantclient.room_correction.generated.resources.room_correction_level_title
import musicassistantclient.room_correction.generated.resources.room_correction_level_too_loud_title
import musicassistantclient.room_correction.generated.resources.room_correction_level_too_quiet_title
import musicassistantclient.room_correction.generated.resources.room_correction_quiet_noise
import musicassistantclient.room_correction.generated.resources.room_correction_quiet_title
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Plays noise while the user sets the test volume, and tells how well the microphone hears it. */
@Composable
internal fun LevelStep(
    session: RoomCorrectionSession,
    state: RoomCorrectionViewModel.State,
    viewModel: RoomCorrectionViewModel,
) {
    val playing = session.state == RoomCorrectionState.LEVEL
    val hint = levelHint(session, state)
    val canContinue = (playing || session.canMeasure) && !session.phoneChecked && !state.busy
    StepLayout(
        actions = {
            val noise = if (playing) {
                StepAction(
                    stringResource(Res.string.room_correction_level_stop),
                    enabled = !state.busy,
                    onClick = viewModel::stopLevel,
                )
            } else {
                StepAction(
                    stringResource(
                        // Next to Continue only the short text fits a small phone.
                        if (session.liveLevel == null || hint == LevelHint.GOOD) {
                            Res.string.room_correction_level_play
                        } else {
                            Res.string.room_correction_level_play_again
                        },
                    ),
                    enabled = session.canStartLevel && !state.busy,
                    onClick = viewModel::startLevel,
                )
            }
            val action = when {
                state.countdown != null -> StepAction(
                    stringResource(Res.string.room_correction_cancel),
                    onClick = viewModel::cancelCountdown,
                )

                hint == LevelHint.GOOD -> StepAction(
                    stringResource(Res.string.room_correction_continue),
                    enabled = canContinue,
                    onClick = viewModel::measure,
                )

                else -> noise
            }
            StepButtons(primary = action, secondary = noise.takeIf { hint == LevelHint.GOOD })
            ReservedHeight(
                shown = if (session.liveLevel != null && state.countdown == null && hint != LevelHint.GOOD) 1 else 0,
                variants = listOf(
                    {},
                    {
                        TextButton(
                            onClick = viewModel::measure,
                            enabled = canContinue,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(Res.string.room_correction_continue_anyway))
                        }
                    },
                ),
            )
        },
    ) {
        StepTitle(
            stringResource(Res.string.room_correction_level_title),
            stringResource(Res.string.room_correction_level_intro),
        )
        TestVolumeCard(
            session,
            state.error,
            volume = state.volumeToRetry ?: session.volume,
            enabled = session.canSetVolume,
            onChange = viewModel::setVolume,
            live = playing,
        )
        val seconds = state.countdown ?: 0
        ReservedHeight(
            shown = hint.ordinal,
            variants = LevelHint.entries.map { variant ->
                {
                    HintCard(
                        stringResource(variant.title, seconds),
                        stringResource(variant.text),
                        variant.tone,
                    )
                }
            },
        )
        SessionErrorCard(session)
        MicrophoneCard(session, state, viewModel::reconnectMicrophone)
    }
}

private fun levelHint(session: RoomCorrectionSession, state: RoomCorrectionViewModel.State): LevelHint {
    val level = session.liveLevel
    return when {
        state.countdown != null -> LevelHint.QUIET_NOISE
        level == null && session.state == RoomCorrectionState.LEVEL -> LevelHint.LISTENING
        level == null -> LevelHint.NOT_PLAYING
        session.state != RoomCorrectionState.LEVEL && level.timedOut -> LevelHint.STOPPED
        else -> LEVEL_HINTS[level.hint] ?: LevelHint.TOO_QUIET
    }
}

private enum class LevelHint(val title: StringResource, val text: StringResource, val tone: HintTone) {
    NOT_PLAYING(
        Res.string.room_correction_level_not_playing_title,
        Res.string.room_correction_level_not_playing,
        HintTone.NEUTRAL,
    ),
    QUIET_NOISE(Res.string.room_correction_quiet_title, Res.string.room_correction_quiet_noise, HintTone.NEUTRAL),
    LISTENING(
        Res.string.room_correction_level_listening_title,
        Res.string.room_correction_level_listening,
        HintTone.NEUTRAL,
    ),
    NOT_HEARD(
        Res.string.room_correction_level_not_heard_title,
        Res.string.room_correction_level_hint_not_heard,
        HintTone.ERROR,
    ),
    TOO_QUIET(
        Res.string.room_correction_level_too_quiet_title,
        Res.string.room_correction_level_hint_too_quiet,
        HintTone.WARNING,
    ),
    GOOD(Res.string.room_correction_level_good_title, Res.string.room_correction_level_hint_good, HintTone.GOOD),
    TOO_LOUD(
        Res.string.room_correction_level_too_loud_title,
        Res.string.room_correction_level_hint_too_loud,
        HintTone.ERROR,
    ),
    STOPPED(Res.string.room_correction_level_stopped_title, Res.string.room_correction_level_stopped, HintTone.NEUTRAL),
}

private val LEVEL_HINTS = mapOf(
    "not_heard" to LevelHint.NOT_HEARD,
    "too_quiet" to LevelHint.TOO_QUIET,
    "good" to LevelHint.GOOD,
    "too_loud" to LevelHint.TOO_LOUD,
)
