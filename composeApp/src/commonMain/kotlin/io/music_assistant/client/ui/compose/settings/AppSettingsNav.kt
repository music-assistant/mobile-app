package io.music_assistant.client.ui.compose.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.serialization.NavBackStackSerializer
import androidx.savedstate.serialization.SavedStateConfiguration
import io.music_assistant.client.settings.ui.SettingsNav
import io.music_assistant.client.ui.utils.DisplayString
import io.music_assistant.client.ui.utils.toDisplayString
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.nav_settings
import musicassistantclient.composeapp.generated.resources.settings_about
import musicassistantclient.composeapp.generated.resources.settings_car
import musicassistantclient.composeapp.generated.resources.settings_connection
import musicassistantclient.composeapp.generated.resources.settings_interface
import musicassistantclient.composeapp.generated.resources.settings_local_player
import musicassistantclient.composeapp.generated.resources.settings_logs
import musicassistantclient.composeapp.generated.resources.settings_tap

sealed interface AppSettingsNav : SettingsNav {
    @Serializable
    data object Root : AppSettingsNav {
        override val title: DisplayString = Res.string.nav_settings.toDisplayString()
    }

    @Serializable
    data object About : AppSettingsNav {
        override val title: DisplayString = Res.string.settings_about.toDisplayString()
    }

    @Serializable
    data object Connection : AppSettingsNav {
        override val title: DisplayString = Res.string.settings_connection.toDisplayString()
    }

    @Serializable
    data object Sendspin : AppSettingsNav {
        override val title: DisplayString = Res.string.settings_local_player.toDisplayString()
    }

    @Serializable
    data object Car : AppSettingsNav {
        override val title: DisplayString = Res.string.settings_car.toDisplayString()
    }

    @Serializable
    data object Interface : AppSettingsNav {
        override val title: DisplayString = Res.string.settings_interface.toDisplayString()
    }

    @Serializable
    data object Tap : AppSettingsNav {
        override val title: DisplayString = Res.string.settings_tap.toDisplayString()
    }

    @Serializable
    data object Logs : AppSettingsNav {
        override val title: DisplayString = Res.string.settings_logs.toDisplayString()
    }

    companion object {
        @Composable
        fun rememberBackStack(initial: AppSettingsNav = Root): NavBackStack<AppSettingsNav> {
            return rememberSerializable(
                configuration = SavedStateConfiguration(
                    from = SavedStateConfiguration.DEFAULT,
                    builderAction = {
                        serializersModule = SerializersModule {
                            polymorphic(AppSettingsNav::class) {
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
                serializer = NavBackStackSerializer(PolymorphicSerializer(AppSettingsNav::class)),
                init = { NavBackStack(initial) },
            )
        }
    }
}
