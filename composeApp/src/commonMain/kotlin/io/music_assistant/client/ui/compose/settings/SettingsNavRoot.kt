package io.music_assistant.client.ui.compose.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.music_assistant.client.settings.ui.SettingsNavDisplay
import io.music_assistant.client.ui.compose.ScreenSemantics
import io.music_assistant.client.ui.compose.common.LocalGrantedScopes
import io.music_assistant.client.ui.compose.settings.screens.AboutSettingsScreen
import io.music_assistant.client.ui.compose.settings.screens.CarSettingsScreen
import io.music_assistant.client.ui.compose.settings.screens.ConnectionSettingsScreen
import io.music_assistant.client.ui.compose.settings.screens.InterfaceSettingsScreen
import io.music_assistant.client.ui.compose.settings.screens.LogsSettingsScreen
import io.music_assistant.client.ui.compose.settings.screens.SendspinSettingsScreen
import io.music_assistant.client.ui.compose.settings.screens.SettingsMenuScreen
import io.music_assistant.client.ui.compose.settings.screens.TapSettingsScreen
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.common_back
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun SettingsNavRoot(
    onBack: () -> Unit,
    startAtSendspin: Boolean = false,
    onSendspinOnboardingDone: (() -> Unit)? = null,
) {
    val viewModel = koinViewModel<SettingsViewModel>()
    val sendspinSettingsViewModel = koinViewModel<SendspinSettingsViewModel>()
    val sendspinEnabled by sendspinSettingsViewModel.enabled.collectAsStateWithLifecycle()
    val onboarding = startAtSendspin && onSendspinOnboardingDone != null

    val backStack = key(startAtSendspin) {
        AppSettingsNav.rememberBackStack(
            initial = if (startAtSendspin) AppSettingsNav.Sendspin else AppSettingsNav.Root,
        )
    }
    SettingsNavDisplay(
        backStack = backStack,
        onBack = onBack,
        backContentDescription = stringResource(Res.string.common_back),
        title = { title ->
            Text(title, modifier = Modifier.testTag(ScreenSemantics.TITLE_TAG))
        },
    ) { contentPadding ->
        entry<AppSettingsNav.Root> {
            SettingsMenuScreen(
                // Car options route to the local player — only meaningful when
                // it's reachable (authenticated) and enabled.
                showCarSettings = sendspinEnabled,
                // A tap can only play for a user who may control queues.
                showTapSettings = LocalGrantedScopes.current.canControlQueues,
                navigateTo = { backStack.add(it) },
                contentPadding = contentPadding,
            )
        }

        entry<AppSettingsNav.About> {
            AboutSettingsScreen(contentPadding = contentPadding)
        }

        entry<AppSettingsNav.Connection> {
            ConnectionSettingsScreen(contentPadding = contentPadding, viewModel = viewModel)
        }

        entry<AppSettingsNav.Sendspin> {
            SendspinSettingsScreen(
                contentPadding = contentPadding,
                sendspinSettingsViewModel = sendspinSettingsViewModel,
                saveAlwaysEnabled = onboarding,
                onSaved = if (onboarding) onSendspinOnboardingDone else null,
            )
        }

        entry<AppSettingsNav.Car> {
            CarSettingsScreen(
                viewModel = koinViewModel(),
                contentPadding = contentPadding,
            )
        }

        entry<AppSettingsNav.Interface> {
            InterfaceSettingsScreen(
                contentPadding = contentPadding,
                themeViewModel = koinViewModel(),
                settingsViewModel = viewModel,
            )
        }

        entry<AppSettingsNav.Tap> {
            TapSettingsScreen(contentPadding = contentPadding)
        }

        entry<AppSettingsNav.Logs> {
            LogsSettingsScreen(contentPadding = contentPadding)
        }
    }
}
