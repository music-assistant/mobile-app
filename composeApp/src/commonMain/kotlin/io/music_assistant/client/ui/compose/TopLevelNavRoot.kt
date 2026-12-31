package io.music_assistant.client.ui.compose

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.DialogSceneStrategy
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.auth.AuthState
import io.music_assistant.client.auth.AuthenticationManager
import io.music_assistant.client.connection.ServerSwitcher
import io.music_assistant.client.nav.SingleItemBackStack
import io.music_assistant.client.ui.compose.common.AutoLoginSplash
import io.music_assistant.client.ui.compose.common.ConnectionStatusOverlay
import io.music_assistant.client.ui.compose.common.ServerSwitchDialog
import io.music_assistant.client.ui.compose.nav.exitApp
import io.music_assistant.client.ui.compose.settings.ConnectScreen
import io.music_assistant.client.utils.AuthProcessState
import io.music_assistant.client.utils.BottomSheetSceneStrategy
import io.music_assistant.client.utils.SessionOrigin
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.origin
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import org.koin.compose.koinInject

@Composable
fun TopLevelNavRoot(modifier: Modifier = Modifier) {
    val serviceClient: ServiceClient = koinInject()
    val authManager: AuthenticationManager = koinInject()
    val serverSwitcher: ServerSwitcher = koinInject()
    val sessionState by serviceClient.sessionState.collectAsStateWithLifecycle()
    val backStack = SingleItemBackStack(
        rememberNavBackStack(
            SavedStateConfiguration(
                from = SavedStateConfiguration.DEFAULT,
                builderAction = {
                    serializersModule = SerializersModule {
                        polymorphic(NavKey::class) {
                            subclass(Nav.Connected::class, Nav.Connected.serializer())
                            subclass(Nav.Connect::class, Nav.Connect.serializer())
                        }
                    }
                },
            ),
            Nav.Connect,
        ),
    )

    // Backstack: navigate according to the session state.
    LaunchedEffect(sessionState) {
        when (val s = sessionState) {
            is SessionState.Reconnecting -> {
                // Preserve current screen during reconnection - don't navigate
            }

            is SessionState.Disconnected -> {
                if (sessionState is SessionState.Disconnected.Backgrounded) {
                    // Backgrounded — preserve current screen for instant foreground reconnect
                } else {
                    // Navigate to Connect for all other disconnected states
                    // This includes: ByUser, Initial, NoServerData, and Error (max attempts reached)
                    backStack.replace(Nav.Connect)
                }
            }

            is SessionState.Connected -> {
                val origin = s.origin()
                if (s.authProcessState is AuthProcessState.Failed || origin == null) {
                    backStack.replace(Nav.Connect)
                } else {
                    backStack.replace(Nav.Connected(origin))
                }
            }

            is SessionState.Connecting -> {
                /* Do nothing */
            }
        }
    }

    val bottomSheetStrategy = remember { BottomSheetSceneStrategy<NavKey>() }
    val dialogStrategy = remember { DialogSceneStrategy<NavKey>() }

    Box(modifier = modifier) {
        // Main navigation content
        NavDisplay(
            modifier = Modifier.fillMaxSize(),
            backStack = backStack.backstack,
            sceneStrategies = listOf(bottomSheetStrategy, dialogStrategy),
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(
                    rememberSaveableStateHolder(),
                ),
                // The ViewModels of a screen live with its entry. A new session replaces the
                // Main entry, so the screens load the data of the new server instead of
                // showing the rows and lists of the old one.
                rememberViewModelStoreNavEntryDecorator(),
            ),
            // Workaround for CMP 1.10.3 iOS crash: LazyLayout measured inside
            // AnimatedContent + CupertinoOverscroll trips a SubcomposeLayout
            // precondition on first frame. Disabling transitions removes the
            // animating measure path.
            transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
            popTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
            predictivePopTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
            entryProvider = entryProvider {
                entry<Nav.Connect> {
                    ConnectScreen(
                        onExitApp = {
                            exitApp()
                        },
                    )
                }

                entry<Nav.Connected> {
                    ConnectedNavRoot()
                }
            },
        )

        // Reconnection banner (overlays at top, doesn't shrink content) or modal dialog
        ConnectionStatusOverlay(
            modifier = Modifier.align(Alignment.TopCenter),
        )

        // A switch to a known server moves through Connect to Main; the dialog covers that.
        val switchingTo by serverSwitcher.switching.collectAsStateWithLifecycle()
        ServerSwitchDialog(serverName = switchingTo, onCancel = serverSwitcher::cancel)

        // Cold-launch splash overlay during silent auto-login. Starts hidden; the splash
        // LaunchedEffect below turns it on during the launch phase. Once the launch ends —
        // auth resolved, connection error, or the user cancels — splashDismissed latches it
        // off so it never reappears within this composable's lifetime.
        var splashVisible by remember { mutableStateOf(false) }
        var splashDismissed by remember { mutableStateOf(false) }
        // Splash: visible during the cold-launch auto-login, hidden once the Connected entry is
        // on top of the backstack or the launch fails, and latched off after that. Keyed on the
        // top of the backstack as well, so the splash never uncovers the Connect screen while the
        // NavDisplay is still catching up with the backstack change.
        val topKey = backStack.backstack.lastOrNull()
        LaunchedEffect(sessionState, topKey) {
            if (splashDismissed) return@LaunchedEffect
            val ended = topKey is Nav.Connected ||
                    (sessionState as? SessionState.Connected)?.authProcessState is AuthProcessState.Failed ||
                    sessionState is SessionState.Disconnected.Error ||
                    sessionState is SessionState.Disconnected.ByUser ||
                    sessionState is SessionState.Disconnected.NoServerData
            if (ended) {
                splashDismissed = true
                splashVisible = false
            } else {
                splashVisible = authManager.willAutoLoginOnLaunch && when (sessionState) {
                    is SessionState.Disconnected.Initial,
                    is SessionState.Connecting,
                    is SessionState.Connected,
                    -> true

                    else -> false
                }
            }
        }

        // A browser sign-in that is refused during the launch leaves the session waiting for a
        // sign-in, which is no terminal state above. The Connect screen shows the reason.
        val authState by authManager.authState.collectAsStateWithLifecycle()
        val launchSignInRefused = splashVisible && authState is AuthState.Error &&
                (sessionState as? SessionState.Connected)?.authProcessState == AuthProcessState.NotStarted
        LaunchedEffect(launchSignInRefused) {
            if (launchSignInRefused) {
                backStack.replace(Nav.Connect)
                splashDismissed = true
                splashVisible = false
            }
        }

        // Auto-login splash — drawn last so it covers the banner during the splash window.
        AutoLoginSplash(
            visible = splashVisible,
            onCancel = {
                // Tear down transport (cancels any in-flight `client/auth`) and latch the
                // splash off so a later reconnect doesn't bring it back.
                serviceClient.disconnectByUser()
                splashDismissed = true
                splashVisible = false
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private sealed interface Nav : NavKey {
    @Serializable
    data class Connected(val origin: SessionOrigin) : Nav

    @Serializable
    data object Connect : Nav
}
