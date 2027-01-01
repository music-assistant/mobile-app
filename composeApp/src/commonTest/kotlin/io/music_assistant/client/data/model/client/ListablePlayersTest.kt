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

        assertEquals(players, players.listable(PlayerListOptions(showGrouped = true)))
        assertEquals(players, players.listable(PlayerListOptions(showGrouped = false)))
    }

    @Test
    fun `lists the grouped players when the option is on`() {
        val players = listOf(leader, synced, unreachable)

        assertEquals(players, players.listable(PlayerListOptions(showGrouped = true)))
    }

    @Test
    fun `leaves out a player grouped with a reachable leader when the option is off`() {
        val players = listOf(leader, synced, unreachable)

        assertEquals(listOf(leader, unreachable), players.listable(PlayerListOptions(showGrouped = false)))
    }

    @Test
    fun `keeps a member whose leader is unreachable`() {
        val unreachableLeader = playerData("leader", isAvailable = false)

        assertEquals(
            listOf(unreachableLeader, synced),
            listOf(unreachableLeader, synced).listable(PlayerListOptions(showGrouped = false)),
        )
    }

    @Test
    fun `leaves out a player outside the filter and keeps the local player`() {
        val phone = playerData("phone", isLocal = true)
        val merged = playerData("merged", legacyIds = setOf("old-id"))
        val filter = PlayerFilter(setOf("leader", "old-id"))

        assertEquals(
            listOf(phone, leader, merged),
            listOf(phone, leader, solo, merged).listable(PlayerListOptions(showGrouped = true, filter = filter)),
        )
    }

    @Test
    fun `ignores a filter that admits no player the app can act on`() {
        val players = listOf(leader, unreachable, solo)
        val options = PlayerListOptions(showGrouped = true, filter = PlayerFilter(setOf("unreachable")))

        assertEquals(players, players.listable(options))
        assertEquals(listOf(leader, solo), players.pageable(options))
    }

    @Test
    fun `an empty filter lists every player`() {
        val players = listOf(leader, solo)

        assertEquals(players, players.listable(PlayerListOptions(filter = PlayerFilter())))
    }

    @Test
    fun `keeps a member whose leader is outside the filter`() {
        assertEquals(
            listOf(synced),
            listOf(leader, synced).listable(PlayerListOptions(filter = PlayerFilter(setOf("synced")))),
        )
    }

    private fun playerData(
        id: String,
        syncedTo: String? = null,
        isAvailable: Boolean = true,
        isLocal: Boolean = false,
        legacyIds: Set<String> = emptySet(),
    ) = PlayerData(
        player = PlayerDataFixtures.player(id = id)
            .copy(syncedTo = syncedTo, isAvailable = isAvailable, legacyIds = legacyIds),
        queue = DataState.NoData(),
        parentBind = null,
        childrenBinds = emptyList(),
        isLocal = isLocal,
    )
}
