package io.music_assistant.client.feature

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.launchApp
import io.music_assistant.client.support.pages.DiscoverPage
import io.music_assistant.client.support.pages.SendspinSettingsPage
import io.music_assistant.client.support.pages.clickBack
import io.music_assistant.client.support.pages.logout
import io.music_assistant.client.support.rules.createTestRuleChain
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class SendspinOnboardingTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)
    val settings: SettingsRepository by inject(SettingsRepository::class.java)

    @Test
    fun `enabling the Sendspin player keeps the onboarding open until back is pressed`() {
        settings.setSendspinEnabled(false)

        val onboarding = launchApp(composeTestRule)
            .connect().login(
                serviceClient.username,
                serviceClient.password,
                SendspinSettingsPage(composeTestRule),
            ).enableSendspin()

        assertTrue(settings.sendspinEnabled.value)
        onboarding.clickBack(DiscoverPage(composeTestRule))
    }

    @Test
    fun `only this device when away turns on where the network does not show the server`() {
        settings.setSendspinEnabled(false)

        launchApp(composeTestRule)
            .connect()
            .login(
                serviceClient.username,
                serviceClient.password,
                SendspinSettingsPage(composeTestRule),
            )
            .enableSendspin()
            .enableLocalOnlyAway()

        assertTrue(serviceClient.serverId in settings.localOnlyAwayServers.value)
    }

    @Test
    fun `saving after enabling continues to Discover`() {
        settings.setSendspinEnabled(false)

        launchApp(composeTestRule)
            .connect()
            .login(
                serviceClient.username,
                serviceClient.password,
                SendspinSettingsPage(composeTestRule),
            )
            .enableSendspin()
            .save()

        assertTrue(settings.sendspinEnabled.value)
    }

    @Test
    fun `sign-in goes straight to Discover when the Sendspin player is already enabled`() {
        settings.setSendspinEnabled(true)

        launchApp(composeTestRule)
            .connect()
            .login(
                serviceClient.username,
                serviceClient.password,
                DiscoverPage(composeTestRule),
            )
    }

    @Test
    fun `signing in again does not show onboarding again`() {
        settings.setSendspinEnabled(false)

        val discover = launchApp(composeTestRule)
            .connect()
            .login(
                serviceClient.username,
                serviceClient.password,
                SendspinSettingsPage(composeTestRule),
            )
            .enableSendspin()
            .save()

        // The user turns the local player off again and signs in manually once more.
        settings.setSendspinEnabled(false)
        discover
            .logout()
            .login(
                serviceClient.username,
                serviceClient.password,
                DiscoverPage(composeTestRule),
            )
    }
}
