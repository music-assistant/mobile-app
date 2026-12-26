package io.music_assistant.client.settings

import co.touchlab.kermit.Logger
import com.russhwolf.settings.Settings
import io.music_assistant.client.utils.myJson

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
    "pending_sign_in",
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
 * The keys that hold a list, with the merge of the plain list into the list of the new store.
 * A run that could not open the new store started from an empty plain store, so its list holds
 * only what that run added. The merge keeps the plain entries first, because they are newer,
 * then the entries of the new store that the plain list lacks.
 */
private val LIST_MERGES: Map<String, (newer: String, older: String) -> String> = mapOf(
    "connection_history" to ::mergeHistory,
    "known_users" to ::mergeKnownUsers,
)

/**
 * Moves every secret of [from] into [to], then removes it from [from]. The value of [from]
 * replaces the value of [to]: after the first move, [from] gets a value only from a run that
 * could not open [to] (an Android Keystore failure) or from an older version, so its value is
 * the newer one. A list is merged instead ([LIST_MERGES]). The move is idempotent, so it runs
 * on every start: while [from] holds no secret, the move does nothing.
 */
fun moveSecrets(from: Settings, to: Settings) {
    from.keys.filter(::isSecretKey).forEach { key ->
        // A value of another type than the key says, or one that [to] dropped, stays, so no
        // secret is lost in silence.
        val moved = runCatching { copy(key, from, to) }.getOrDefault(false)
        if (moved) from.remove(key) else log.w { "Secret '$key' was not moved, left in place" }
    }
}

/**
 * True if [to] holds the value of [from] after the copy. False if [from] holds no value of the
 * type of the key, or if [to] dropped the write. The value is read back, because a store that
 * drops a write keeps its old value, and a check for the key alone takes the old value as moved.
 */
private fun copy(key: String, from: Settings, to: Settings): Boolean = when (key) {
    in INT_KEYS -> from.getIntOrNull(key)?.also { to.putInt(key, it) }?.let { it == to.getIntOrNull(key) }
    in BOOLEAN_KEYS -> from.getBooleanOrNull(key)?.also { to.putBoolean(key, it) }?.let { it == to.getBooleanOrNull(key) }
    else -> from.getStringOrNull(key)?.let { merged(key, it, to) }?.also { to.putString(key, it) }
        ?.let { it == to.getStringOrNull(key) }
} ?: false

/**
 * [newer] merged with the value of [to] for a list key. For another key, without a readable
 * value of [to], or for a list that does not decode, [newer] as it is.
 */
private fun merged(key: String, newer: String, to: Settings): String {
    val merge = LIST_MERGES[key] ?: return newer
    val older = to.getStringOrNull(key) ?: return newer
    return runCatching { merge(newer, older) }.getOrDefault(newer)
}

private fun mergeHistory(newer: String, older: String): String {
    val newerEntries = myJson.decodeFromString<List<ConnectionHistoryEntry>>(newer)
    val newerKeys = newerEntries.map { it.historyKey }.toSet()
    val olderEntries = myJson.decodeFromString<List<ConnectionHistoryEntry>>(older)
        .filter { it.historyKey !in newerKeys }
    return myJson.encodeToString((newerEntries + olderEntries).take(ConnectionHistoryEntry.MAX_ENTRIES))
}

private fun mergeKnownUsers(newer: String, older: String): String {
    val newerUsers = myJson.decodeFromString<Map<String, List<KnownUser>>>(newer)
    val olderUsers = myJson.decodeFromString<Map<String, List<KnownUser>>>(older)
    val merged = (newerUsers.keys + olderUsers.keys).associateWith { serverId ->
        val first = newerUsers[serverId].orEmpty()
        val firstIds = first.map { it.userId }.toSet()
        first + olderUsers[serverId].orEmpty().filter { it.userId !in firstIds }
    }
    return myJson.encodeToString(merged)
}
