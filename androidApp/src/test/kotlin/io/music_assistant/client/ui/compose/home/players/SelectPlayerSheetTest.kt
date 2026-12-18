package io.music_assistant.client.ui.compose.home.players

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.data.model.client.AppMediaItemFixtures
import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.client.PlayerDataFixtures
import io.music_assistant.client.data.model.client.PlayerDataFixtures.toQueue
import io.music_assistant.client.data.model.client.PlayerDataFixtures.toQueueTrack
import io.music_assistant.client.support.get
import io.music_assistant.client.ui.compose.common.OverflowMenuSemantics
import io.music_assistant.client.ui.compose.common.action.PlayerAction
import io.music_assistant.client.ui.compose.common.providers.MdiCodepoints
import io.music_assistant.client.ui.compose.support.inScrollable
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.cd_more
import musicassistantclient.composeapp.generated.resources.players_group_settings
import musicassistantclient.composeapp.generated.resources.players_show_grouped
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinApplication
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.koinConfiguration
import org.koin.dsl.module

@RunWith(AndroidJUnit4::class)
class SelectPlayerSheetTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `scrolls long list of players`() {
        val players = 0.until(25).map {
            PlayerDataFixtures.playerData()
        }

        composeTestRule.setContent {
            KoinApplication(
                configuration = koinConfiguration(declaration = {
                modules(
                    module {
                    singleOf(
                        ::MdiCodepoints,
                    )
                },
                )
            }),
                content = {
                SelectPlayerSheet(
                    selectedPlayer = players[0],
                    players,
                )
            },
            )
        }

