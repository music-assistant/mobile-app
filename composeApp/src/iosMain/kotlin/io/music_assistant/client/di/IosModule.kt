package io.music_assistant.client.di

import io.ktor.client.webrtc.IosWebRtc
import io.ktor.client.webrtc.WebRtcClient
import io.ktor.utils.io.ExperimentalKtorApi
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.CarConnectionMonitor
import io.music_assistant.client.data.LocalPlayerAdapter
import io.music_assistant.client.data.announcement.AudioEngineCapture
import io.music_assistant.client.data.announcement.MicrophoneCapture
import io.music_assistant.client.discovery.IosMdnsBrowser
import io.music_assistant.client.discovery.MdnsBrowser
import io.music_assistant.client.player.PlatformContext
import io.music_assistant.client.player.local.AudioQueueSink
import io.music_assistant.client.player.local.IosDecoderFactory
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.ui.compose.common.EasyQrScanner
import io.music_assistant.client.ui.compose.common.QrScanner
import io.music_assistant.client.utils.BackgroundUsageGuard
import io.music_assistant.client.utils.FileSharer
import io.music_assistant.client.utils.HttpClientFactory
import io.music_assistant.client.utils.IosBackgroundUsageGuard
import io.music_assistant.client.utils.IosFileSharer
import io.music_assistant.client.utils.IosHttpClientFactory
import io.music_assistant.client.utils.KeychainClientIdentity
import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.DecoderFactory
import org.koin.dsl.bind
import org.koin.dsl.module

@OptIn(ExperimentalKtorApi::class)
fun iosModule() = module {
    single { PlatformContext() }
    single<AudioSink> {
        AudioQueueSink(onRemoteCommand = { command -> get<LocalPlayerAdapter>().onRemoteCommand(command) })
    }
    single<DecoderFactory> { IosDecoderFactory() }
    single<MicrophoneCapture> { AudioEngineCapture() }
    single<FileSharer> { IosFileSharer() }
    single<QrScanner> { EasyQrScanner() }
    single<BackgroundUsageGuard> { IosBackgroundUsageGuard() }
    single { KeychainClientIdentity() }
    // No WatchLink is bound on iOS: the watchOS companion app and its WCSession delegate
    // (WatchConnectivityLink) live in the watchOS PR. Until then SharedModule falls back to a
    // no-op WatchLink, so the phone app never becomes the WCSession delegate on its own.
    single { IosMdnsBrowser() } bind MdnsBrowser::class
    single<HttpClientFactory> {
        IosHttpClientFactory(get<SettingsRepository>().clientCertificateAlias, get())
    }

    // CarPlay scene-delegate edges (via ServiceClient.onExternalConsumerActive/Inactive) are a
    // precise connect/disconnect signal on iOS — reuse them directly.
    single<CarConnectionMonitor> { IosCarConnectionMonitor(get<ServiceClient>()) }

    // Ktor WebRTC engine — Phase A spike for migration off webrtc-kmp.
    // See plans/let-s-investigate-possible-migration-sequential-pike.md.
    single<WebRtcClient> {
        WebRtcClient(IosWebRtc) {}
    }
}
