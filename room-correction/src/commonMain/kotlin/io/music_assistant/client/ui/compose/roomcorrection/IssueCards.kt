package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_measure_again
import org.jetbrains.compose.resources.stringResource

/**
 * One card for each of [issues], a note for an info issue. [room] and [canSetVolume] pick the texts that depend on
 * them. [onMeasureAgain] adds one button below the last note that advises to measure a kept spot again.
 */
@Composable
internal fun IssueCards(
    issues: List<RoomCorrectionSession.Issue>,
    room: Boolean = false,
    canSetVolume: Boolean = true,
    onMeasureAgain: (() -> Unit)? = null,
) {
    // Only the texts that name a speaker differ per speaker.
    val shown = issues.distinctBy { issueText(it, room, canSetVolume) to it.severity }
    val advisesAgain = shown.lastOrNull { it.code == PHONE_UNSTEADY || it.code == SPEAKER_CHANGED }
    shown.forEach { issue ->
        val text = issueString(issueText(issue, room, canSetVolume))
        if (issue.severity == SEVERITY_INFO) {
            NoticeCard(text, Icons.Outlined.Info, NoticeTone.INFO)
        } else {
            NoticeCard(text, Icons.Outlined.ReportProblem, NoticeTone.WARNING)
        }
        onMeasureAgain?.takeIf { issue === advisesAgain }?.let {
            OutlinedButton(onClick = it, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.room_correction_measure_again))
            }
        }
    }
}

@Composable
internal fun issueString(text: IssueText): String {
    val args = text.args.map { arg ->
        when (arg) {
            is IssueArg.Speaker -> speakerName(arg.channel)
            is IssueArg.Band -> stringResource(arg.name)
            is IssueArg.Frequency -> formatFrequency(roundToTwoDigits(arg.hz))
            is IssueArg.Spot -> arg.number
        }
    }
    return when (args.size) {
        0 -> stringResource(text.resource)
        1 -> stringResource(text.resource, args[0])
        else -> stringResource(text.resource, args[0], args[1])
    }
}
