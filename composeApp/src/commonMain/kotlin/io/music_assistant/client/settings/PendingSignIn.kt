package io.music_assistant.client.settings

import kotlinx.serialization.Serializable

/**
 * A sign-in that runs in the browser. The app completes it when the browser returns with [state].
 * [state] and [codeVerifier] are null when the browser returns with an access token.
 * [passkeyRemoteId] is the Remote ID that a passkey sign-in over Remote Access was started on, and
 * null for every other sign-in.
 */
@Serializable
data class PendingSignIn(
    val serverId: String,
    val providerId: String,
    val createdAt: Long,
    val state: String? = null,
    val codeVerifier: String? = null,
    val passkeyRemoteId: String? = null,
) {
    /** The server forgets a sign-in after the same time. */
    fun isExpired(now: Long): Boolean = now - createdAt > LIFETIME_MS

    companion object {
        const val LIFETIME_MS = 10 * 60 * 1000L
    }
}
