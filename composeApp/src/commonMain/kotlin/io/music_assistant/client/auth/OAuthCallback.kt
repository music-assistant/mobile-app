package io.music_assistant.client.auth

import io.ktor.http.URLParserException
import io.ktor.http.Url

/** Outcome of reading an incoming URL as an OAuth callback. */
sealed interface OAuthCallbackResult {
    /** The server finished the sign-in and returned an access token as `code`. */
    data class Token(val token: String) : OAuthCallbackResult

    /**
     * The sign-in returned to the app. The app sends [code] with its PKCE verifier to
     * `auth/exchange` for the access token. [remoteId] is the `remote_id` of the callback, or null
     * unless the callback has exactly one.
     */
    data class AuthorizationCode(
        val code: String,
        val state: String,
        val remoteId: String? = null,
    ) : OAuthCallbackResult

    /**
     * The callback shape matched but carried a failure, or no code at all. [error] is a
     * translation key of the server or an OAuth error, and [description] is the reason in
     * words. [state] names the sign-in, if the callback has it.
     */
    data class Failed(
        val error: String? = null,
        val description: String? = null,
        val state: String? = null,
    ) : OAuthCallbackResult

    /** Not an OAuth callback — some other deep link, or not a URL at all. */
    data object NotOAuth : OAuthCallbackResult
}

/**
 * The one place that knows what an OAuth callback URL looks like.
 *
 * Three callers share it: the iOS in-app auth session, the iOS deep-link dispatcher and
 * Android's `MainActivity`. They used to hold three copies of the scheme, which could
 * drift apart silently — a callback scheme that does not match the one the session waits
 * for produces a sheet that hangs until the user gives up.
 */
object OAuthCallback {
    /**
     * Bare scheme, for `ASWebAuthenticationSession`. Note this is NOT interchangeable
     * with [RETURN_URL]: the session matches on the scheme alone and silently never
     * fires if it is given a full URL.
     */
    const val SCHEME = "musicassistant"

    /** Full redirect URL, for the server's `auth/authorization_url` call. */
    const val RETURN_URL = "$SCHEME://$HOST$PATH"

    /**
     * Read [urlString] as an OAuth callback.
     *
     * A URL that matches the shape but carries `?error=` returns [Failed] rather than
     * being dropped — the user is sitting in front of a spinner that only an outcome can
     * clear.
     */
    fun parse(urlString: String): OAuthCallbackResult {
        val url = try {
            Url(urlString)
        } catch (_: URLParserException) {
            return OAuthCallbackResult.NotOAuth
        }
        val isCallback = url.protocol.name == SCHEME &&
            url.host == HOST &&
            url.encodedPath.trimEnd('/') == PATH
        if (!isCallback) return OAuthCallbackResult.NotOAuth

        // Only a sign-in with a code challenge returns with `state`: without one, the server
        // completes the sign-in and returns the access token alone.
        val state = url.parameter("state")
        url.parameter("code")?.let { code ->
            return state?.let {
                OAuthCallbackResult.AuthorizationCode(
                    code = code,
                    state = it,
                    remoteId = url.parameters.getAll("remote_id")?.singleOrNull(),
                )
            } ?: OAuthCallbackResult.Token(code)
        }
        return OAuthCallbackResult.Failed(
            error = url.parameter("error"),
            description = url.parameter("error_description"),
            state = state,
        )
    }

    private fun Url.parameter(name: String): String? = parameters[name]?.takeIf { it.isNotEmpty() }
}

private const val HOST = "auth"
private const val PATH = "/callback"
