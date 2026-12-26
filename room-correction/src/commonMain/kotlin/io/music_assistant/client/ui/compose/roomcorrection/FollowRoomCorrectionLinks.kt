package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.roomcorrection.RoomCorrectionLink
import io.music_assistant.client.data.roomcorrection.RoomCorrectionLinks
import io.music_assistant.client.data.roomcorrection.measuring
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_discard_text_adjust
import musicassistantclient.room_correction.generated.resources.room_correction_discard_title_adjust
import musicassistantclient.room_correction.generated.resources.room_correction_link_open
import musicassistantclient.room_correction.generated.resources.room_correction_link_replace_text
import musicassistantclient.room_correction.generated.resources.room_correction_link_replace_title
import musicassistantclient.room_correction.generated.resources.room_correction_stay_here
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * Opens with [onOpen] each room correction link that arrives while this screen shows, and asks first when it would
 * stop the measurement [session] or drop the [unsavedChanges] to a saved correction.
 */
@Composable
internal fun FollowRoomCorrectionLinks(
    session: RoomCorrectionSession?,
    onOpen: (RoomCorrectionLink) -> Unit,
    modifier: Modifier = Modifier,
    unsavedChanges: () -> Boolean = { false },
) {
    val bus = koinInject<RoomCorrectionLinks>()
    val pending by bus.pending.collectAsStateWithLifecycle()
    val link = pending ?: return
    when (val choice = linkChoice(link, session, unsavedChanges())) {
        LinkChoice.KEEP -> LaunchedEffect(link) { bus.consume(link) }
        LinkChoice.OPEN -> LaunchedEffect(link) {
            bus.consume(link)
            onOpen(link)
        }

        LinkChoice.ASK, LinkChoice.ASK_DISCARD -> ConfirmationDialog(
            title = stringResource(
                if (choice == LinkChoice.ASK) {
                    Res.string.room_correction_link_replace_title
                } else {
                    Res.string.room_correction_discard_title_adjust
                },
            ),
            message = stringResource(
                if (choice == LinkChoice.ASK) {
                    Res.string.room_correction_link_replace_text
                } else {
                    Res.string.room_correction_discard_text_adjust
                },
            ),
            confirmLabel = stringResource(Res.string.room_correction_link_open),
            onConfirm = {
                bus.consume(link)
                onOpen(link)
            },
            onDismiss = { bus.consume(link) },
            modifier = modifier,
            dismissLabel = stringResource(Res.string.room_correction_stay_here),
        )
    }
}

internal enum class LinkChoice { KEEP, OPEN, ASK, ASK_DISCARD }

/** Keeps a link to the shown session, and asks before one that stops a measurement or drops [unsavedChanges]. */
internal fun linkChoice(
    link: RoomCorrectionLink,
    session: RoomCorrectionSession?,
    unsavedChanges: Boolean = false,
): LinkChoice = when {
    session?.measuring != true && !unsavedChanges -> LinkChoice.OPEN
    link is RoomCorrectionLink.Session && link.sessionId == session?.sessionId -> LinkChoice.KEEP
    unsavedChanges -> LinkChoice.ASK_DISCARD
    else -> LinkChoice.ASK
}
