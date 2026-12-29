package io.music_assistant.client.support.rules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.russhwolf.settings.Settings
import com.russhwolf.settings.SharedPreferencesSettings
import io.music_assistant.client.api.ErrorMessageBus
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.CarConnectionMonitor
import io.music_assistant.client.data.play.PlayDispatcher
import io.music_assistant.client.data.roomcorrection.CaptureSocket
import io.music_assistant.client.di.SECRETS
import io.music_assistant.client.di.androidModule
import io.music_assistant.client.di.appModule
import io.music_assistant.client.di.sharedModule
import io.music_assistant.client.di.webrtcModule
import io.music_assistant.client.discovery.MdnsBrowser
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.support.FakeCarConnectionMonitor
import io.music_assistant.client.support.FakeMdnsBrowser
import io.music_assistant.client.support.FakeServiceClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.core.scope.Scope
import org.koin.dsl.bind
import org.koin.dsl.module
import org.koin.test.KoinTestRule

fun createKoinTestRule(
    serviceClientConstructor: Scope.(SettingsRepository, ErrorMessageBus) -> ServiceClient =
        { _, _ -> FakeServiceClient() },
): KoinTestRule {
    return KoinTestRule.create {
        androidContext(ApplicationProvider.getApplicationContext())
        modules(
            sharedModule(serviceClientConstructor),
            webrtcModule,
            androidModule(),
            appModule(),
            testOverrides,
        )
    }
}

/**
 * Play requests run on the main looper, which the Compose test rule idles, so a test can read
 * the fake server's queue right after a tap. Server discovery reads a fake, not the system responder.
 */
private val testOverrides = module {
    single { PlayDispatcher(get(), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) }
    single { FakeMdnsBrowser() } bind MdnsBrowser::class
    single { FakeCarConnectionMonitor() } bind CarConnectionMonitor::class
    // The microphone of a room measurement waits for a server that never answers.
    single { CaptureSocket { awaitCancellation() } }
    // Robolectric has no Android Keystore, so the secrets stay in a plain test file.
    single<Settings>(named(SECRETS)) {
        SharedPreferencesSettings(androidContext().getSharedPreferences("TestSecrets", Context.MODE_PRIVATE))
    }
}
