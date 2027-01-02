package io.music_assistant.client.ui.compose

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import io.music_assistant.client.roomcorrection.RoomCorrectionPlayerControls
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.ui.compose.home.MainNavigationRoot
import io.music_assistant.client.ui.compose.nav.popTransitionSpec
import io.music_assistant.client.ui.compose.nav.predictivePopTransitionSpec
import io.music_assistant.client.ui.compose.nav.transitionSpec
import io.music_assistant.client.ui.compose.roomcorrection.RoomCorrection
import io.music_assistant.client.ui.compose.roomcorrection.RoomCorrectionDestination
import io.music_assistant.client.ui.compose.settings.SettingsNavRoot
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

@Composable
fun ConnectedNavRoot(settingsRepository: SettingsRepository = koinInject()) {
    val backStack = rememberNavBackStack(
        SavedStateConfiguration(
            from = SavedStateConfiguration.DEFAULT,
            builderAction = {
                serializersModule = SerializersModule {
                    polymorphic(NavKey::class) {
                        subclass(ConnectedNav.Main::class, ConnectedNav.Main.serializer())
                        subclass(ConnectedNav.Settings::class, ConnectedNav.Settings.serializer())
                        subclass(
                            ConnectedNav.RoomCorrection::class,
                            ConnectedNav.RoomCorrection.serializer(),
                        )
                    }
                }
            },
        ),
        ConnectedNav.Main,
    )

    LaunchedEffect(Unit) {
        if (!settingsRepository.hasSeenOnboarding() && !settingsRepository.sendspinEnabled.value) {
            backStack.add(ConnectedNav.Settings(sendspinOnboarding = true))
            settingsRepository.markOnboardingSeen()
        }
    }

    NavDisplay(
        modifier = Modifier.fillMaxSize(),
        backStack = backStack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),

        transitionSpec = transitionSpec(),
        popTransitionSpec = popTransitionSpec(),
        predictivePopTransitionSpec = predictivePopTransitionSpec(),
        entryProvider = entryProvider {
            entry<ConnectedNav.Main> {
                MainNavigationRoot(
                    goToSettings = { backStack.add(ConnectedNav.Settings()) },
                    goToRoomCorrection = { destination ->
                        backStack.add(ConnectedNav.RoomCorrection(destination))
                    },
                )
            }

            entry<ConnectedNav.Settings> {
                SettingsNavRoot(
                    onBack = {
                        if (backStack.lastOrNull() is ConnectedNav.Settings) {
                            backStack.removeLastOrNull()
                        }
                    },
                    startAtSendspin = it.sendspinOnboarding,
                )
            }

            entry<ConnectedNav.RoomCorrection> { key ->
                RoomCorrection(
                    key.destination,
                    onOpen = { destination ->
                        backStack.remove(key)
                        backStack.add(ConnectedNav.RoomCorrection(destination))
                    },
                    onClose = { backStack.remove(key) },
                    playerControls = { playerId, playerName ->
                        RoomCorrectionPlayerControls(playerId, playerName)
                    },
                )
            }
        },
    )
}

private sealed interface ConnectedNav : NavKey {
    @Serializable
    data object Main : ConnectedNav

    @Serializable
    data class Settings(val sendspinOnboarding: Boolean = false) : ConnectedNav

    /** [openingId] makes each opening an entry of its own, so a link opened again after an error checks again. */
    @Serializable
    data class RoomCorrection(
        val destination: RoomCorrectionDestination,
        val openingId: String = Uuid.random().toString(),
    ) : ConnectedNav
}
