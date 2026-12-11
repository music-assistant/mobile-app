package io.music_assistant.client.settings

import co.touchlab.kermit.Logger
import com.russhwolf.settings.Settings

private val log = Logger.withTag("SecretsMove")

/** The keys of the secrets store that hold an `Int`. */
private val INT_KEYS = setOf("port")

/** The keys of the secrets store that hold a `Boolean`. */
private val BOOLEAN_KEYS = setOf("isTls")

/** The keys of the secrets store that hold a `String`. A token key starts with `token_`. */
private val STRING_KEYS = setOf(
    "host",
    "basePath",
    "webrtc_remote_id",
    "last_connection_mode",
    "connection_history",
    "known_users",
    "sendspin_host",
    "client_certificate_alias",
)

/**
 * Is [key] one that `SettingsRepository` writes to the secrets store? Keep the key sets in step
 * with it. A store on iOS lists the global defaults with its own keys, so the move takes only
 * the keys it knows.
 */
fun isSecretKey(key: String): Boolean =
    key.startsWith("token_") || key in STRING_KEYS || key in INT_KEYS || key in BOOLEAN_KEYS

/**
 * Moves every secret of [from] into [to], then removes it from [from]. A key that [to] already
 * holds keeps the value of [to], because [to] is the newer store. The move is idempotent, so it
 * runs on every start: after the first run [from] holds no secret, and the move does nothing.
 */
fun moveSecrets(from: Settings, to: Settings) {
    from.keys.filter(::isSecretKey).forEach { key ->
        // A value of another type than the key says, or one that [to] dropped, stays, so no
        // secret is lost in silence.
        val moved = runCatching { to.hasKey(key) || copy(key, from, to) }.getOrDefault(false)
        if (moved) from.remove(key) else log.w { "Secret '$key' was not moved, left in place" }
    }
}

/** True if [to] holds the value after the copy. False if [from] holds no value of the type of the key, or if [to] dropped it. */
private fun copy(key: String, from: Settings, to: Settings): Boolean {
    when (key) {
        in INT_KEYS -> from.getIntOrNull(key)?.let { to.putInt(key, it) }
        in BOOLEAN_KEYS -> from.getBooleanOrNull(key)?.let { to.putBoolean(key, it) }
        else -> from.getStringOrNull(key)?.let { to.putString(key, it) }
    }
    return to.hasKey(key)
}
