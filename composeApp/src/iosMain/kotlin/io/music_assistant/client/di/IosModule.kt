package io.music_assistant.client.di

import io.ktor.client.webrtc.IosWebRtc
import io.ktor.client.webrtc.WebRtcClient
import io.ktor.utils.io.ExperimentalKtorApi
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.audiooutput.AudioOutputOptions
import io.music_assistant.client.audiooutput.AudioOutputPublisher
import io.music_assistant.client.audiooutput.AudioOutputStore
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
import io.music_assistant.client.utils.appVersion
import io.music_assistant.client.utils.sharedKeychainGroup
import io.music_assistant.client.utils.supportsSystemAudioOutput
import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.DecoderFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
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

    // Eager - gives the server to the media device extension from the first session on.
    sharedKeychainGroup?.takeIf { supportsSystemAudioOutput }?.let { group ->
        single(createdAtStart = true) {
            AudioOutputPublisher(
                sessionState = get<ServiceClient>().sessionState,
                options = audioOutputOptions(get(), appVersion(get()).name),
                store = AudioOutputStore.keychain(group),
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            )
        }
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

private fun audioOutputOptions(settings: SettingsRepository, appVersion: String): Flow<AudioOutputOptions> = combine(
    settings.systemAudioOutput,
    settings.systemAudioOutputGrouping,
    settings.clientCertificateAlias,
    settings.sendspinEffectivePlayerId,
    settings.sendspinPlayerSettings,
) { enabled, grouping, certificate, ownPlayerId, player ->
    AudioOutputOptions(
        enabled = enabled,
        allowsGrouping = grouping,
        hasClientCertificate = certificate != null,
        ownPlayerId = ownPlayerId.ifEmpty { null },
        ownPlayerName = player.name,
        appVersion = appVersion,
    )
}
