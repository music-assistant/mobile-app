package io.music_assistant.client.utils

import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.data.model.server.User
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Guards [origin] and [originChanges]: the rule that tells a re-connection (same server, same
 * user, cache stays) from a switch of the server or of the user (cache goes).
 */
class SessionOriginTest {
    private val connection = ConnectionInfo(host = "ma.local", port = 8095, isTls = false)

    private fun signedIn(serverId: String, userId: String) = SessionState.Connected.Direct(
        connection,
        ConnectionData(
            serverInfo = ServerInfo(serverId = serverId, schemaVersion = 59),
            user = User(userId = userId, username = "user"),
            token = "tok",
        ),
    )

    private fun reconnecting(serverId: String, userId: String) = SessionState.Reconnecting.Direct(
        attempt = 1,
        connectionInfo = connection,
        connectionData = signedIn(serverId, userId).connectionData,
    )

    @Test
    fun originNamesTheServerAndTheUser() {
        assertEquals(SessionOrigin("srv1", "u1"), signedIn("srv1", "u1").origin())
    }

    @Test
    fun noOriginWithoutServerInfoOrUser() {
        val noUser = signedIn("srv1", "u1").update(user = null)
        val noServer = signedIn("srv1", "u1").update(serverInfo = null)

        assertNull(noUser.origin())
        assertNull(noServer.origin())
        assertNull(SessionState.Disconnected.Error(null).origin())
    }

    @Test
    fun reconnectionOfTheSameSessionIsNoChange() = runTest {
        val changes = flowOf(
            signedIn("srv1", "u1"),
            reconnecting("srv1", "u1"),
            SessionState.Disconnected.Error(null),
            SessionState.Connecting,
            signedIn("srv1", "u1"),
        ).originChanges().toList()

        assertEquals(emptyList(), changes)
    }

    @Test
    fun anotherServerOrUserIsAChange() = runTest {
        val changes = flowOf(
            signedIn("srv1", "u1"),
            SessionState.Disconnected.ByUser,
            signedIn("srv2", "u1"),
            signedIn("srv2", "u2"),
        ).originChanges().toList()

        assertEquals(listOf(SessionOrigin("srv2", "u1"), SessionOrigin("srv2", "u2")), changes)
    }
}
