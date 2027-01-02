package io.music_assistant.client.di

import io.music_assistant.client.auto.AutoLibrary
import io.music_assistant.client.data.CarConnectionMonitor
import io.music_assistant.client.data.share.DeviceAudioShare
import io.music_assistant.client.services.AndroidCarConnectionMonitor
import io.music_assistant.client.services.DeviceAudioShareService
import io.music_assistant.client.services.SharedMediaSessionManager
import io.music_assistant.client.share.AndroidDeviceAudioShare
import io.music_assistant.client.widget.AppPressEnvironment
import io.music_assistant.client.widget.NowPlayingWidgetUpdater
import io.music_assistant.client.widget.WidgetPress
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.bind
import org.koin.dsl.module

fun appModule() = module {
    single { AutoLibrary(androidContext(), get(), get(), get(), get(), get(), get(), get(), get()) }
    single { SharedMediaSessionManager(androidContext(), get(), get()) }
    single<CarConnectionMonitor> { AndroidCarConnectionMonitor(androidContext()) }
    single { AndroidDeviceAudioShare(androidContext(), DeviceAudioShareService::class.java) } bind DeviceAudioShare::class
    single { NowPlayingWidgetUpdater(androidContext(), { get() }, { get() }) }
    single { WidgetPress(AppPressEnvironment(get(), get(), get(), get(), get(), get(), get())) }
}
