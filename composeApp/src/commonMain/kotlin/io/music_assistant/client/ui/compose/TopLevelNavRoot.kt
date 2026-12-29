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
import io.music_assistant.client.roomcorrection.RoomCorrectionPlayerControls
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.ui.compose.common.AutoLoginSplash
import io.music_assistant.client.ui.compose.common.ConnectionStatusOverlay
import io.music_assistant.client.ui.compose.common.ServerSwitchDialog
import io.music_assistant.client.ui.compose.home.MainNavigationRoot
import io.music_assistant.client.ui.compose.nav.exitApp
import io.music_assistant.client.ui.compose.roomcorrection.RoomCorrection
import io.music_assistant.client.ui.compose.roomcorrection.RoomCorrectionDestination
import io.music_assistant.client.ui.compose.settings.ConnectScreen
import io.music_assistant.client.ui.compose.settings.SettingsNavRoot
import io.music_assistant.client.utils.AuthProcessState
import io.music_assistant.client.utils.BottomSheetSceneStrategy
import io.music_assistant.client.utils.DataConnectionState
import io.music_assistant.client.utils.SessionOrigin
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.origin
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import org.koin.compose.koinInject
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@Composable
fun TopLevelNavRoot(modifier: Modifier = Modifier) {
    val serviceClient: ServiceClient = koinInject()
    val authManager: AuthenticationManager = koinInject()
    val serverSwitcher: ServerSwitcher = koinInject()
    val settings: SettingsRepository = koinInject()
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
                        DataConnectionState.Authenticated -> Nav.Main(sessionState.origin())

        authManager.willAutoLoginOnLaunch -> Nav.Main(origin = null)
        else -> Nav.Connect
    }

    val backStack = rememberNavBackStack(
        SavedStateConfiguration(
            from = SavedStateConfiguration.DEFAULT,
            builderAction = {
                serializersModule = SerializersModule {
                    polymorphic(NavKey::class) {
                        subclass(Nav.Main::class, Nav.Main.serializer())
                        subclass(Nav.Settings::class, Nav.Settings.serializer())
                        subclass(Nav.Connect::class, Nav.Connect.serializer())
                        subclass(Nav.RoomCorrection::class, Nav.RoomCorrection.serializer())
                    }
                }
            },
        ),
        initialScreen,
    )

    // The Main entry serves one session origin, like the cache of MainDataSource. A session
    // with another origin replaces the entry, so its screens get new ViewModels. The entry of
    // the launch has no origin yet and takes the first one.
    var mainOrigin by remember { mutableStateOf<SessionOrigin?>(null) }

    // Monitor session state and navigate appropriately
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
                        val origin = connectedState.origin()
                        val top = backStack.last()
                        val sameOrigin = origin == null || mainOrigin == null || origin == mainOrigin
                        // Room correction stays through a reconnect and reads its measurement again.
                        val settled = sameOrigin &&
                                (
                                    top is Nav.Main || top is Nav.RoomCorrection ||
                                            top is Nav.Settings && top.sendspinOnboarding
                                )
                        if (!settled) {
                            val serverId = origin?.serverId
                            val showOnboarding = opensSendspinSettingsAfterSignIn(
                                wasAutoLogin = connectedState.wasAutoLogin,
                                sendspinEnabled = settings.sendspinEnabled.value,
                                onboardingSeen = serverId != null &&
                                        settings.sendspinOnboardingSeen(serverId),
                            )
                            serverId?.let(settings::markSendspinOnboardingSeen)
                            backStack.clear()
                            backStack.add(Nav.Main(origin))
                            if (showOnboarding) {
                                backStack.add(Nav.Settings(sendspinOnboarding = true))
                            }
                        }
                        origin?.let { mainOrigin = it }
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

                entry<Nav.Main> {
                    MainNavigationRoot(
                        goToSettings = { backStack.add(Nav.Settings()) },
                        goToRoomCorrection = { destination -> backStack.add(Nav.RoomCorrection(destination)) },
                    )
                }

                entry<Nav.RoomCorrection> { key ->
                    RoomCorrection(
                        key.destination,
                        onOpen = { destination ->
                            backStack.remove(key)
                            backStack.add(Nav.RoomCorrection(destination))
                        },
                        onClose = { backStack.remove(key) },
                        playerControls = { playerId, playerName -> RoomCorrectionPlayerControls(playerId, playerName) },
                    )
                }

                entry<Nav.Settings> { key ->
                    SettingsNavRoot(
                        onBack = { backStack.removeLastOrNull() },
                        startAtSendspin = key.sendspinOnboarding,
                        onSendspinOnboardingDone = if (key.sendspinOnboarding) {
                            {
                                if (backStack.lastOrNull() is Nav.Settings) {
                                    backStack.removeLastOrNull()
                                }
                            }
                        } else {
                            null
                        },
                    )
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
    /** [origin] is the session that the entry was made for, or null for the entry of the launch. */
    @Serializable
    data class Main(val origin: SessionOrigin?) : Nav

    /**
     * [sendspinOnboarding] opens the Sendspin Player settings right away, for a first manual
     * sign-in while the local player is still off.
     */
    @Serializable
    data class Settings(val sendspinOnboarding: Boolean = false) : Nav

    @Serializable
    data object Connect : Nav

    /** [openingId] makes each opening an entry of its own, so a link opened again after an error checks again. */
    @OptIn(ExperimentalUuidApi::class)
    @Serializable
    data class RoomCorrection(
        val destination: RoomCorrectionDestination,
        val openingId: String = Uuid.random().toString(),
    ) : Nav
}

/**
 * A server's first manual sign-in opens the local player settings while the Sendspin player
 * is off. The server keeps that this happened, so a later sign-in does not show it again.
 */
internal fun opensSendspinSettingsAfterSignIn(
    wasAutoLogin: Boolean,
    sendspinEnabled: Boolean,
    onboardingSeen: Boolean,
): Boolean = !wasAutoLogin && !sendspinEnabled && !onboardingSeen
