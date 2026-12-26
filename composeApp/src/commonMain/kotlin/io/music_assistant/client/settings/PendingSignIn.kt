package io.music_assistant.client.settings

import kotlinx.serialization.Serializable

/**
 * A sign-in that runs in the browser. The app completes it when the browser returns with [state].
 * [state] and [codeVerifier] are null when the browser returns with an access token.
 */
@Serializable
data class PendingSignIn(
    val serverId: String,
    val providerId: String,
    val createdAt: Long,
    val state: String? = null,
    val codeVerifier: String? = null,
) {
    /** The server forgets a sign-in after the same time. */
    fun isExpired(now: Long): Boolean = now - createdAt > LIFETIME_MS

    companion object {
        const val LIFETIME_MS = 10 * 60 * 1000L
    }
}
