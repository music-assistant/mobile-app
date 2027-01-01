package io.music_assistant.client.widget

import io.music_assistant.client.data.AwayPlayersMode
import io.music_assistant.client.discovery.HomeDetector
import io.music_assistant.client.discovery.HomePresence
import io.music_assistant.client.discovery.MdnsBrowser
import io.music_assistant.client.discovery.MdnsService
import io.music_assistant.client.utils.NetworkLink
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class AwayAnswerTest {
    private val services = MutableStateFlow<List<MdnsService>>(emptyList())
    private val network = MutableStateFlow<NetworkLink?>(null)
    private val inCar = MutableStateFlow(false)

    private fun TestScope.detector() = HomeDetector(
        MdnsBrowser { services },
        network,
        MutableStateFlow<String?>(SERVER),
        inCar,
        backgroundScope,
    ).also {
        it.setForeground(true)
        runCurrent()
    }

    private fun advertise(vararg serverIds: String) {
        services.value = serverIds.map { MdnsService(txt = mapOf("server_id" to it)) }
    }

    private suspend fun HomeDetector.await(
        serverId: String? = SERVER,
        awayServers: Set<String> = setOf(SERVER),
        sendspinEnabled: Boolean = true,
        check: AwayCheck = AwayCheck(this),
    ) = check.await(serverId, awayServers, sendspinEnabled, network.value, inCar.value)

    @Test
    fun `a stale home answer does not pass after the user left the network`() = runTest {
        val detector = detector()
        network.value = HOME_WIFI
        advertise(SERVER)
        runCurrent()
        assertEquals(HomePresence.HOME, detector.presence.value)

        detector.setForeground(false)
        network.value = OTHER_WIFI
        advertise()
        runCurrent()
        detector.setForeground(true)
        val job = launch { detector.await() }
        runCurrent()
        assertTrue(job.isActive, "the press passed on the last answer")

        advanceTimeBy(HomeDetector.SEARCH_TIMEOUT + 1.seconds)
        runCurrent()
        assertFalse(job.isActive)
        assertEquals(HomePresence.AWAY, detector.presence.value)
    }

    @Test
    fun `a press at home passes when the server is found`() = runTest {
        val detector = detector()
        network.value = HOME_WIFI
        advertise(SERVER)

        val job = launch { detector.await() }
        runCurrent()

        assertFalse(job.isActive)
        assertEquals(HomePresence.HOME, detector.presence.value)
    }

    @Test
    fun `a car on the home network passes as away without waiting for the server search`() = runTest {
        inCar.value = true
        val detector = detector()
        network.value = HOME_WIFI
        advertise(SERVER)

        val job = launch { detector.await() }
        runCurrent()

        assertFalse(job.isActive)
        assertEquals(HomePresence.AWAY, detector.presence.value)
    }

    @Test
    fun `a slow server at home still passes as home`() = runTest {
        val detector = detector()
        network.value = HOME_WIFI
        runCurrent()
        val job = launch { detector.await() }
        advanceTimeBy(5.seconds)
        assertTrue(job.isActive)

        advertise(SERVER)
        runCurrent()

        assertFalse(job.isActive)
        assertEquals(HomePresence.HOME, detector.presence.value)
    }

    @Test
    fun `a stale away answer does not pass when the user is back home`() = runTest {
        val detector = detector()
        network.value = OTHER_WIFI
        advanceTimeBy(HomeDetector.SEARCH_TIMEOUT + 1.seconds)
        assertEquals(HomePresence.AWAY, detector.presence.value)

        network.value = HOME_WIFI
        advertise(SERVER)
        val job = launch { detector.await() }
        runCurrent()

        assertFalse(job.isActive)
        assertEquals(HomePresence.HOME, detector.presence.value)
    }

    @Test
    fun `a second press on a network where the phone is away does not search again`() = runTest {
        val detector = detector()
        val check = AwayCheck(detector)
        network.value = OTHER_WIFI
        runCurrent()
        val first = launch { detector.await(check = check) }
        advanceTimeBy(HomeDetector.SEARCH_TIMEOUT + 1.seconds)
        runCurrent()
        assertFalse(first.isActive)
        assertEquals(HomePresence.AWAY, detector.presence.value)

        detector.setForeground(false)
        runCurrent()
        detector.setForeground(true)
        val second = launch { detector.await(check = check) }
        runCurrent()

        assertFalse(second.isActive, "the press waited for a search that it already knew")
        assertFalse(detector.resolved.value)
    }

    @Test
    fun `a press on another network searches again`() = runTest {
        val detector = detector()
        val check = AwayCheck(detector)
        network.value = OTHER_WIFI
        runCurrent()
        val first = launch { detector.await(check = check) }
        advanceTimeBy(HomeDetector.SEARCH_TIMEOUT + 1.seconds)
        runCurrent()
        assertFalse(first.isActive)

        detector.setForeground(false)
        runCurrent()
        network.value = THIRD_WIFI
        runCurrent()
        detector.setForeground(true)
        val second = launch { detector.await(check = check) }
        runCurrent()

        assertTrue(second.isActive)
    }

    @Test
    fun `a press in a car does not make the network count as away`() = runTest {
        val detector = detector()
        val check = AwayCheck(detector)
        inCar.value = true
        network.value = HOME_WIFI
        runCurrent()
        val first = launch { detector.await(check = check) }
        runCurrent()
        assertFalse(first.isActive)
        assertEquals(HomePresence.AWAY, detector.presence.value)

        detector.setForeground(false)
        inCar.value = false
        runCurrent()
        detector.setForeground(true)
        val second = launch { detector.await(check = check) }
        runCurrent()

        assertTrue(second.isActive, "the press trusted an answer that came from the car")
    }

    @Test
    fun `nothing waits while the away setting is off or does not apply`() = runTest {
        val detector = detector()
        network.value = OTHER_WIFI
        runCurrent()

        detector.await(awayServers = emptySet())
        detector.await(sendspinEnabled = false)
        detector.await(serverId = null)
        assertEquals(HomePresence.UNKNOWN, detector.presence.value)
    }

    @Test
    fun `a search that the system holds back does not drop the press`() = runTest {
        val detector = HomeDetector(
            MdnsBrowser { flow { awaitCancellation() } },
            network,
            MutableStateFlow<String?>(SERVER),
            inCar,
            backgroundScope,
        )
        detector.setForeground(true)
        network.value = HOME_WIFI
        runCurrent()
        val job = launch { detector.await() }
        runCurrent()
        assertTrue(job.isActive)

        advanceTimeBy(HomeDetector.SEARCH_TIMEOUT + 3.seconds)
        runCurrent()

        assertFalse(job.isActive)
        assertEquals(HomePresence.UNKNOWN, detector.presence.value)
    }

    @Test
    fun `away the press waits until the session player is the local one`() = runTest {
        val mode = MutableStateFlow(AwayPlayersMode.LOCAL_ONLY)
        val player = MutableStateFlow<String?>("kitchen")
        val job = launch { awaitAwayPlayer(mode, player) { it == "phone" } }
        runCurrent()
        assertTrue(job.isActive, "the press passed on the player at home")

        player.value = "phone"
        runCurrent()

        assertFalse(job.isActive)
    }

    @Test
    fun `at home or with every player shown the press does not wait for the player`() = runTest {
        val player = MutableStateFlow<String?>("kitchen")

        awaitAwayPlayer(MutableStateFlow(AwayPlayersMode.INACTIVE), player) { it == "phone" }
        awaitAwayPlayer(MutableStateFlow(AwayPlayersMode.SHOW_ALL), player) { it == "phone" }
    }

    @Test
    fun `away with no player at all does not wait`() = runTest {
        val noPlayer = MutableStateFlow<String?>(null)

        awaitAwayPlayer(MutableStateFlow(AwayPlayersMode.LOCAL_ONLY), noPlayer) { it == "phone" }
    }

    private companion object {
        const val SERVER = "home"
        val HOME_WIFI = NetworkLink(id = 1, isCellular = false)
        val OTHER_WIFI = NetworkLink(id = 2, isCellular = false)
        val THIRD_WIFI = NetworkLink(id = 4, isCellular = false)
    }
}
