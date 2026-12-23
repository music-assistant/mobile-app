package io.music_assistant.client.di

import io.music_assistant.client.ui.compose.common.EasyQrScanner
import io.music_assistant.client.ui.compose.common.QrScanner
import io.music_assistant.client.watchlink.WatchLink
import io.music_assistant.client.watchlink.WearDataLayerLink
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/** The bindings of the `play` flavor: the ones that need Google Play services. */
fun storeModule() = module {
    single<WatchLink> { WearDataLayerLink(androidContext()) }
    single<QrScanner> { EasyQrScanner() }
}
