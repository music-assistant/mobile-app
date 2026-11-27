package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.runtime.Composable
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession

/** The error of a step that can run again. */
@Composable
internal fun SessionErrorCard(session: RoomCorrectionSession) {
    session.error?.let { NoticeCard(errorText(it), Icons.Outlined.ErrorOutline, NoticeTone.ERROR) }
}
