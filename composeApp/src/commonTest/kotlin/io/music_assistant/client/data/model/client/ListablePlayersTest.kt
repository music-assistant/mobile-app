package io.music_assistant.client.data.model.client

import io.music_assistant.client.ui.compose.common.DataState
import kotlin.test.Test
import kotlin.test.assertEquals

/** [listable]: the players that have a row in the player list. */
class ListablePlayersTest {
    private val leader = playerData("leader")
    private val synced = playerData("synced", syncedTo = "leader")
    private val unreachable = playerData("unreachable", isAvailable = false)
    private val solo = playerData("solo")

    @Test
    fun `keeps an unreachable player in its place with the option on or off`() {
        val players = listOf(leader, unreachable, solo)

        assertEquals(players, players.listable(showGrouped = true))
        assertEquals(players, players.listable(showGrouped = false))
    }

    @Test
    fun `lists the grouped players when the option is on`() {
        val players = listOf(leader, synced, unreachable)

        assertEquals(players, players.listable(showGrouped = true))
    }

    @Test
    fun `leaves out a player grouped with a reachable leader when the option is off`() {
        val players = listOf(leader, synced, unreachable)

        assertEquals(listOf(leader, unreachable), players.listable(showGrouped = false))
    }

    @Test
    fun `keeps a member whose leader is unreachable`() {
        val unreachableLeader = playerData("leader", isAvailable = false)

        assertEquals(
            listOf(unreachableLeader, synced),
            listOf(unreachableLeader, synced).listable(showGrouped = false),
        )
    }

    private fun playerData(
        id: String,
        syncedTo: String? = null,
        isAvailable: Boolean = true,
    ) = PlayerData(
        player = PlayerDataFixtures.player(id = id).copy(syncedTo = syncedTo, isAvailable = isAvailable),
        queue = DataState.NoData(),
        parentBind = null,
        childrenBinds = emptyList(),
    )
}
