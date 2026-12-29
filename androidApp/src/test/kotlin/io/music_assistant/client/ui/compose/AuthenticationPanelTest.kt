package io.music_assistant.client.ui.compose

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.auth.AuthCoordinator
import io.music_assistant.client.auth.AuthState
import io.music_assistant.client.data.model.server.AuthProvider
import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.support.get
import io.music_assistant.client.support.rules.createTestRuleChain
import io.music_assistant.client.ui.compose.auth.AuthenticationPanel
import io.music_assistant.client.ui.compose.auth.AuthenticationViewModel
import io.music_assistant.client.ui.utils.toDisplayString
import io.music_assistant.client.utils.ConnectionData
import io.music_assistant.client.utils.SessionState
import kotlinx.coroutines.flow.MutableStateFlow
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.auth_authorize_ha
import musicassistantclient.composeapp.generated.resources.auth_error_login_no_account
import musicassistantclient.composeapp.generated.resources.auth_login
import musicassistantclient.composeapp.generated.resources.auth_password
import musicassistantclient.composeapp.generated.resources.auth_sign_in_with
import musicassistantclient.composeapp.generated.resources.auth_sign_in_with_password_or_token
import musicassistantclient.composeapp.generated.resources.auth_token
import musicassistantclient.composeapp.generated.resources.auth_use_token
import musicassistantclient.composeapp.generated.resources.auth_username
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AuthenticationPanelTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    private val auth = FakeAuthCoordinator()

    @Test
    fun `every redirect method has a button in the order of the server`() {
        setPanel(
            AuthProvider("builtin", "builtin", requiresRedirect = false),
            AuthProvider("homeassistant", "homeassistant", requiresRedirect = true, name = "Home Assistant"),
            AuthProvider("example--1", "oidc", requiresRedirect = true, name = "Example ID"),
            AuthProvider("example--2", "oidc", requiresRedirect = true, name = "Another ID"),
        )

        composeTestRule.onNodeWithText(Res.string.auth_login.get()).assertIsDisplayed()
        val first = Res.string.auth_sign_in_with.get("Example ID")
        val second = Res.string.auth_sign_in_with.get("Another ID")
        assertTrue(topOf(first) < topOf(second))

        composeTestRule.onNodeWithText(second).assertIsDisplayed().performClick()
        composeTestRule.runOnIdle { assertEquals(listOf("example--2"), auth.startedProviderIds) }

        composeTestRule.onNodeWithText("Home Assistant").performClick()
        composeTestRule.onNodeWithText(Res.string.auth_authorize_ha.get()).assertIsDisplayed()
        composeTestRule.onNodeWithText(first).assertIsDisplayed()
    }

    @Test
    fun `without the password provider only the sign-in buttons and the way to the form show`() {
        setPanel(AuthProvider("example--1", "oidc", requiresRedirect = true, name = "Example ID"))

        val button = Res.string.auth_sign_in_with.get("Example ID")
        val showForm = Res.string.auth_sign_in_with_password_or_token.get()
        composeTestRule.onNodeWithText(button).assertIsDisplayed()
        composeTestRule.onNodeWithText(showForm).assertIsDisplayed()
        assertTrue(topOf(button) < topOf(showForm))
        composeTestRule.onNodeWithText("Music Assistant").assertDoesNotExist()
        composeTestRule.onNodeWithText(Res.string.auth_username.get()).assertDoesNotExist()
        composeTestRule.onNodeWithText(Res.string.auth_login.get()).assertDoesNotExist()
    }

    @Test
    fun `Home Assistant alone shows the way to the password form`() {
        setPanel(AuthProvider("homeassistant", "homeassistant", requiresRedirect = true, name = "Home Assistant"))

        composeTestRule.onNodeWithText(Res.string.auth_authorize_ha.get()).assertIsDisplayed()
        composeTestRule.onNodeWithText(Res.string.auth_username.get()).assertDoesNotExist()

        composeTestRule.onNodeWithText(Res.string.auth_sign_in_with_password_or_token.get()).performClick()

        composeTestRule.onNodeWithText(Res.string.auth_username.get()).assertIsDisplayed()
        composeTestRule.onNodeWithText("Home Assistant").assertIsDisplayed()
    }

    @Test
    fun `a tap shows the hidden form, which also signs in with a token`() {
        setPanel(AuthProvider("example--1", "oidc", requiresRedirect = true, name = "Example ID"))
        val showForm = Res.string.auth_sign_in_with_password_or_token.get()

        composeTestRule.onNodeWithText(showForm).performClick()

        composeTestRule.onNodeWithText(showForm).assertDoesNotExist()
        composeTestRule.onNodeWithText(Res.string.auth_sign_in_with.get("Example ID")).assertIsDisplayed()
        composeTestRule.onNodeWithText(Res.string.auth_username.get()).assertIsDisplayed()
        composeTestRule.onNodeWithText(Res.string.auth_password.get()).assertIsDisplayed()

        composeTestRule.onNodeWithText(Res.string.auth_use_token.get()).performClick()
        composeTestRule.onNodeWithText(Res.string.auth_token.get()).performTextInput("long-lived")
        composeTestRule.onNodeWithText(Res.string.auth_login.get()).performClick()
        composeTestRule.runOnIdle { assertEquals(listOf("long-lived"), auth.tokenLogins) }
    }

    @Test
    fun `no button for the password form when the form shows`() {
        setPanel(
            AuthProvider("builtin", "builtin", requiresRedirect = false),
            AuthProvider("example--1", "oidc", requiresRedirect = true, name = "Example ID"),
        )

        composeTestRule.onNodeWithText(Res.string.auth_username.get()).assertIsDisplayed()
        composeTestRule.onNodeWithText(Res.string.auth_sign_in_with_password_or_token.get()).assertDoesNotExist()
    }

    @Test
    fun `a refused sign-in shows its reason`() {
        setPanel(AuthProvider("example--1", "oidc", requiresRedirect = true, name = "Example ID"))
        auth.authState.value = AuthState.Error(Res.string.auth_error_login_no_account.toDisplayString())

        composeTestRule.onNodeWithText(Res.string.auth_error_login_no_account.get()).assertIsDisplayed()
    }

    private fun topOf(text: String) = composeTestRule.onNodeWithText(text).getUnclippedBoundsInRoot().top

    private fun setPanel(vararg providers: AuthProvider) {
        auth.providers = providers.toList()
        val session = SessionState.Connected.Direct(
            connectionInfo = ConnectionInfo(host = "example.com", port = 8095, isTls = false),
            connectionData = ConnectionData(serverInfo = ServerInfo(serverId = "server-1")),
        )
        val viewModel = AuthenticationViewModel(auth, MutableStateFlow(session))
        composeTestRule.setContent { AuthenticationPanel(viewModel) }
    }

    private class FakeAuthCoordinator : AuthCoordinator {
        var providers: List<AuthProvider> = emptyList()
        val startedProviderIds = mutableListOf<String>()
        val tokenLogins = mutableListOf<String>()
        override val authState = MutableStateFlow<AuthState>(AuthState.Idle)

        override suspend fun getProviders() = Result.success(providers)

        override suspend fun loginWithCredentials(providerId: String, username: String, password: String) =
            Result.success(Unit)

        override suspend fun loginWithToken(token: String): Result<Unit> {
            tokenLogins += token
            return Result.success(Unit)
        }

        override suspend fun getOAuthUrl(provider: AuthProvider, returnUrl: String): Result<String> {
            startedProviderIds += provider.id
            return Result.success("https://id.example.com/authorize")
        }

        override fun startOAuthFlow(oauthUrl: String) = Result.success(Unit)

        override suspend fun logout() = Result.success(Unit)
    }
}
