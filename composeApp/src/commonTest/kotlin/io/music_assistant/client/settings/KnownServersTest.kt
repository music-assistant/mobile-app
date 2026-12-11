package io.music_assistant.client.settings

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KnownServersTest {
    private fun repo(secrets: MapSettings = MapSettings()) = SettingsRepository(MapSettings(), secrets)

    private fun route(host: String, serverId: String, lastUsedAt: Long = 0L, name: String? = null) =
        ConnectionHistoryEntry(
            type = ConnectionType.DIRECT,
            host = host,
            port = 8095,
            isTls = false,
            lastUsedAt = lastUsedAt,
            serverName = name,
            serverId = serverId,
        )

    private fun user(id: String, lastUsedAt: Long) = KnownUser(userId = id, username = id, lastUsedAt = lastUsedAt)

    @Test
    fun theSavedLoginIsTheMostRecentUserWithAToken() {
        val repo = repo()
        repo.rememberUser("srv", user("old", 1))
        repo.setToken("srv", "old", "old-token")
        repo.rememberUser("srv", user("new", 2))

        assertEquals(SavedLogin("old", "old-token"), repo.savedLogin("srv"), "The new user has no token yet")

        repo.setToken("srv", "new", "new-token")
        assertEquals(SavedLogin("new", "new-token"), repo.savedLogin("srv"))

        repo.touchUser("srv", "old", 3)
        assertEquals(SavedLogin("old", "old-token"), repo.savedLogin("srv"), "A touch makes the user the most recent")
    }

    @Test
    fun aTokenOfAVersionBeforeUserRowsIsTheLoginWithoutAUser() {
        val repo = repo()
        repo.setTokenForServer("srv", "server-token")

        assertEquals(SavedLogin(null, "server-token"), repo.savedLogin("srv"))

        repo.rememberUser("srv", user("u", 1))
        repo.setToken("srv", "u", "user-token")
        assertEquals(SavedLogin("u", "user-token"), repo.savedLogin("srv"), "A user token comes first")
    }

    @Test
    fun forgettingAUserRemovesItsTokenAndKeepsTheOthers() {
        val repo = repo()
        repo.rememberUser("srv", user("a", 1))
        repo.setToken("srv", "a", "token-a")
        repo.rememberUser("srv", user("b", 2))
        repo.setToken("srv", "b", "token-b")

        repo.forgetUser("srv", "b")

        assertEquals(listOf("a"), repo.knownUsers.value.getValue("srv").map { it.userId })
        assertNull(repo.getToken("srv", "b"))
        assertEquals("token-a", repo.getToken("srv", "a"))
    }

    @Test
    fun forgettingAServerRemovesItsRoutesUsersAndTokens() {
        val repo = repo()
        repo.addOrUpdateHistoryEntry(route("nas.local", "srv"))
        repo.addOrUpdateHistoryEntry(route("other.local", "other"))
        repo.rememberUser("srv", user("a", 1))
        repo.setToken("srv", "a", "token-a")
        repo.setTokenForServer("srv", "server-token")

        repo.forgetServer("srv")

        assertEquals(listOf("other"), repo.connectionHistory.value.map { it.serverId })
        assertTrue("srv" !in repo.knownUsers.value)
        assertNull(repo.savedLogin("srv"))
    }

    @Test
    fun theKnownUsersSurviveARestart() {
        val secrets = MapSettings()
        repo(secrets).rememberUser("srv", user("a", 1))

        assertEquals(listOf("a"), repo(secrets).knownUsers.value.getValue("srv").map { it.userId })
    }

    @Test
    fun knownServersGroupTheRoutesByServerMostRecentFirst() {
        val history = listOf(
            route("nas.local", "srv", lastUsedAt = 10, name = "Home"),
            route("beta.local", "beta", lastUsedAt = 5),
            route("nas.example.com", "srv", lastUsedAt = 30),
            route("provisional.local", serverId = "x").copy(serverId = null),
        )
        val users = mapOf(
            "srv" to listOf(user("a", 20)),
            "beta" to listOf(user("b", 40)),
        )

        val servers = knownServers(history, users) { serverId, userId -> serverId == "srv" && userId == "a" }

        assertEquals(listOf("beta", "srv"), servers.map { it.serverId }, "The newest user or route orders the servers")
        val srv = servers.single { it.serverId == "srv" }
        assertEquals("Home", srv.name)
        assertEquals(listOf("nas.example.com", "nas.local"), srv.routes.map { it.host })
        assertEquals(30, srv.lastUsedAt)
        assertTrue(srv.hasToken(user("a", 20)))
        assertTrue(!servers.single { it.serverId == "beta" }.hasToken(user("b", 40)))
    }

    @Test
    fun thePlayerChoiceIsKeptForEachServer() {
        val settings = MapSettings("last_selected_player_id" to "legacy")
        val repo = SettingsRepository(settings, MapSettings())

        assertEquals("legacy", repo.getLastSelectedPlayerId("srv"), "The choice of one global key applies first")

        repo.setLastSelectedPlayerId("srv", "p1")
        assertEquals("p1", repo.getLastSelectedPlayerId("srv"))
        assertEquals("legacy", repo.getLastSelectedPlayerId("other"))
    }

    @Test
    fun theSavedUserNameIsTheUserThatTheAutomaticSignInUses() {
        val repo = repo()
        val entry = route("nas.local", serverId = "srv")
        repo.addOrUpdateHistoryEntry(entry)
        assertNull(repo.savedUserName(entry.serverIdentifier), "No token")

        repo.rememberUser("srv", user("old", 1))
        repo.setToken("srv", "old", "old-token")
        repo.rememberUser("srv", user("new", 2))
        assertEquals("old", repo.savedUserName(entry.serverIdentifier), "The newer user has no token")

        repo.autoLoginBlocked = true
        assertNull(repo.savedUserName(entry.serverIdentifier), "A logout blocks the automatic sign-in")
    }

    @Test
    fun aTokenOfAVersionBeforeUserRowsHasNoSavedUserName() {
        val repo = repo()
        val entry = route("nas.local", serverId = "srv")
        repo.addOrUpdateHistoryEntry(entry)
        repo.setTokenForServer("srv", "server-token")

        assertNull(repo.savedUserName(entry.serverIdentifier))
    }
}
