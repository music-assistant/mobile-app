package io.music_assistant.client.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The single definition of what an OAuth callback URL looks like, shared by the iOS
 * auth session, the iOS deep-link handler and Android's launch intent. A disagreement
 * between those three used to be possible, and shows up as a login that hangs.
 */
class OAuthCallbackTest {
    @Test
    fun `the return url is built from the scheme`() {
        assertTrue(
            OAuthCallback.RETURN_URL.startsWith("${OAuthCallback.SCHEME}://"),
            "The session matches on SCHEME alone; it must be the prefix of the URL the " +
                "server redirects to, or the session waits forever",
        )
        assertEquals("musicassistant://auth/callback", OAuthCallback.RETURN_URL)
    }

    @Test
    fun `a callback carrying only a code yields the server's token`() {
        val result = OAuthCallback.parse("musicassistant://auth/callback?code=abc123")

        assertTrue(result is OAuthCallbackResult.Token)
        assertEquals("abc123", result.token)
    }

    @Test
    fun `extra query parameters do not hide the code`() {
        val result = OAuthCallback.parse("musicassistant://auth/callback?foo=xyz&code=abc123")

        assertTrue(result is OAuthCallbackResult.Token)
        assertEquals("abc123", result.token)
    }

    @Test
    fun `a callback with a state carries an authorization code to exchange`() {
        val result = OAuthCallback.parse("musicassistant://auth/callback?code=abc123&state=n.xyz")

        assertEquals(
            OAuthCallbackResult.AuthorizationCode(code = "abc123", state = "n.xyz"),
            result,
            "Only a sign-in with a code challenge has a state, and its code is not a token",
        )
    }

    @Test
    fun `the Remote ID of a callback counts only when there is exactly one`() {
        fun remoteIdOf(query: String) = assertIs<OAuthCallbackResult.AuthorizationCode>(
            OAuthCallback.parse("musicassistant://auth/callback?code=abc123&state=n.xyz$query"),
        ).remoteId

        assertEquals("PGSVXKGZJCFA6MOH4UPBH5Q9HY", remoteIdOf("&remote_id=PGSVXKGZJCFA6MOH4UPBH5Q9HY"))
        assertNull(remoteIdOf(""))
        assertNull(
            remoteIdOf("&remote_id=PGSVXKGZJCFA6MOH4UPBH5Q9HY&remote_id=PGSVXKGZJCFA6MOH4UPBH5Q9HY"),
            "Two equal values are still two",
        )
    }

    @Test
    fun `a long code of dotted parts stays whole`() {
        // 4096 characters, the longest code that the server takes.
        val code = listOf(342, 3410, 200, 96, 44).joinToString(".") { "aZ0-_9".repeat(it).take(it) }

        assertEquals(
            OAuthCallbackResult.AuthorizationCode(code, "n.xyz", "PGSVXKGZJCFA6MOH4UPBH5Q9HY"),
            OAuthCallback.parse(
                "musicassistant://auth/callback?code=$code&state=n.xyz&remote_id=PGSVXKGZJCFA6MOH4UPBH5Q9HY",
            ),
        )
    }

    @Test
    fun `a provider error is reported instead of dropped`() {
        val result = OAuthCallback.parse(
            "musicassistant://auth/callback?error=access_denied",
        )

        assertTrue(
            result is OAuthCallbackResult.Failed,
            "Silently ignoring an error callback leaves the user on a spinner nothing can clear",
        )
        assertEquals("access_denied", result.error)
    }

    @Test
    fun `a refusal carries its key and its reason and the sign-in it is for`() {
        val result = OAuthCallback.parse(
            "musicassistant://auth/callback?error=idp_refused&error_description=User%20said%20no&state=n.xyz",
        )

        assertEquals(OAuthCallbackResult.Failed("idp_refused", "User said no", "n.xyz"), result)
    }

    @Test
    fun `a callback with neither code nor error is a failure rather than a code`() {
        val result = OAuthCallback.parse("musicassistant://auth/callback")

        assertTrue(result is OAuthCallbackResult.Failed)
    }

    @Test
    fun `an empty code is not a code`() {
        val result = OAuthCallback.parse("musicassistant://auth/callback?code=")

        assertTrue(result is OAuthCallbackResult.Failed)
    }

    @Test
    fun `a page deep link is not an oauth callback`() {
        assertEquals(
            OAuthCallbackResult.NotOAuth,
            OAuthCallback.parse("musicassistant://app/library"),
            "A non-OAuth deep link must fall through to the DeepLinkBus untouched",
        )
    }

    @Test
    fun `a universal link is not an oauth callback`() {
        assertEquals(
            OAuthCallbackResult.NotOAuth,
            OAuthCallback.parse("https://music-assistant.io/app/library"),
        )
    }

    @Test
    fun `a foreign scheme reaching our callback path is not ours`() {
        assertEquals(
            OAuthCallbackResult.NotOAuth,
            OAuthCallback.parse("otherapp://auth/callback?code=abc123"),
        )
    }

    @Test
    fun `garbage does not throw`() {
        assertEquals(OAuthCallbackResult.NotOAuth, OAuthCallback.parse("not a url at all"))
        assertEquals(OAuthCallbackResult.NotOAuth, OAuthCallback.parse(""))
    }
}
