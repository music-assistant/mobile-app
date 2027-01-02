package io.music_assistant.client.discovery

import io.music_assistant.client.data.AwayPlayers
import io.music_assistant.client.data.AwayPlayersMode
import io.music_assistant.client.utils.NetworkLink
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class HomeDetectorTest {
    private val services = MutableStateFlow<List<MdnsService>>(emptyList())
    private val network = MutableStateFlow<NetworkLink?>(null)
    private val server = MutableStateFlow<String?>("home")
    private val inCar = MutableStateFlow(false)

    @Test
    fun `finding the server means home until the network changes`() = runTest {
        val detector = detector()
        network.value = WIFI
        advertise("home")
        runCurrent()
        assertEquals(HomePresence.HOME, detector.presence.value)

        advertise()
        advanceTimeBy(LONG)
        assertEquals(HomePresence.HOME, detector.presence.value)

        network.value = OTHER_WIFI
        runCurrent()
        assertEquals(HomePresence.HOME, detector.presence.value)
        advanceTimeBy(HomeDetector.SEARCH_TIMEOUT + 1.seconds)
        assertEquals(HomePresence.AWAY, detector.presence.value)
    }

    @Test
    fun `another server does not mean home`() = runTest {
        val detector = detector()
        advertise("office")
        network.value = WIFI
        advanceTimeBy(LONG)
        assertEquals(HomePresence.AWAY, detector.presence.value)
    }

    @Test
    fun `a late answer still means home`() = runTest {
        val detector = detector()
        network.value = WIFI
        advanceTimeBy(LONG)
        assertEquals(HomePresence.AWAY, detector.presence.value)

        advertise("home")
        runCurrent()
        assertEquals(HomePresence.HOME, detector.presence.value)
    }

    @Test
    fun `a short drop to mobile data at home does not count`() = runTest {
        val detector = detector()
        network.value = WIFI
        advertise("home")
        runCurrent()

        network.value = null
        advanceTimeBy(LONG)
        network.value = CELLULAR
        advanceTimeBy(1.seconds)
        network.value = OTHER_WIFI
        advanceTimeBy(LONG)
        assertEquals(HomePresence.HOME, detector.presence.value)
    }

    @Test
    fun `mobile data means away without a search`() = runTest {
        val detector = detector()
        advertise("home")
        network.value = CELLULAR
        advanceTimeBy(HomeDetector.CELLULAR_GRACE + 1.seconds)
        assertEquals(HomePresence.AWAY, detector.presence.value)
    }

    @Test
    fun `the background keeps the last value`() = runTest {
        val detector = detector()
        network.value = WIFI
        advertise("home")
        runCurrent()

        detector.setForeground(false)
        network.value = CELLULAR
        advanceTimeBy(LONG)
        assertEquals(HomePresence.HOME, detector.presence.value)

        detector.setForeground(true)
        advanceTimeBy(LONG)
        assertEquals(HomePresence.AWAY, detector.presence.value)
    }

    @Test
    fun `a car means away on the home network and in the background`() = runTest {
        val detector = detector()
        network.value = WIFI
        advertise("home")
        runCurrent()

        detector.setForeground(false)
        inCar.value = true
        runCurrent()
        assertEquals(HomePresence.AWAY, detector.presence.value)

        inCar.value = false
        detector.setForeground(true)
        runCurrent()
        assertEquals(HomePresence.HOME, detector.presence.value)
    }

    @Test
    fun `a car changes nothing while the setting is off`() = runTest {
        server.value = null
        val detector = detector()
        inCar.value = true
        advanceTimeBy(LONG)
        assertEquals(HomePresence.UNKNOWN, detector.presence.value)
    }

    @Test
    fun `the answer is resolved once the server is found`() = runTest {
        val detector = detector()
        network.value = WIFI
        advertise("home")
        runCurrent()

        assertEquals(true, detector.resolved.value)
        assertEquals(HomePresence.HOME, detector.presence.value)
    }

    @Test
    fun `the answer is not resolved while the search runs and is at the give up`() = runTest {
        val detector = detector()
        network.value = WIFI
        runCurrent()
        assertEquals(false, detector.resolved.value)

        advanceTimeBy(HomeDetector.SEARCH_TIMEOUT + 1.seconds)
        assertEquals(true, detector.resolved.value)
        assertEquals(HomePresence.AWAY, detector.presence.value)
    }

    @Test
    fun `a server that answers after the lookup time still resolves as home`() = runTest {
        val detector = detector()
        network.value = WIFI
        advanceTimeBy(5.seconds)
        assertEquals(false, detector.resolved.value)

        advertise("home")
        runCurrent()
        assertEquals(true, detector.resolved.value)
        assertEquals(HomePresence.HOME, detector.presence.value)
    }

    @Test
    fun `a car resolves at once also on the home network`() = runTest {
        inCar.value = true
        val detector = detector()
        network.value = WIFI
        advertise("home")
        runCurrent()

        assertEquals(true, detector.resolved.value)
        assertEquals(HomePresence.AWAY, detector.presence.value)
    }

    @Test
    fun `coming to the foreground unresolves the answer until the network is searched`() = runTest {
        val detector = detector()
        network.value = WIFI
        advertise("home")
        runCurrent()
        detector.setForeground(false)
        network.value = OTHER_WIFI
        advertise()
        runCurrent()
        assertEquals(true, detector.resolved.value)
        assertEquals(HomePresence.HOME, detector.presence.value)

        detector.setForeground(true)
        assertEquals(false, detector.resolved.value)

        advanceTimeBy(HomeDetector.SEARCH_TIMEOUT + 1.seconds)
        assertEquals(true, detector.resolved.value)
        assertEquals(HomePresence.AWAY, detector.presence.value)
    }

    @Test
    fun `a network that was already searched resolves at once`() = runTest {
        val detector = detector()
        network.value = WIFI
        advertise("home")
        runCurrent()
        detector.setForeground(false)
        runCurrent()

        detector.setForeground(true)
        runCurrent()

        assertEquals(true, detector.resolved.value)
        assertEquals(HomePresence.HOME, detector.presence.value)
    }

    @Test
    fun `a failed search resolves with the value unknown`() = runTest {
        val detector = detector { flow { error("mDNS blocked") } }
        network.value = WIFI
        runCurrent()

        assertEquals(true, detector.resolved.value)
        assertEquals(HomePresence.UNKNOWN, detector.presence.value)
    }

    @Test
    fun `a failed search leaves the value unknown`() = runTest {
        val detector = detector { flow { error("mDNS blocked") } }
        network.value = WIFI
        advanceTimeBy(LONG)
        assertEquals(HomePresence.UNKNOWN, detector.presence.value)
    }

    @Test
    fun `a search that the system holds back leaves the value and still tells the settings`() = runTest {
        val detector = detector { flow { awaitCancellation() } }
        network.value = WIFI
        advanceTimeBy(LONG)
        assertEquals(HomePresence.UNKNOWN, detector.presence.value)

        assertEquals(HomePresence.AWAY, detector.lookFor("home").first())
    }

    @Test
    fun `another server or the setting off starts from unknown`() = runTest {
        val detector = detector()
        network.value = CELLULAR
        advanceTimeBy(LONG)
        assertEquals(HomePresence.AWAY, detector.presence.value)

        server.value = null
        runCurrent()
        assertEquals(HomePresence.UNKNOWN, detector.presence.value)
    }

    @Test
    fun `show all players ends when the user comes home`() = runTest {
        val presence = MutableStateFlow(HomePresence.AWAY)
        val away = AwayPlayers(presence, backgroundScope)
        runCurrent()
        assertEquals(AwayPlayersMode.LOCAL_ONLY, away.mode.value)

        away.setShowAll(true)
        assertEquals(AwayPlayersMode.SHOW_ALL, away.mode.value)

        presence.value = HomePresence.HOME
        runCurrent()
        assertEquals(AwayPlayersMode.INACTIVE, away.mode.value)
        presence.value = HomePresence.AWAY
        assertEquals(AwayPlayersMode.LOCAL_ONLY, away.mode.value)
    }

    private fun advertise(vararg serverIds: String) {
        services.value = serverIds.map { MdnsService(txt = mapOf("server_id" to it)) }
    }

    private fun TestScope.detector(browse: () -> Flow<List<MdnsService>> = { services }) =
        HomeDetector({ browse() }, network, server, inCar, backgroundScope).also {
            it.setForeground(true)
            runCurrent()
        }

    private companion object {
        val WIFI = NetworkLink(id = 1, isCellular = false)
        val OTHER_WIFI = NetworkLink(id = 2, isCellular = false)
        val CELLULAR = NetworkLink(id = 3, isCellular = true)
        val LONG = 60.seconds
    }
}
