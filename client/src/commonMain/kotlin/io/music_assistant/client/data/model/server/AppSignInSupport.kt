package io.music_assistant.client.data.model.server

/**
 * From server 2.11, a Remote Access sign-in with a redirect provider can return the browser to
 * the app (`redirect_target` "app"). The app proves the sign-in with a PKCE verifier through
 * `auth/exchange`, so the browser does not have to reach the server.
 */
fun supportsAppSignIn(schemaVersion: Int?): Boolean =
    schemaVersion != null && schemaVersion >= SERVER_2_11_SCHEMA

/**
 * First server API schema where a sign-in on a direct connection can return the browser to the
 * app with a one-time code for `auth/exchange` (`redirect_target` "server" with a code
 * challenge). An older server refuses a challenge there, so the app sends none and the callback
 * of the server returns an access token.
 */
const val DIRECT_APP_SIGN_IN_MIN_SCHEMA = 142

fun supportsDirectAppSignIn(schemaVersion: Int?): Boolean =
    schemaVersion != null && schemaVersion >= DIRECT_APP_SIGN_IN_MIN_SCHEMA

/** First server API schema with `auth/signin_methods`: the sign-in methods and the sign-in policy. */
const val SIGN_IN_POLICY_MIN_SCHEMA = 145

fun supportsSignInPolicy(schemaVersion: Int?): Boolean =
    schemaVersion != null && schemaVersion >= SIGN_IN_POLICY_MIN_SCHEMA

/**
 * First server API schema where a passkey sign-in over Remote Access can return the browser to the
 * app. The server lists the method without a redirect there, so only the schema tells.
 */
const val REMOTE_PASSKEY_SIGN_IN_MIN_SCHEMA = 149

fun supportsRemotePasskeySignIn(schemaVersion: Int?): Boolean =
    schemaVersion != null && schemaVersion >= REMOTE_PASSKEY_SIGN_IN_MIN_SCHEMA
