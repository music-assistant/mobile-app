package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.runtime.Composable
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import org.jetbrains.compose.resources.stringResource

/** One card for each of [issues]. */
@Composable
internal fun IssueCards(issues: List<RoomCorrectionSession.Issue>) {
    // Only the texts that name a speaker differ per speaker.
    issues.map(::issueText).distinct().forEach { text ->
        NoticeCard(issueString(text), Icons.Outlined.ReportProblem, NoticeTone.WARNING)
    }
}

@Composable
internal fun issueString(text: IssueText): String {
    val args = text.args.map { arg ->
        when (arg) {
            is IssueArg.Speaker -> speakerName(arg.channel)
            is IssueArg.Band -> stringResource(arg.name)
        }
    }
    return when (args.size) {
        0 -> stringResource(text.resource)
        1 -> stringResource(text.resource, args[0])
        else -> stringResource(text.resource, args[0], args[1])
    }
}
