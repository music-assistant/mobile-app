package io.music_assistant.client.ui.compose.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import io.music_assistant.client.nav.BackHandler
import io.music_assistant.client.ui.compose.common.DisplayString
import io.music_assistant.client.ui.compose.common.clearFocusOnScroll
import io.music_assistant.client.ui.compose.common.toDisplayString
import io.music_assistant.client.ui.compose.nav.TopBarLayout
import io.music_assistant.client.ui.compose.settings.sections.AboutSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.CarSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.ConnectionSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.InterfaceSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.LogsSection
import io.music_assistant.client.ui.compose.settings.sections.MiscSettingsSection
import io.music_assistant.client.ui.compose.settings.sections.SendspinSettingsSection
import io.music_assistant.client.ui.theme.ThemeSetting
import io.music_assistant.client.ui.theme.ThemeViewModel
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.common_back
import musicassistantclient.composeapp.generated.resources.nav_settings
import musicassistantclient.composeapp.generated.resources.settings_about
import musicassistantclient.composeapp.generated.resources.settings_car
import musicassistantclient.composeapp.generated.resources.settings_connection
import musicassistantclient.composeapp.generated.resources.settings_interface
import musicassistantclient.composeapp.generated.resources.settings_local_player
import musicassistantclient.composeapp.generated.resources.settings_logs
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun SettingsScreen(goHome: () -> Unit) {
    val viewModel = koinViewModel<SettingsViewModel>()
    val themeViewModel = koinViewModel<ThemeViewModel>()
    val theme = themeViewModel.theme.collectAsStateWithLifecycle(ThemeSetting.FollowSystem)
    val sendspinSettingsViewModel = koinViewModel<SendspinSettingsViewModel>()
    val sendspinEnabled by sendspinSettingsViewModel.enabled.collectAsStateWithLifecycle()

    BackHandler(enabled = true) {
        goHome()
    }

    val backStack = Nav.rememberBackStack()

    TopBarLayout(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        (backStack.last() as? Nav)?.title?.string()
                            ?: stringResource(Res.string.nav_settings),
                    )
                },
                actions = {
                    ThemeChooser(
                        modifier = Modifier.padding(end = 16.dp),
                        currentTheme = theme.value,
                    ) { changedTheme ->
                        themeViewModel.switchTheme(changedTheme)
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (backStack.size > 1) {
                                backStack.removeLastOrNull()
                            } else {
                                goHome()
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
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clearFocusOnScroll()
                .verticalScroll(rememberScrollState())
                // Settings sits outside AdaptiveNavigationBarLayout, so nothing else reserves
                // the system nav bar; padding the scroll content keeps the last item reachable.
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            NavDisplay(
                modifier = Modifier.fillMaxSize(),
                backStack = backStack,
                entryProvider = entryProvider {
                    entry<Nav.Root> {
                        Column {
                            SettingsItem(
                                stringResource(Res.string.settings_connection),
                                onClick = { backStack.add(Nav.Connection) },
                            )

                            SettingsItem(
                                stringResource(Res.string.settings_local_player),
                                onClick = { backStack.add(Nav.Sendspin) },
                            )

                            // Car options route to the local player — only meaningful when
                            // it's reachable (authenticated) and enabled.
                            if (sendspinEnabled) {
                                SettingsItem(
                                    stringResource(Res.string.settings_car),
                                    onClick = { backStack.add(Nav.Car) },
                                )
                            }

                            SettingsItem(
                                stringResource(Res.string.settings_interface),
                                onClick = { backStack.add(Nav.Interface) },
                            )

                            SettingsItem(
                                stringResource(Res.string.settings_about),
                                onClick = { backStack.add(Nav.About) },
                            )

                            SettingsItem(
                                stringResource(Res.string.settings_logs),
                                onClick = { backStack.add(Nav.Logs) },
                            )
                        }
                    }

                    entry<Nav.About> {
                        AboutSettingsSection()
                    }

                    entry<Nav.Connection> {
                        ConnectionSettingsSection(viewModel)
                    }

                    entry<Nav.Sendspin> {
                        SendspinSettingsSection(sendspinSettingsViewModel)
                    }

                    entry<Nav.Car> {
                        CarSettingsSection()
                    }

                    entry<Nav.Interface> {
                        InterfaceSettingsSection(themeViewModel)
                        MiscSettingsSection(viewModel)
                    }

                    entry<Nav.Logs> {
                        LogsSection()
                    }
                },
            )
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
