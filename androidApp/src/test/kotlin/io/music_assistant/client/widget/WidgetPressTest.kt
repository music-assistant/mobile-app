package io.music_assistant.client.widget

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WidgetPressTest {
    private class FakeEnvironment : PressEnvironment {
        override val ready = MutableStateFlow(false)
        override val playerId = MutableStateFlow<String?>(null)
        override var playerPlaying = false
        val events = mutableListOf<String>()
        var onRecovery: () -> Unit = {}
        var onAwayCheck: suspend () -> Unit = {}
        var switched = 0

        override fun requestRecovery() {
            events += "recovery"
            onRecovery()
        }

        override suspend fun awaitAwayCheck() {
            events += "away"
            onAwayCheck()
        }

        override fun setSearching(searching: Boolean) {
            events += "searching=$searching"
        }

        override fun setConnecting(connecting: Boolean) {
            events += "connecting=$connecting"
        }

        override fun switchPlayer() {
            switched++
        }
    }

    private class FakeControls : PressControls {
        val calls = mutableListOf<String>()
        override fun play() { calls += "play" }
        override fun pause() { calls += "pause" }
        override fun skipToPrevious() { calls += "previous" }
        override fun skipToNext() { calls += "next" }
        override fun seekBack() { calls += "seekBack" }
        override fun seekForward() { calls += "seekForward" }
    }

    private val environment = FakeEnvironment()
    private val controls = FakeControls()
    private fun press(onScreen: Boolean = true) = WidgetPress(environment) { onScreen }

    @Test
    fun `a tap after a failed connection asks for a reconnect and then sends the command`() = runTest {
        environment.onRecovery = {
            environment.ready.value = true
            environment.playerId.value = "phone"
        }

        press().run(WidgetCommand.NEXT, controls)

        assertEquals(listOf("connecting=true", "recovery", "away", "connecting=false"), environment.events)
        assertEquals(listOf("next"), controls.calls)
    }

    @Test
    fun `a tap that times out sends nothing and stops the spinner`() = runTest {
        press().run(WidgetCommand.NEXT, controls)

        assertEquals(emptyList(), controls.calls)
        assertEquals(listOf("connecting=true", "recovery", "connecting=false"), environment.events)
    }

    @Test
    fun `a tap waits for the away check before it picks the player`() = runTest {
        environment.ready.value = true
        environment.onAwayCheck = {
            delay(3_000)
            environment.playerId.value = "phone"
        }

        press().run(WidgetCommand.PLAY_PAUSE, controls)

        assertEquals(listOf("play"), controls.calls)
    }

    @Test
    fun `a tap gives up when the away check does not finish`() = runTest {
        environment.ready.value = true
        environment.playerId.value = "home speaker"
        environment.onAwayCheck = { delay(WidgetPress.AWAY_MS * 2) }

        press().run(WidgetCommand.PLAY_PAUSE, controls)

        assertEquals(emptyList(), controls.calls)
    }

    @Test
    fun `a slow connection and a full away check still send the command`() = runTest {
        environment.playerId.value = "phone"
        launch {
            delay(WidgetPress.CONNECT_MS - 1_000)
            environment.ready.value = true
        }
        environment.onAwayCheck = { delay(WidgetPress.AWAY_MS - 1_000) }

        press().run(WidgetCommand.NEXT, controls)

        assertEquals(listOf("next"), controls.calls)
    }

    @Test
    fun `play pause pauses a playing player and plays a paused one`() = runTest {
        environment.ready.value = true
        environment.playerId.value = "phone"

        environment.playerPlaying = true
        press().run(WidgetCommand.PLAY_PAUSE, controls)
        environment.playerPlaying = false
        press().run(WidgetCommand.PLAY_PAUSE, controls)

        assertEquals(listOf("pause", "play"), controls.calls)
    }

    @Test
    fun `each command reaches its control`() = runTest {
        environment.ready.value = true
        environment.playerId.value = "phone"

        listOf(
            WidgetCommand.PREVIOUS,
            WidgetCommand.NEXT,
            WidgetCommand.SEEK_BACK,
            WidgetCommand.SEEK_FORWARD,
        ).forEach { press().run(it, controls) }
        press().run(WidgetCommand.SWITCH_PLAYER, controls)

        assertEquals(listOf("previous", "next", "seekBack", "seekForward"), controls.calls)
        assertEquals(1, environment.switched)
    }

    @Test
    fun `without a screen the home search runs for the time of the press`() = runTest {
        environment.ready.value = true
        environment.playerId.value = "phone"

        press(onScreen = false).run(WidgetCommand.NEXT, controls)

        assertTrue(environment.events.first() == "searching=true")
        assertTrue(environment.events.last() == "searching=false")
    }

    @Test
    fun `with a screen the press leaves the home search alone`() = runTest {
        environment.ready.value = true
        environment.playerId.value = "phone"

        press(onScreen = true).run(WidgetCommand.NEXT, controls)

        assertTrue(environment.events.none { it.startsWith("searching") })
    }
}
