package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.data.roomcorrection.RoomCorrectionLink
import io.music_assistant.client.nav.BackHandler
import io.music_assistant.client.ui.utils.rememberMicrophonePermission
import kotlinx.coroutines.launch
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_action
import musicassistantclient.room_correction.generated.resources.room_correction_cancel
import musicassistantclient.room_correction.generated.resources.room_correction_confirm_server
import musicassistantclient.room_correction.generated.resources.room_correction_confirm_server_address
import musicassistantclient.room_correction.generated.resources.room_correction_confirm_start
import musicassistantclient.room_correction.generated.resources.room_correction_confirm_title
import musicassistantclient.room_correction.generated.resources.room_correction_done
import musicassistantclient.room_correction.generated.resources.room_correction_join_confirm
import musicassistantclient.room_correction.generated.resources.room_correction_join_taking_over
import musicassistantclient.room_correction.generated.resources.room_correction_join_text
import musicassistantclient.room_correction.generated.resources.room_correction_join_title
import musicassistantclient.room_correction.generated.resources.room_correction_link_loading
import musicassistantclient.room_correction.generated.resources.room_correction_mic_denied
import musicassistantclient.room_correction.generated.resources.room_correction_open_settings
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** What a room correction [link] opens, which [onOpen] opens once the user confirms it. */
@Composable
internal fun RoomCorrectionLinkScreen(
    link: RoomCorrectionLink,
    onOpen: (playerId: String, playerName: String, opening: RoomCorrectionLink?) -> Unit,
    onLink: (RoomCorrectionLink) -> Unit,
    onClose: () -> Unit,
) {
    val viewModel = koinViewModel<RoomCorrectionLinkViewModel> { parametersOf(link) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val target = state.target
    val permission = rememberMicrophonePermission()
    var refused by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(target) {
        target?.takeIf { it.opening == null }?.let { onOpen(it.playerId, it.playerName, null) }
    }
    BackHandler(onBack = onClose)
    FollowRoomCorrectionLinks(session = null, onOpen = onLink)

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            RoomCorrectionTopBar(title = stringResource(Res.string.room_correction_action), subtitle = null, onClose)
            val error = state.error
            val cancel = StepAction(stringResource(Res.string.room_correction_cancel), onClick = onClose)
            when {
                error != null -> StepLayout(actions = {
                    StepButtons(
                        primary = StepAction(stringResource(Res.string.room_correction_done), onClick = onClose),
                    )
                }) {
                    NoticeCard(errorText(error), Icons.Outlined.ErrorOutline, NoticeTone.ERROR)
                }

                target?.opening == null -> StepLayout(actions = { StepButtons(primary = null, secondary = cancel) }) {
                    CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                    if (state.slow) {
                        Text(
                            stringResource(Res.string.room_correction_link_loading),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        )
                    }
                }

                else -> {
                    val joining = target.opening is RoomCorrectionLink.Session
                    StepLayout(actions = {
                        StepButtons(
                            primary = StepAction(
                                stringResource(
                                    if (joining) Res.string.room_correction_join_confirm else Res.string.room_correction_confirm_start,
                                ),
                            ) {
                                scope.launch {
                                    // Joining records on this phone at once, so it asks for the microphone first.
                                    val granted = !joining || permission.isGranted() || permission.request()
                                    refused = !granted
                                    if (granted) onOpen(target.playerId, target.playerName, target.opening)
                                }
                            },
                            secondary = if (refused) {
                                StepAction(
                                    stringResource(Res.string.room_correction_open_settings),
                                    onClick = permission::openSettings,
                                )
                            } else {
                                cancel
                            },
                        )
                    }) {
                        if (joining) {
                            StepTitle(
                                stringResource(Res.string.room_correction_join_title),
                                stringResource(Res.string.room_correction_join_text, target.playerName),
                            )
                        } else {
                            StepTitle(stringResource(Res.string.room_correction_confirm_title, target.playerName))
                        }
                        serverText(state.server, state.address)?.let { InfoRow(Icons.Outlined.Dns, it) }
                        if (refused) {
                            Text(
                                stringResource(Res.string.room_correction_mic_denied),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        if (target.takingOver) {
                            NoticeCard(
                                stringResource(Res.string.room_correction_join_taking_over),
                                Icons.Outlined.Mic,
                                NoticeTone.WARNING,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun serverText(name: String?, address: String?): String? = when {
    name != null && address != null -> stringResource(Res.string.room_correction_confirm_server_address, name, address)
    else -> (name ?: address)?.let { stringResource(Res.string.room_correction_confirm_server, it) }
}
