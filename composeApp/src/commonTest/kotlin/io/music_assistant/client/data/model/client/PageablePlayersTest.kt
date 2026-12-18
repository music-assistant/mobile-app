package io.music_assistant.client.data.model.client

import io.music_assistant.client.ui.compose.common.DataState
import kotlin.test.Test
import kotlin.test.assertEquals

/** [pageable]: the players that have a page in the pager. */
class PageablePlayersTest {
    private val leader = playerData("leader")
    private val synced = playerData("synced", syncedTo = "leader")
    private val group = playerData("group")
    private val groupMember = playerData("group-member", activeGroup = "group")
    private val solo = playerData("solo")

    @Test
    fun `lists the grouped players when the option is on`() {
        val players = listOf(leader, synced, group, groupMember, solo)

        assertEquals(players, players.pageable(PlayerListOptions(showGrouped = true)))
    }

    @Test
    fun `leaves out a synced member and a member of an active group when the option is off`() {
        val players = listOf(leader, synced, group, groupMember, solo)

        assertEquals(listOf(leader, group, solo), players.pageable(PlayerListOptions(showGrouped = false)))
    }

    @Test
    fun `keeps the phone when it is grouped`() {
        val phone = playerData("phone", syncedTo = "leader", isLocal = true)

        assertEquals(
            listOf(phone, leader),
            listOf(phone, leader, synced).pageable(PlayerListOptions(showGrouped = false)),
        )
    }

    @Test
    fun `keeps a member whose leader is not in the list`() {
        val unreachableLeader = playerData("leader", isAvailable = false)

        assertEquals(listOf(synced), listOf(synced).pageable(PlayerListOptions(showGrouped = false)))
        assertEquals(listOf(synced), listOf(unreachableLeader, synced).pageable(PlayerListOptions(showGrouped = false)))
    }

    @Test
    fun `leaves out a member of a group that the phone leads`() {
        val phone = playerData("phone", isLocal = true)
        val member = playerData("member", syncedTo = "phone")

        assertEquals(listOf(phone), listOf(phone, member).pageable(PlayerListOptions(showGrouped = false)))
    }

    @Test
    fun `leaves out an unreachable player with the option on or off`() {
        val players = listOf(solo, playerData("unreachable", isAvailable = false))

        assertEquals(listOf(solo), players.pageable(PlayerListOptions(showGrouped = true)))
        assertEquals(listOf(solo), players.pageable(PlayerListOptions(showGrouped = false)))
    }

    private fun playerData(
        id: String,
        syncedTo: String? = null,
        activeGroup: String? = null,
        isLocal: Boolean = false,
        isAvailable: Boolean = true,
    ) = PlayerData(
        player = PlayerDataFixtures.player(id = id)
            .copy(syncedTo = syncedTo, activeGroup = activeGroup, isAvailable = isAvailable),
        queue = DataState.NoData(),
        parentBind = null,
        childrenBinds = emptyList(),
        isLocal = isLocal,
    )
}
