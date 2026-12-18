package io.music_assistant.client.ui.compose.home.players

import io.music_assistant.client.data.model.client.PlayerDataFixtures
import io.music_assistant.client.data.model.client.PlayerDataFixtures.playerData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayerSheetOrderTest {
    @Test
    fun `sheet order keeps local first and others in saved order`() {
        val local = playerData(name = "Phone").let { it.copy(isLocal = true) }
        val a = playerData(name = "A")
        val b = playerData(name = "B")
        val c = playerData(name = "C")

        val order = sheetPlayerOrder(
            players = listOf(local, b, c, a),
            savedOrder = listOf(c.playerId, a.playerId, b.playerId),
        )

        assertEquals(listOf(local.playerId, c.playerId, a.playerId, b.playerId), order)
    }

    @Test
    fun `sheet order falls back to names while nothing is saved`() {
        val local = playerData(name = "Z Phone").let { it.copy(isLocal = true) }
        val a = playerData(name = "Alpha")
        val b = playerData(name = "Beta")

        assertEquals(
            listOf(local.playerId, a.playerId, b.playerId),
            sheetPlayerOrder(listOf(b, local, a), savedOrder = null),
        )
    }

    @Test
    fun `a drag stays inside its availability group and never moves the local player`() {
        val local = playerData(name = "Phone").let { it.copy(isLocal = true) }
        val active = playerData(name = "Active")
        val unavailable = PlayerDataFixtures.playerData(name = "Offline").let {
            it.copy(player = it.player.copy(isAvailable = false))
        }

        assertTrue(canReorderPlayer(active, playerData(name = "Other")))
        assertFalse(canReorderPlayer(active, unavailable))
        assertFalse(canReorderPlayer(unavailable, active))
        assertFalse(canReorderPlayer(local, active))
        assertFalse(canReorderPlayer(active, local))
    }
}
