package io.music_assistant.client.data.model.client

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The gate of the step buttons must match the server's step path: it needs `VOLUME_STEP` and no
 * `VOLUME_SET`, because a step from an unreported level starts at 0, and a group needs its group
 * level, which the slider covers.
 */
class PlayerVolumeAccessTest {
    @Test
    fun stepOnlyPlayerGetsStepButtons() {
        val player = PlayerDataFixtures.player(
            canSetVolume = false,
            canStepVolume = true,
            volumeLevel = null,
        )

        assertTrue(player.isVolumeStepOnly)
        assertFalse(player.isVolumeSliderAccessible)
        assertTrue(player.isVolumeStepAccessible)
    }

    @Test
    fun settablePlayerWithoutLevelGetsNoControl() {
        val player = PlayerDataFixtures.player(
            canSetVolume = true,
            canStepVolume = true,
            volumeLevel = null,
        )

        assertFalse(player.isVolumeStepOnly)
        assertFalse(player.isVolumeSliderAccessible)
        assertFalse(player.isVolumeStepAccessible)
    }

    @Test
    fun groupWithoutGroupVolumeGetsNoControl() {
        val group = PlayerDataFixtures.player(
            playerType = PlayerType.GROUP,
            canSetVolume = false,
            canStepVolume = true,
            volumeLevel = null,
        )

        assertFalse(group.isVolumeStepOnly)
        assertFalse(group.isVolumeSliderAccessible)
        assertFalse(group.isVolumeStepAccessible)
    }

    @Test
    fun stepOnlyLeaderOfAGroupGetsNoStepButtons() {
        val leader = PlayerDataFixtures.player(
            canSetVolume = false,
            canStepVolume = true,
            volumeLevel = null,
        ).copy(groupMembers = setOf("member"))

        assertFalse(leader.isVolumeStepOnly)
        assertFalse(leader.isVolumeStepAccessible)
    }

    @Test
    fun poweredOffStepOnlyPlayerGetsNoControl() {
        val player = PlayerDataFixtures.player(
            canSetVolume = false,
            canStepVolume = true,
            volumeLevel = null,
            canPower = true,
            isPowered = false,
        )

        assertFalse(player.isVolumeStepAccessible)
    }

    @Test
    fun sliderPlayerAlsoSteps() {
        val player = PlayerDataFixtures.player()

        assertFalse(player.isVolumeStepOnly)
        assertTrue(player.isVolumeSliderAccessible)
        assertTrue(player.isVolumeStepAccessible)
    }
}
