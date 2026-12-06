package io.music_assistant.client.ui.compose.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import io.music_assistant.client.ui.compose.ScreenSemantics
import io.music_assistant.client.ui.compose.common.clearFocusOnScroll
import io.music_assistant.client.ui.compose.settings.screens.SettingsMenuScreen
import io.music_assistant.client.ui.compose.settings.sections.AboutSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.CarSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.ConnectionSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.InterfaceSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.LogsSection
import io.music_assistant.client.ui.compose.settings.sections.MiscSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.SendspinSettingsSection
import io.music_assistant.client.ui.theme.ThemeViewModel
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.common_back
import musicassistantclient.composeapp.generated.resources.nav_settings
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun SettingsNavRoot(onBack: () -> Unit) {
    val viewModel = koinViewModel<SettingsViewModel>()
    val themeViewModel = koinViewModel<ThemeViewModel>()
    val sendspinSettingsViewModel = koinViewModel<SendspinSettingsViewModel>()
    val sendspinEnabled by sendspinSettingsViewModel.enabled.collectAsStateWithLifecycle()

    val backStack = SettingsNav.rememberBackStack()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        (backStack.last() as? SettingsNav)?.title?.string()
                            ?: stringResource(Res.string.nav_settings),
                        modifier = Modifier.testTag(ScreenSemantics.TITLE_TAG),
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (backStack.size > 1) {
                                backStack.removeLastOrNull()
                            } else {
                                onBack()
                            }
                        },
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            stringResource(Res.string.common_back),
                        )
                    }
                },
            )
        },
    ) { contentPadding ->
        NavDisplay(
            backStack = backStack,
            entryProvider = entryProvider {
                entry<SettingsNav.Root> {
                    SettingsMenuScreen(
                        // Car options route to the local player — only meaningful when
                        // it's reachable (authenticated) and enabled.
                        showCarSettings = sendspinEnabled,
                        navigateTo = { backStack.add(it) },
                        contentPadding = contentPadding,
                    )
                }

                entry<SettingsNav.About> {
                    SettingsScreen(contentPadding = contentPadding) {
                        AboutSettingsSection()
                    }
                }

                entry<SettingsNav.Connection> {
                    SettingsScreen(contentPadding = contentPadding) {
                        ConnectionSettingsSection(viewModel)
                    }
                }

                entry<SettingsNav.Sendspin> {
                    SettingsScreen(contentPadding = contentPadding) {
                        SendspinSettingsSection(sendspinSettingsViewModel)
                    }
                }

                entry<SettingsNav.Car> {
                    SettingsScreen(contentPadding = contentPadding) {
                        CarSettingsSection()
                    }
                }

                entry<SettingsNav.Interface> {
                    SettingsScreen(contentPadding = contentPadding) {
                        InterfaceSettingsSection(themeViewModel)
                        MiscSettingsSection(viewModel)
                    }
                }

                entry<SettingsNav.Logs> {
                    SettingsScreen(contentPadding = contentPadding) {
                        LogsSection(showTitle = false)
                    }
                }
            },
        )
    }
}

@Composable
private fun SettingsScreen(
    contentPadding: PaddingValues,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .clearFocusOnScroll() // Close keyboard when scrolling
                .verticalScroll(rememberScrollState())
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            content()
        }
    }
}
