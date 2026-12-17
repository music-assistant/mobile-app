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
import io.music_assistant.client.ui.compose.common.AutoLoginSplash
import io.music_assistant.client.ui.compose.common.ConnectionStatusOverlay
import io.music_assistant.client.ui.compose.common.ServerSwitchDialog
import io.music_assistant.client.ui.compose.nav.exitApp
import io.music_assistant.client.ui.compose.settings.ConnectScreen
import io.music_assistant.client.utils.AuthProcessState
import io.music_assistant.client.utils.BottomSheetSceneStrategy
import io.music_assistant.client.utils.DataConnectionState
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

    // Cold-launch splash overlay during silent auto-login. Once dismissed (auth resolved
    // or connection error), it never reappears within this composable's lifetime —
    // user-initiated reconnects and background→foreground transitions don't bring it back.
    var splashDismissed by remember { mutableStateOf(false) }
    val splashVisible = !splashDismissed &&
            authManager.willAutoLoginOnLaunch &&
            when (val s = sessionState) {
                SessionState.Disconnected.Initial -> true
                SessionState.Connecting -> true
                is SessionState.Connected ->
                    s.dataConnectionState !is DataConnectionState.Authenticated &&
                            s.authProcessState !is AuthProcessState.Failed

                else -> false
            }
    LaunchedEffect(sessionState) {
        val terminal = when (val s = sessionState) {
            is SessionState.Connected -> {
                s.dataConnectionState is DataConnectionState.Authenticated ||
                        s.authProcessState is AuthProcessState.Failed
            }

            is SessionState.Disconnected.Error,
            is SessionState.Disconnected.ByUser,
            is SessionState.Disconnected.NoServerData,
                -> true

            else -> false
        }
        if (terminal) splashDismissed = true
    }

    // Determine initial screen based on authentication state.
    //
    // If auto-login is going to run on this cold launch, bias the initial screen to Main
    // so the splash overlay covers Main while it loads. When auth resolves successfully
    // splash dismisses and the user lands directly on Main — without this bias the
    // transition-less NavDisplay (workaround for the iOS SubcomposeLayout crash) would
    // briefly flash Settings before the LaunchedEffect below navigates to Main.
    // Auto-login failure is also covered: splash stays up until terminal state, and the
    // LaunchedEffect below redirects Main → Settings in the same recomposition pass.
    val initialScreen = when {
        sessionState is SessionState.Connected &&
                (sessionState as SessionState.Connected).dataConnectionState is
                        DataConnectionState.Authenticated ->
            Nav.Connected((sessionState as SessionState.Connected).mainKey())

        authManager.willAutoLoginOnLaunch -> Nav.Connected(key = null)
        else -> Nav.Connect
    }

    val backStack = rememberNavBackStack(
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
        initialScreen,
    )

    // Monitor session state and navigate appropriately. The back stack is the only state:
    // the Main entry serves one connection (route + origin, [Nav.Main.key]), like the cache of
    // MainDataSource — a session on another connection replaces the entry, so its screens get
    // new ViewModels and a fresh nested nav stack. The entry of the launch has no key yet and
    // takes the first one.
    LaunchedEffect(sessionState) {
        when (sessionState) {
            is SessionState.Reconnecting -> {
                // Preserve current screen during reconnection - don't navigate
            }

            is SessionState.Disconnected -> {
                if (sessionState is SessionState.Disconnected.Backgrounded) {
                    // Backgrounded — preserve current screen for instant foreground reconnect
                } else {
                    // Navigate to Connect for all other disconnected states
                    // This includes: ByUser, Initial, NoServerData, and Error (max attempts reached)
                    if (backStack.last() !is Nav.Connect) {
                        backStack.clear()
                        backStack.add(Nav.Connect)
                    }
                }
            }

            is SessionState.Connected -> {
                val connectedState = sessionState as SessionState.Connected
                val authProcessState = connectedState.authProcessState

                when {
                    connectedState.dataConnectionState is DataConnectionState.Authenticated -> {
                        val key = connectedState.mainKey()
                        val top = backStack.last()
                        val serves = top is Nav.Connected && (top.key == null || top.key == key)
                        if (!serves) {
                            backStack.clear()
                            backStack.add(Nav.Connected(key))
                        }
                    }

                    authProcessState is AuthProcessState.LoggedOut || authProcessState is AuthProcessState.Failed -> {
                        if (backStack.last() !is Nav.Connect) {
                            backStack.clear()
                            backStack.add(Nav.Connect)
                        }
                    }
                }
            }

            is SessionState.Connecting -> {
                /* Do nothing */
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
            backStack.clear()
            backStack.add(Nav.Connect)
            splashDismissed = true
        }
    }

    val bottomSheetStrategy = remember { BottomSheetSceneStrategy<NavKey>() }
    val dialogStrategy = remember { DialogSceneStrategy<NavKey>() }

    Box(modifier = modifier) {
        // Main navigation content
        NavDisplay(
            modifier = Modifier.fillMaxSize(),
            backStack = backStack,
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

        // Auto-login splash — drawn last so it covers the banner during the splash window.
        AutoLoginSplash(
            visible = splashVisible,
            onCancel = {
                // Tear down transport (cancels any in-flight `client/auth`) and lock
                // splash dismissed via the terminal-state branch in LaunchedEffect above.
                serviceClient.disconnectByUser()
                splashDismissed = true
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private sealed interface Nav : NavKey {
    /**
     * [key] identifies the connection the entry serves: its route (address or remote id) and
     * its session origin, or null for the entry of the launch. A session on another connection
     * gets another key, so the entry — its ViewModels and its saved nested nav state — is
     * recreated instead of restored, like the cache of MainDataSource.
     */
    @Serializable
    data class Connected(val key: String?) : Nav

    @Serializable
    data object Connect : Nav
}

/** The connection route plus the session origin of an authenticated session. */
private fun SessionState.Connected.mainKey(): String {
    val route = when (this) {
        is SessionState.Connected.Direct -> connectionInfo.toString()
        is SessionState.Connected.WebRTC -> remoteId.toString()
    }
    return "$route|${origin()}"
}
