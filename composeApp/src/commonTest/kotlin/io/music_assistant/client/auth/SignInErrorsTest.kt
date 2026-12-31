package io.music_assistant.client.auth

import io.music_assistant.client.ui.utils.toDisplayString
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.auth_error_idp_refused
import musicassistantclient.composeapp.generated.resources.auth_error_login_no_account
import musicassistantclient.composeapp.generated.resources.auth_error_passkey_sign_in_failed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SignInErrorsTest {
    @Test
    fun `a known key wins over the reason of the server`() {
        assertEquals(
            Res.string.auth_error_login_no_account.toDisplayString(),
            signInErrorText("login_no_account", "No account"),
        )
        assertEquals(
            Res.string.auth_error_passkey_sign_in_failed.toDisplayString(),
            signInErrorText("passkey_sign_in_failed", "Refused"),
        )
    }

    @Test
    fun `an unknown key falls back to the reason of the server`() {
        assertEquals("Try later".toDisplayString(), signInErrorText("new_key", "Try later"))
        assertNull(signInErrorText("new_key", " "))
        assertNull(signInErrorText(null, null))
    }

    @Test
    fun `a refusal without a known reason is a plain refusal`() {
        assertEquals(
            Res.string.auth_error_idp_refused.toDisplayString(),
            refusedSignInText(OAuthCallbackResult.Failed(error = "access_denied")),
        )
        assertEquals(
            "The sign-in was cancelled".toDisplayString(),
            refusedSignInText(OAuthCallbackResult.Failed("access_denied", "The sign-in was cancelled")),
        )
    }
}
