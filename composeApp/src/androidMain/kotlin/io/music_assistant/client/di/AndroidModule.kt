package io.music_assistant.client.di

import io.ktor.client.webrtc.AndroidWebRtc
import io.ktor.client.webrtc.WebRtcClient
import io.ktor.utils.io.ExperimentalKtorApi
import io.music_assistant.client.data.announcement.AudioRecordCapture
import io.music_assistant.client.data.announcement.MicrophoneCapture
import io.music_assistant.client.discovery.MdnsBrowser
import io.music_assistant.client.discovery.NsdMdnsBrowser
import io.music_assistant.client.player.PlatformContext
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.utils.AndroidBackgroundUsageGuard
import io.music_assistant.client.utils.AndroidFileSharer
import io.music_assistant.client.utils.AndroidHttpClientFactory
import io.music_assistant.client.utils.BackgroundUsageGuard
import io.music_assistant.client.utils.FileSharer
import io.music_assistant.client.utils.HttpClientFactory
import io.music_assistant.client.utils.sendspinClock
import io.music_assistant.client.watchlink.WatchLink
import io.music_assistant.client.watchlink.WearDataLayerLink
import io.music_assistant.sendspin.android.AndroidDecoderFactory
import io.music_assistant.sendspin.android.AndroidEncoderFactory
import io.music_assistant.sendspin.android.AudioManagerVolumeControl
import io.music_assistant.sendspin.android.AudioTrackSink
import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.DecoderFactory
import io.music_assistant.sendspin.api.EncoderFactory
import io.music_assistant.sendspin.api.VolumeControl
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

@OptIn(ExperimentalKtorApi::class)
fun androidModule() = module {
    single { PlatformContext(androidContext()) }
    single<AudioSink> { AudioTrackSink(androidContext(), sendspinClock) }
    single<DecoderFactory> { AndroidDecoderFactory() }
    single<EncoderFactory> { AndroidEncoderFactory() }
    single<VolumeControl> { AudioManagerVolumeControl(androidContext()) }
    single<MicrophoneCapture> { AudioRecordCapture() }
    single<FileSharer> { AndroidFileSharer(androidContext()) }
    single<BackgroundUsageGuard> { AndroidBackgroundUsageGuard(androidContext()) }
    single<MdnsBrowser> { NsdMdnsBrowser(androidContext()) }
    single<WatchLink> { WearDataLayerLink(androidContext()) }
    single<HttpClientFactory> {
        AndroidHttpClientFactory(androidContext(), get<SettingsRepository>().clientCertificateAlias)
    }

    // Ktor WebRTC engine — Phase A spike for migration off webrtc-kmp.
    // See plans/let-s-investigate-possible-migration-sequential-pike.md.
    single<WebRtcClient> {
        WebRtcClient(AndroidWebRtc) {
            context = androidContext()
        }
    }
}
