package io.music_assistant.client.data.play

import io.music_assistant.client.api.DeepLinkDestination
import io.music_assistant.client.data.model.client.Player
import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.client.PlayerDataFixtures.playerData
import io.music_assistant.client.data.model.client.QueueOption
import io.music_assistant.client.ui.compose.common.DataState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PlayLinkRunnerTest {
    private val bar = playerData(name = "Bar")
    private val players = MutableStateFlow<DataState<List<PlayerData>>>(DataState.Loading())
    private val selectedId = MutableStateFlow<String?>(null)
    private val selected = mutableListOf<Player>()
    private val sent = mutableListOf<PlayRequest>()
    private val runner = PlayLinkRunner(players, selectedId, { selected += it }, { sent += it })

    @Test
    fun `play waits for the player list then selects and plays`() = runTest {
        val result = async { runner.play(DeepLinkDestination.Play("library://radio/12", "bar", QueueOption.ADD)) }
        runCurrent()
        assertTrue(sent.isEmpty())

        players.value = DataState.Data(listOf(bar))
        runCurrent()

        assertEquals(bar, result.await())
        assertEquals(listOf(bar.player), selected)
        assertEquals(
            listOf(
                PlayRequest(
                    queueOrPlayerId = bar.queueOrPlayerId,
                    media = listOf("library://radio/12"),
                    option = QueueOption.ADD,
                ),
            ),
            sent,
        )
    }

    @Test
    fun `play without a player uses the selected player`() = runTest {
        players.value = DataState.Data(listOf(bar))
        selectedId.value = bar.playerId

        assertEquals(bar, runner.play(DeepLinkDestination.Play("library://radio/12")))
        assertEquals(QueueOption.REPLACE, sent.single().option)
    }

    @Test
    fun `play gives null and sends nothing when no player matches in time`() = runTest {
        players.value = DataState.Data(listOf(bar))
        val result = async { runner.play(DeepLinkDestination.Play("library://radio/12", "Garage")) }

        advanceTimeBy(PlayLinkRunner.PLAYER_TIMEOUT.inWholeMilliseconds + 1)

        assertNull(result.await())
        assertTrue(selected.isEmpty())
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `awaitTarget does not select or play`() = runTest {
        players.value = DataState.Data(listOf(bar))

        assertEquals(bar, runner.awaitTarget("Bar"))
        assertTrue(selected.isEmpty())
        assertTrue(sent.isEmpty())
    }
}
