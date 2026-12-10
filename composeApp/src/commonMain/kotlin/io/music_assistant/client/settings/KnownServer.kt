package io.music_assistant.client.settings

import io.music_assistant.client.data.model.server.User
import kotlinx.serialization.Serializable

/** A user that signed in to a server from this device. The token lives in the secrets store. */
@Serializable
data class KnownUser(
    val userId: String,
    val username: String? = null,
    val displayName: String? = null,
    val role: String? = null,
    val lastUsedAt: Long = 0L,
) {
    val name: String
        get() = displayName?.takeIf { it.isNotBlank() } ?: username ?: userId

    companion object {
        fun from(user: User, lastUsedAt: Long): KnownUser? = user.userId?.let {
            KnownUser(it, user.username, user.displayName, user.role, lastUsedAt)
        }
    }
}

/** The sign-in that an automatic login tries. A null [userId] is a token of a version before user rows. */
data class SavedLogin(val userId: String?, val token: String)

/**
 * A server that the app signed in to: the addresses it was reached at and the users that
 * signed in, both most recent first. A user in [tokenUserIds] signs in without a password.
 */
data class KnownServer(
    val serverId: String,
    val name: String?,
    val routes: List<ConnectionHistoryEntry>,
    val users: List<KnownUser>,
    val tokenUserIds: Set<String>,
) {
    val lastUsedAt: Long
        get() = maxOf(routes.maxOf { it.lastUsedAt }, users.maxOfOrNull { it.lastUsedAt } ?: 0L)

    val route: ConnectionHistoryEntry
        get() = routes.first()

    fun hasToken(user: KnownUser): Boolean = user.userId in tokenUserIds
}

/**
 * Groups the history by server. An entry without a server id never signed in, so it has no
 * users and no token, and it is left out. The servers come most recently used first.
 */
fun knownServers(
    history: List<ConnectionHistoryEntry>,
    users: Map<String, List<KnownUser>>,
    hasToken: (serverId: String, userId: String) -> Boolean,
): List<KnownServer> = history
    .filter { it.serverId != null }
    .groupBy { it.serverId.orEmpty() }
    .map { (serverId, routes) ->
        val serverUsers = users[serverId].orEmpty()
        KnownServer(
            serverId = serverId,
            name = routes.firstNotNullOfOrNull { it.serverName },
            routes = routes.sortedByDescending { it.lastUsedAt },
            users = serverUsers,
            tokenUserIds = serverUsers.map { it.userId }.filter { hasToken(serverId, it) }.toSet(),
        )
    }
    .sortedByDescending { it.lastUsedAt }
