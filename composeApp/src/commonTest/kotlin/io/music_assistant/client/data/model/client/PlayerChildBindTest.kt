package io.music_assistant.client.data.model.client

import kotlin.test.Test
import kotlin.test.assertEquals

/** [Player.asChildBindFor]: the row of one member in the group sheet. */
class PlayerChildBindTest {
    private val members = setOf("leader", "member")
    private val group = PlayerDataFixtures.player(id = "group", playerType = PlayerType.GROUP)
        .copy(groupMembers = members)

    @Test
    fun `the leader of a group player shows its own mute state`() {
        // The leader lists the members too, so it also carries the mute state of the group.
        val leader = PlayerDataFixtures.player(id = "leader").copy(groupMembers = members)

        assertEquals(
            true,
            leader.copy(volumeMuted = true, groupVolumeMuted = false).asChildBindFor(group)?.isMuted,
        )
        assertEquals(
            false,
            leader.copy(volumeMuted = false, groupVolumeMuted = true).asChildBindFor(group)?.isMuted,
        )
    }
}
