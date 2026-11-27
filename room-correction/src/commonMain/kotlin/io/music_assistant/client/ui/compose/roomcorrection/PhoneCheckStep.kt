package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.DoorFront
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_check_continue_note
import musicassistantclient.room_correction.generated.resources.room_correction_check_failed
import musicassistantclient.room_correction.generated.resources.room_correction_check_idle
import musicassistantclient.room_correction.generated.resources.room_correction_check_intro
import musicassistantclient.room_correction.generated.resources.room_correction_check_microphone
import musicassistantclient.room_correction.generated.resources.room_correction_check_ok
import musicassistantclient.room_correction.generated.resources.room_correction_check_pending
import musicassistantclient.room_correction.generated.resources.room_correction_check_quiet
import musicassistantclient.room_correction.generated.resources.room_correction_check_running
import musicassistantclient.room_correction.generated.resources.room_correction_check_running_hint
import musicassistantclient.room_correction.generated.resources.room_correction_check_start
import musicassistantclient.room_correction.generated.resources.room_correction_continue_anyway
import musicassistantclient.room_correction.generated.resources.room_correction_phone_check
import musicassistantclient.room_correction.generated.resources.room_correction_quiet_measuring
import musicassistantclient.room_correction.generated.resources.room_correction_quiet_measuring_mark
import musicassistantclient.room_correction.generated.resources.room_correction_room_noise_level
import musicassistantclient.room_correction.generated.resources.room_correction_stop
import musicassistantclient.room_correction.generated.resources.room_correction_test_volume_advice_lower
import musicassistantclient.room_correction.generated.resources.room_correction_test_volume_advice_raise
import musicassistantclient.room_correction.generated.resources.room_correction_try_again
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** Checks that the room is quiet enough and that the microphone hears the speakers well. */
@Composable
internal fun PhoneCheckStep(
    session: RoomCorrectionSession,
    state: RoomCorrectionViewModel.State,
    viewModel: RoomCorrectionViewModel,
    onStop: () -> Unit,
) {
    val running = session.state == RoomCorrectionState.PHONE_CHECK
    StepLayout(
        actions = {
            StepButtons(
                primary = if (session.checks.level == null) {
                    StepAction(
                        stringResource(Res.string.room_correction_check_start),
                        enabled = session.canMeasure && !session.phoneChecked && !state.busy,
                        onClick = viewModel::measure,
                    )
                } else {
                    // The same volume would be refused again.
                    StepAction(
                        stringResource(Res.string.room_correction_try_again),
                        enabled = session.canStartLevel && !session.phoneChecked && !state.busy,
                        onClick = viewModel::retryFromVolume,
                    )
                },
                secondary = StepAction(stringResource(Res.string.room_correction_stop), onClick = onStop),
            )
            ReservedHeight(
                shown = if (session.canContinueAnyway) 1 else 0,
                variants = listOf(
                    {},
                    {
                        TextButton(
                            onClick = viewModel::continueAnyway,
                            enabled = !state.busy,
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
            stringResource(Res.string.room_correction_phone_check),
            stringResource(Res.string.room_correction_check_intro),
        )
        CheckCard(
            Icons.Outlined.DoorFront,
            Res.string.room_correction_check_quiet,
            checkStatus(session.checks.quiet?.ok, running),
        )
        CheckCard(
            Icons.Outlined.Mic,
            Res.string.room_correction_check_microphone,
            checkStatus(session.checks.level?.ok, running),
        )
        CheckStage(session)
        SessionErrorCard(session)
        IssueCards(session.issues)
        MicrophoneCard(session, state, viewModel::reconnectMicrophone)
    }
}

private enum class CheckPhase { IDLE, NOISE, RUNNING, RESULT }

/** What the check does now, in a space as tall as its tallest content, so the page does not jump. */
@Composable
private fun CheckStage(session: RoomCorrectionSession) {
    val running = session.state == RoomCorrectionState.PHONE_CHECK
    val advice = session.checks.level?.hint?.let { VOLUME_ADVICE[it] }
    val stage = when {
        running && session.checks.quietLive != null -> CheckPhase.NOISE
        running -> CheckPhase.RUNNING
        advice != null || session.canContinueAnyway -> CheckPhase.RESULT
        else -> CheckPhase.IDLE
    }
    val centered = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
    ReservedHeight(
        shown = stage.ordinal,
        variants = listOf(
            { StageText(stringResource(Res.string.room_correction_check_idle), centered) },
            { RoomNoise(session.checks.quietLive, session.capture?.levelDbfs, session.progress?.secondsLeft) },
            {
                TimedPhase(
                    stringResource(Res.string.room_correction_check_running_hint),
                    session.progress?.secondsLeft,
                ) { FractionBar(session.progress?.fraction?.toFloat()) }
            },
            {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    advice?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
                    if (session.canContinueAnyway) {
                        Text(
                            stringResource(Res.string.room_correction_check_continue_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
        ),
    )
}

@Composable
private fun StageText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth(),
    )
}

/** The room's noise while the quiet check records, with the quiet enough mark once an earlier check gives one. */
@Composable
private fun RoomNoise(live: RoomCorrectionSession.QuietLive?, levelDbfs: Double?, secondsLeft: Int?) {
    val limit = live?.limitDbfs
    TimedPhase(
        stringResource(
            if (limit == null) Res.string.room_correction_quiet_measuring else Res.string.room_correction_quiet_measuring_mark,
        ),
        secondsLeft,
    ) {
        val loud = levelDbfs != null && limit != null && levelDbfs > limit
        LevelMeter(
            fraction = levelDbfs?.let(::noiseFraction) ?: 0f,
            color = if (loud) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            description = levelDbfs?.let {
                stringResource(Res.string.room_correction_room_noise_level, it.roundToInt())
            }
                .orEmpty(),
            mark = limit?.let(::noiseFraction),
        )
    }
}

private fun noiseFraction(dbfs: Double): Float =
    ((dbfs - NOISE_FLOOR_DBFS) / (NOISE_TOP_DBFS - NOISE_FLOOR_DBFS)).toFloat()

private const val NOISE_FLOOR_DBFS = -90.0
private const val NOISE_TOP_DBFS = -20.0

private enum class CheckStatus(val label: StringResource) {
    PENDING(Res.string.room_correction_check_pending),
    RUNNING(Res.string.room_correction_check_running),
    OK(Res.string.room_correction_check_ok),
    FAILED(Res.string.room_correction_check_failed),
}

private fun checkStatus(ok: Boolean?, running: Boolean): CheckStatus = when {
    running -> CheckStatus.RUNNING
    ok == null -> CheckStatus.PENDING
    ok -> CheckStatus.OK
    else -> CheckStatus.FAILED
}

/** A check with its [picture] and [title], and its [status] in a line of its own. */
@Composable
private fun CheckCard(picture: ImageVector, title: StringResource, status: CheckStatus) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
    ) {
        Row(
            Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PictureTile { IntroIcon(picture) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(status.label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = when (status) {
                        CheckStatus.OK -> colors.primary
                        CheckStatus.FAILED -> colors.error
                        else -> colors.onSurfaceVariant
                    },
                    maxLines = 1,
                )
            }
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                when (status) {
                    CheckStatus.RUNNING -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    CheckStatus.PENDING -> Icon(
                        Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = colors.outline,
                    )

                    CheckStatus.OK -> Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = colors.primary)
                    CheckStatus.FAILED -> Icon(Icons.Outlined.Cancel, contentDescription = null, tint = colors.error)
                }
            }
        }
    }
}

private val VOLUME_ADVICE = mapOf(
    "too_loud" to Res.string.room_correction_test_volume_advice_lower,
    "too_quiet" to Res.string.room_correction_test_volume_advice_raise,
)
