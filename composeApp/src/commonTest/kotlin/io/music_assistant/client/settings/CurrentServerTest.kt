package io.music_assistant.client.settings

import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.data.model.server.User
import io.music_assistant.client.utils.ConnectionData
import io.music_assistant.client.utils.SessionState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CurrentServerTest {
    private fun route(host: String, lastUsedAt: Long) = ConnectionHistoryEntry(
        type = ConnectionType.DIRECT,
        host = host,
        port = 8095,
        isTls = false,
        lastUsedAt = lastUsedAt,
        serverName = "Home",
        serverId = "srv",
    )

    private fun known(users: List<KnownUser> = listOf(KnownUser("a", "alice", lastUsedAt = 5))) = KnownServer(
        serverId = "srv",
        name = "Home",
        routes = listOf(route("nas.example.com", 30), route("nas.local", 10)),
        users = users,
        tokenUserIds = users.map { it.userId }.toSet(),
    )

    private fun session(host: String, serverInfo: ServerInfo? = ServerInfo("srv", name = "Home"), user: User? = null) =
        SessionState.Connected.Direct(
            connectionInfo = ConnectionInfo(host, 8095, false),
            connectionData = ConnectionData(serverInfo = serverInfo, user = user, token = user?.let { "token" }),
        )

    @Test
    fun theKnownServerKeepsItsRoutesAndMarksTheRouteOfTheSession() {
        val signedIn = session("nas.local", user = User(userId = "a", username = "alice"))
        val current = currentServer(signedIn, listOf(known()))

        assertEquals(listOf("nas.example.com", "nas.local"), current.server.routes.map { it.host })
        assertEquals("nas.local", current.route.host)
        assertEquals("a", current.signedInUser?.userId)
        assertEquals(listOf("a"), current.server.users.map { it.userId })
    }

    @Test
    fun aNewAddressOfAKnownServerComesFirst() {
        val current = currentServer(session("new.local"), listOf(known()))

        assertEquals(listOf("new.local", "nas.example.com", "nas.local"), current.server.routes.map { it.host })
        assertEquals("new.local", current.route.host)
        assertNull(current.signedInUser)
    }

    @Test
    fun aServerBeforeItsFirstSignInComesFromTheSession() {
        val current = currentServer(session("nas.local"), listOf(known().copy(serverId = "other")))

        assertEquals("srv", current.server.serverId)
        assertEquals("Home", current.server.name)
        assertEquals(listOf("nas.local"), current.server.routes.map { it.host })
        assertEquals(emptyList(), current.server.users)
    }

    @Test
    fun theSignedInUserComesFirstWhenTheListLacksIt() {
        val current = currentServer(session("nas.local", user = User(userId = "b", username = "bob")), listOf(known()))

        assertEquals(listOf("b", "a"), current.server.users.map { it.userId })
        assertEquals("bob", current.signedInUser?.name)
    }

    @Test
    fun aUserWithoutAnIdStillCountsAsSignedIn() {
        val current = currentServer(session("nas.local", user = User(username = "legacy")), listOf(known()))

        assertEquals("legacy", current.signedInUser?.name)
    }

    @Test
    fun aSessionBeforeServerHelloShowsItsAddressOnly() {
        val current = currentServer(session("nas.local", serverInfo = null), listOf(known()))

        assertEquals(listOf("nas.local"), current.server.routes.map { it.host })
        assertNull(current.server.name)
        assertNull(current.serverInfo)
    }
}