        composeTestRule.inScrollable("PlayersList") {
            onNode(hasText(players.last().player.name)).assertIsDisplayed()
        }
    }

    @Test
    fun `lists unavailable players unless hidden`() {
        val (selected, available, unavailable) = playersWithOneUnavailable()
        val players = listOf(selected, available, unavailable)

        setDialog(selected, players, hideUnavailable = false)

        composeTestRule.onNodeWithText(unavailable.player.name).assertIsDisplayed()
    }

    @Test
    fun `hides unavailable players`() {
        val (selected, available, unavailable) = playersWithOneUnavailable()
        val players = listOf(selected, available, unavailable)

        setDialog(selected, players, hideUnavailable = true)

        composeTestRule.onNodeWithText(available.player.name).assertIsDisplayed()
        composeTestRule.onNodeWithText(unavailable.player.name).assertDoesNotExist()
    }

    @Test
    fun `keeps the selected player when it is unavailable`() {
        val (_, available, unavailable) = playersWithOneUnavailable()
        val players = listOf(available, unavailable)

        setDialog(unavailable, players, hideUnavailable = true)

        composeTestRule.onNodeWithText(unavailable.player.name).assertIsDisplayed()
    }

    @Test
    fun `opens on the group settings of the start player`() {
        val player = PlayerDataFixtures.playerData()
        composeTestRule.setContent {
            KoinApplication(
                configuration = koinConfiguration(declaration = {
                    modules(module { singleOf(::MdiCodepoints) })
                }),
                content = {
                    SelectPlayerSheet(
                        selectedPlayer = player,
                        players = listOf(player),
                        start = PlayerSheetStart.Group(player.playerId),
                    )
                },
            )
        }

        composeTestRule.onNodeWithText(Res.string.players_group_settings.get()).assertIsDisplayed()
    }

    @Test
    fun `shows nothing playing and no transport button for an empty queue`() {
        val idle = PlayerDataFixtures.playerData()

        setDialog(idle, listOf(idle), hideUnavailable = false)

        composeTestRule.onNodeWithText("Nothing playing").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Pause").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Play").assertDoesNotExist()
    }

    @Test
    fun `shows the current title and sends play pause for the row player`() {
        val track = AppMediaItemFixtures.track()
        val playing = PlayerDataFixtures.playerData(listOf(track.toQueueTrack()).toQueue())
        val sent = mutableListOf<Pair<PlayerData, PlayerAction>>()

        setDialog(playing, listOf(playing), hideUnavailable = false) { data, action -> sent += data to action }
        composeTestRule.onNodeWithText(track.displayName).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Pause").performClick()

        assertEquals(listOf(playing to PlayerAction.TogglePlayPause), sent)
    }

    @Test
    fun `shows no transport or group button for an unavailable player`() {
        val track = AppMediaItemFixtures.track()
        val selected = PlayerDataFixtures.playerData()
        val unavailable = PlayerDataFixtures.playerData(listOf(track.toQueueTrack()).toQueue()).let {
            it.copy(player = it.player.copy(isAvailable = false))
        }

        setDialog(selected, listOf(selected, unavailable), hideUnavailable = false)

        composeTestRule.onNodeWithText(track.displayName).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Pause").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Play").assertDoesNotExist()
        // Only the selected row keeps its group button.
        composeTestRule.onAllNodesWithContentDescription(Res.string.players_group_settings.get()).assertCountEquals(1)
    }

    @Test
    fun `offers the grouped players option unmarked and toggles it on a tap`() {
        val player = PlayerDataFixtures.playerData()
        var toggles = 0

        // "Hide unavailable" is on, so the menu has a check mark that is not of this option.
        setDialog(player, listOf(player), hideUnavailable = true, onToggleShowGroupedPlayers = { toggles++ })
        composeTestRule.onNodeWithContentDescription(Res.string.cd_more.get()).performClick()
        groupedPlayersCheckMark().assertDoesNotExist()
        composeTestRule.onNodeWithText(Res.string.players_show_grouped.get()).performClick()

        assertEquals(1, toggles)
    }

    @Test
    fun `marks the grouped players option while it is on`() {
        val player = PlayerDataFixtures.playerData()

        setDialog(player, listOf(player), hideUnavailable = false, showGroupedPlayers = true)
        composeTestRule.onNodeWithContentDescription(Res.string.cd_more.get()).performClick()

        groupedPlayersCheckMark().assertIsDisplayed()
    }

    @Test
    fun `a drag keeps the place of a player that the list leaves out`() {
        val (first, second, third) = List(3) { PlayerDataFixtures.playerData() }
        val leftOut = PlayerDataFixtures.playerData()
        val saved = mutableListOf<List<String>>()

        setDialog(
            selected = first,
            players = listOf(first, second, third),
            hideUnavailable = false,
            playerOrder = listOf(first, leftOut, second, third).map { it.playerId },
            onReorder = { saved += it },
        )
        val rowHeight = rowTop(second) - rowTop(first)

        // The handle ends the row: 16 dp wide, 16 dp from the edge. Drag the third row above the second.
        val row = composeTestRule.onNodeWithText(third.player.name)
        row.performTouchInput { down(Offset(width - 24.dp.toPx(), centerY)) }
        repeat(3) { row.performTouchInput { moveBy(Offset(0f, -rowHeight.toPx() * 0.5f)) } }
        composeTestRule.waitForIdle()
        row.performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertEquals(listOf(listOf(first, third, leftOut, second).map { it.playerId }), saved)
    }

    @Test
    fun `a drag does not move a player into the other availability group`() {
        val active = PlayerDataFixtures.playerData()
        val otherActive = PlayerDataFixtures.playerData()
        val unavailable = PlayerDataFixtures.playerData().let {
            it.copy(player = it.player.copy(isAvailable = false))
        }
        val saved = mutableListOf<List<String>>()

        setDialog(
            selected = active,
            players = listOf(active, otherActive, unavailable),
            hideUnavailable = false,
            onReorder = { saved += it },
        )
        val rowHeight = rowTop(otherActive) - rowTop(active)
        val row = composeTestRule.onNodeWithText(unavailable.player.name)
        row.performTouchInput { down(Offset(width - 24.dp.toPx(), centerY)) }
        repeat(6) { row.performTouchInput { moveBy(Offset(0f, -rowHeight.toPx() * 0.5f)) } }
        composeTestRule.waitForIdle()
        row.performTouchInput { up() }
        composeTestRule.waitForIdle()

        assertTrue(saved.isEmpty())
    }

    private fun rowTop(player: PlayerData) =
        composeTestRule.onNodeWithText(player.player.name).getBoundsInRoot().top

    private fun groupedPlayersCheckMark() = composeTestRule.onNode(
        hasTestTag(OverflowMenuSemantics.TRAILING_ICON_TAG)
            .and(hasAnySibling(hasText(Res.string.players_show_grouped.get()))),
        useUnmergedTree = true,
    )

    private fun playersWithOneUnavailable(): Triple<PlayerData, PlayerData, PlayerData> {
        val unavailable = PlayerDataFixtures.playerData().let {
            it.copy(player = it.player.copy(isAvailable = false))
        }
        return Triple(PlayerDataFixtures.playerData(), PlayerDataFixtures.playerData(), unavailable)
    }

    private fun setDialog(
        selected: PlayerData,
        players: List<PlayerData>,
        hideUnavailable: Boolean,
        playerOrder: List<String> = players.map { it.playerId },
        showGroupedPlayers: Boolean = false,
        onToggleShowGroupedPlayers: () -> Unit = {},
        onReorder: (List<String>) -> Unit = {},
        onTransportAction: (PlayerData, PlayerAction) -> Unit = { _, _ -> },
    ) {
        composeTestRule.setContent {
            KoinApplication(
                configuration = koinConfiguration(declaration = {
                    modules(module { singleOf(::MdiCodepoints) })
                }),
                content = {
                    SelectPlayerSheet(
                        selectedPlayer = selected,
                        players = players,
                        playerOrder = playerOrder,
                        onReorder = onReorder,
                        hideUnavailable = hideUnavailable,
                        showGroupedPlayers = showGroupedPlayers,
                        onToggleShowGroupedPlayers = onToggleShowGroupedPlayers,
                        onTransportAction = onTransportAction,
                    )
                },
            )
        }
    }
}
