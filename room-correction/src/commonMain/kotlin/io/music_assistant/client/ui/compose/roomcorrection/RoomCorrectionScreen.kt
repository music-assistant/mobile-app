package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.ui.utils.ToastDuration
import io.music_assistant.client.ui.utils.ToastHost
import io.music_assistant.client.ui.utils.rememberToastState
import musicassistantclient.room_correction.generated.resources.Res
import musicassistantclient.room_correction.generated.resources.room_correction_action
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
public fun RoomCorrectionScreen(playerId: String, playerName: String, onClose: () -> Unit) {
    val profilesViewModel = koinViewModel<RoomCorrectionProfilesViewModel> { parametersOf(playerId) }
    val profilesState by profilesViewModel.state.collectAsStateWithLifecycle()
    val toastState = rememberToastState()
    val error = profilesState.error?.let { errorText(it) }
    LaunchedEffect(error) { error?.let { toastState.showToast(it, ToastDuration.LONG) } }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Column(Modifier.fillMaxSize()) {
                RoomCorrectionTopBar(
                    title = stringResource(Res.string.room_correction_action),
                    subtitle = playerName,
                    experimental = true,
                    onClose = onClose,
                )
                ProfilesStep(profilesState, playerName, profilesViewModel)
            }
            ToastHost(toastState)
        }
    }
}
