package io.music_assistant.client.ui.compose.home.players

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import io.music_assistant.client.data.model.client.PlayerDataFixtures
import io.music_assistant.client.data.model.client.PlayerType
import io.music_assistant.client.ui.compose.common.action.PlayerAction
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GroupSettingsVolumeTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun stepOnlyLeaderStepsInItsVolumePanel() {
        var action: PlayerAction? = null
        // The server reports a level for a step control too, so the panel must not treat it as a
        // disabled slider.
        val leader = PlayerDataFixtures.playerData(
            canSetVolume = false,
            canStepVolume = true,
            volumeLevel = 0f,
        )
        rule.setContent {
            GroupSettings(player = leader, playerAction = { _, sent -> action = sent })
        }

        rule.onNodeWithContentDescription("Volume of ${leader.player.name}").performClick()
        rule.onNodeWithContentDescription("Volume up").performClick()

        rule.runOnIdle { assertEquals(PlayerAction.VolumeUp, action) }
    }

    @Test
    fun stepOnlyMemberStepsInItsVolumePanel() {
        var targetId: String? = null
        var action: PlayerAction? = null
        val member = PlayerDataFixtures.bind(volumeStepAccessible = true, volume = 0f)
            .copy(isBound = true)
        val leader = PlayerDataFixtures.playerData(groupChildren = listOf(member))
        rule.setContent {
            GroupSettings(
                player = leader,
                playerAction = { id, sent ->
                    targetId = id
                    action = sent
                },
            )
        }

        rule.onNodeWithContentDescription("Volume of ${member.name}").performClick()
        rule.onNodeWithContentDescription("Volume down").performClick()

        rule.runOnIdle {
            assertEquals(member.id, targetId)
            assertEquals(PlayerAction.VolumeDown, action)
        }
    }

    @Test
    fun groupWithoutGroupVolumeHasNoVolumeButton() {
        val group = PlayerDataFixtures.playerData(
            playerType = PlayerType.GROUP,
            canSetVolume = false,
            canStepVolume = true,
            volumeLevel = null,
        )
        rule.setContent { GroupSettings(player = group) }

        rule.onNodeWithContentDescription("Volume of ${group.player.name}").assertDoesNotExist()
    }
}
