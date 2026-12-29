package io.music_assistant.client.feature

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.auth.AuthenticationManager
import io.music_assistant.client.settings.ConnectionHistoryEntry
import io.music_assistant.client.settings.ConnectionType
import io.music_assistant.client.settings.PendingSignIn
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.get
import io.music_assistant.client.support.launchApp
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.clickSettings
import io.music_assistant.client.support.rules.createTestRuleChain
import io.music_assistant.client.ui.compose.App
import io.music_assistant.client.utils.currentTimeMillis
import kotlinx.coroutines.CompletableDeferred
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.auth_error_idp_unreachable
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class LoginTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)
    val settings: SettingsRepository by inject(SettingsRepository::class.java)

    @Test
    fun `entering incorrect username or password shows server error`() {
        launchApp(composeTestRule)
            .connect()
            .loginWithError("wrong", serviceClient.password, "Invalid username or password")
            .loginWithError(serviceClient.username, "wrong", "Invalid username or password")
    }

    @Test
    fun `can login with an access token`() {
        settings.setSendspinEnabled(true)
        launchApp(composeTestRule)
            .connect()
            .loginWithToken(serviceClient.accessToken)
    }

    @Test
    fun `entering an invalid access token shows the server error`() {
        launchApp(composeTestRule)
            .connect()
            .loginWithTokenError("wrong", "Invalid or expired token")
    }

    @Test
    fun `can logout`() {
        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSettings()
            .clickConnection()
            .logout()
    }

    @Test
    fun `a browser sign-in refused during the launch shows its reason and not the launch screen`() {
        settings.addOrUpdateHistoryEntry(
            ConnectionHistoryEntry(ConnectionType.DIRECT, "ma.local", 8095, serverId = serviceClient.serverId),
        )
        settings.setTokenForServer(serviceClient.serverId, serviceClient.accessToken)
        settings.pendingSignIn = PendingSignIn(
            serverId = serviceClient.serverId,
            providerId = "example--1",
            createdAt = currentTimeMillis(),
            state = "state-1",
            codeVerifier = "verifier",
        )
        // The saved sign-in does not run to its end, so nothing else can end the launch screen.
        serviceClient.authorizeGate = CompletableDeferred()
        serviceClient.connect(ConnectionInfo("ma.local", 8095, isTls = false))
        // A launch: the manager reads the saved sign-in when it is made.
        val authManager = AuthenticationManager(serviceClient, settings)
        loadKoinModules(module { single { authManager } })
        assertTrue(authManager.willAutoLoginOnLaunch, "Precondition: the launch screen shows")
        composeTestRule.setContent { App() }

        authManager.handleOAuthCallbackUrl("musicassistant://auth/callback?error=idp_unreachable&state=state-1")

        composeTestRule.onNodeWithText(Res.string.auth_error_idp_unreachable.get())
            .performScrollTo()
            .assertIsDisplayed()
    }
}
