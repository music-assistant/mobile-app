package io.music_assistant.client.ui.compose.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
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
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import io.music_assistant.client.ui.compose.ScreenSemantics
import io.music_assistant.client.ui.compose.common.DisplayString
import io.music_assistant.client.ui.compose.common.LocalGrantedScopes
import io.music_assistant.client.ui.compose.common.clearFocusOnScroll
import io.music_assistant.client.ui.compose.common.toDisplayString
import io.music_assistant.client.ui.compose.settings.sections.AboutSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.CarSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.ConnectionSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.InterfaceSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.LogsSection
import io.music_assistant.client.ui.compose.settings.sections.MiscSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.SendspinSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.TapSettingsSection
import io.music_assistant.client.ui.theme.ThemeViewModel
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.common_back
import musicassistantclient.composeapp.generated.resources.nav_settings
import musicassistantclient.composeapp.generated.resources.settings_about
import musicassistantclient.composeapp.generated.resources.settings_about_subtitle
import musicassistantclient.composeapp.generated.resources.settings_car
import musicassistantclient.composeapp.generated.resources.settings_car_subtitle
import musicassistantclient.composeapp.generated.resources.settings_connection
import musicassistantclient.composeapp.generated.resources.settings_connection_subtitle
import musicassistantclient.composeapp.generated.resources.settings_interface
import musicassistantclient.composeapp.generated.resources.settings_interface_subtitle
import musicassistantclient.composeapp.generated.resources.settings_local_player
import musicassistantclient.composeapp.generated.resources.settings_local_player_subtitle
import musicassistantclient.composeapp.generated.resources.settings_logs
import musicassistantclient.composeapp.generated.resources.settings_logs_subtitle
import musicassistantclient.composeapp.generated.resources.settings_tap
import musicassistantclient.composeapp.generated.resources.settings_tap_subtitle
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun SettingsNavRoot(onBack: () -> Unit) {
    val viewModel = koinViewModel<SettingsViewModel>()
    val themeViewModel = koinViewModel<ThemeViewModel>()
    val sendspinSettingsViewModel = koinViewModel<SendspinSettingsViewModel>()
    val sendspinEnabled by sendspinSettingsViewModel.enabled.collectAsStateWithLifecycle()

    val backStack = Nav.rememberBackStack()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        (backStack.last() as? Nav)?.title?.string()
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
                entry<Nav.Root> {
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

                entry<Nav.About> {
                    SettingsScreen(contentPadding = contentPadding) {
                        AboutSettingsSection()
                    }
                }

                entry<Nav.Connection> {
                    SettingsScreen(contentPadding = contentPadding) {
                        ConnectionSettingsSection(viewModel)
                    }
                }

                entry<Nav.Sendspin> {
                    SettingsScreen(contentPadding = contentPadding) {
                        SendspinSettingsSection(sendspinSettingsViewModel)
                    }
                }

                entry<Nav.Car> {
                    SettingsScreen(contentPadding = contentPadding) {
                        CarSettingsSection()
                    }
                }

                entry<Nav.Interface> {
                    SettingsScreen(contentPadding = contentPadding) {
                        InterfaceSettingsSection(themeViewModel)
                        MiscSettingsSection(viewModel)
                    }
                }

                entry<Nav.Tap> {
                    SettingsScreen(contentPadding = contentPadding) {
                        TapSettingsSection()
                    }
                }

                entry<Nav.Logs> {
                    SettingsScreen(contentPadding = contentPadding) {
                        LogsSection(showTitle = false)
                    }
                }
            },
        )
    }
}

@Composable
private fun SettingsMenuScreen(
    showCarSettings: Boolean,
    showTapSettings: Boolean,
    navigateTo: (Nav) -> Unit,
    contentPadding: PaddingValues,
) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(contentPadding + PaddingValues(horizontal = 16.dp)),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsItem(
                stringResource(Res.string.settings_connection),
                subtitle = stringResource(Res.string.settings_connection_subtitle),
                icon = Icons.Default.Lan,
                onClick = { navigateTo(Nav.Connection) },
            )

            SettingsItem(
                stringResource(Res.string.settings_local_player),
                subtitle = stringResource(Res.string.settings_local_player_subtitle),
                icon = Icons.Default.Tune,
                onClick = { navigateTo(Nav.Sendspin) },
            )

            if (showCarSettings) {
                SettingsItem(
                    stringResource(Res.string.settings_car),
                    subtitle =  stringResource(Res.string.settings_car_subtitle),
                    icon = Icons.Default.DirectionsCar,
                    onClick = { navigateTo(Nav.Car) },
                )
            }

            SettingsItem(
                stringResource(Res.string.settings_interface),
                subtitle =  stringResource(Res.string.settings_interface_subtitle),
                icon = Icons.Default.Palette,
                onClick = { navigateTo(Nav.Interface) },
            )

            if (showTapSettings) {
                SettingsItem(
                    stringResource(Res.string.settings_tap),
                    subtitle = stringResource(Res.string.settings_tap_subtitle),
                    icon = Icons.Default.TouchApp,
                    onClick = { navigateTo(Nav.Tap) },
                )
            }

            SettingsItem(
                stringResource(Res.string.settings_about),
                subtitle =  stringResource(Res.string.settings_about_subtitle),
                icon = Icons.Default.Info,
                onClick = { navigateTo(Nav.About) },
            )

            SettingsItem(
                stringResource(Res.string.settings_logs),
                subtitle =  stringResource(Res.string.settings_logs_subtitle),
                icon = Icons.Default.History,
                onClick = { navigateTo(Nav.Logs) },
            )
        }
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

private sealed interface Nav : NavKey {
    val title: DisplayString

    @Serializable
    data object Root : Nav {
        override val title: DisplayString = Res.string.nav_settings.toDisplayString()
    }

    @Serializable
    data object About : Nav {
        override val title: DisplayString = Res.string.settings_about.toDisplayString()
    }

    @Serializable
    data object Connection : Nav {
        override val title: DisplayString = Res.string.settings_connection.toDisplayString()
    }

    @Serializable
    data object Sendspin : Nav {
        override val title: DisplayString = Res.string.settings_local_player.toDisplayString()
    }

    @Serializable
    data object Car : Nav {
        override val title: DisplayString = Res.string.settings_car.toDisplayString()
    }

    @Serializable
    data object Interface : Nav {
        override val title: DisplayString = Res.string.settings_interface.toDisplayString()
    }

    @Serializable
    data object Tap : Nav {
        override val title: DisplayString = Res.string.settings_tap.toDisplayString()
    }

    @Serializable
    data object Logs : Nav {
        override val title: DisplayString = Res.string.settings_logs.toDisplayString()
    }

    companion object {
        @Composable
        fun rememberBackStack(): NavBackStack<NavKey> {
            return rememberNavBackStack(
                SavedStateConfiguration(
                    from = SavedStateConfiguration.DEFAULT,
                    builderAction = {
                        serializersModule = SerializersModule {
                            polymorphic(NavKey::class) {
                                subclass(Root::class, Root.serializer())
                                subclass(About::class, About.serializer())
                                subclass(Connection::class, Connection.serializer())
                                subclass(Sendspin::class, Sendspin.serializer())
                                subclass(Car::class, Car.serializer())
                                subclass(Interface::class, Interface.serializer())
                                subclass(Tap::class, Tap.serializer())
                                subclass(Logs::class, Logs.serializer())
                            }
                        }
                    },
                ),
                Root,
            )
        }
    }
}
