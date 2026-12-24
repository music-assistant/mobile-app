package io.music_assistant.sendspin.connection

import io.music_assistant.sendspin.api.ChannelRequest
import io.music_assistant.sendspin.api.Endpoint
import io.music_assistant.sendspin.api.FailureCause
import io.music_assistant.sendspin.api.MonotonicClock
import io.music_assistant.sendspin.api.WireVersion
import io.music_assistant.sendspin.fakes.FakeNoiseServer
import io.music_assistant.sendspin.fakes.FakeTransport
import io.music_assistant.sendspin.identity.FakeSendspinKeyStore
import io.music_assistant.sendspin.identity.SendspinTrustStore
import io.music_assistant.sendspin.noise.crypto.CryptographyKotlinNoiseCrypto
import io.music_assistant.sendspin.noise.crypto.X25519KeyPair
import io.music_assistant.sendspin.session.Activation
import io.music_assistant.sendspin.session.NoiseSession
import io.music_assistant.sendspin.session.SessionConfig
import io.music_assistant.sendspin.session.SessionHandler
import io.music_assistant.sendspin.session.SessionInfo
import io.music_assistant.sendspin.transport.TransportConnector
import io.music_assistant.sendspin.wire.AudioChunk
import io.music_assistant.sendspin.wire.ServerMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionSupervisorTest {
    private val crypto = CryptographyKotlinNoiseCrypto()
    private val online = MutableStateFlow(true)
    private val connectionChecks = MutableStateFlow(0)
    private val sessionConfig = SessionConfig(WireVersion.LEGACY_9, "Device", playerSupport = null, deviceInfo = null)
    private var pairCalls = 0
    private val noopHandler = object : SessionHandler {
        override fun onReady(info: SessionInfo) = Unit
        override fun onActivated(activation: Activation) = Unit
        override suspend fun onMessage(message: ServerMessage) = Unit
        override fun onAudio(chunk: AudioChunk) = Unit
    }

    private class Harness(
        val trustStore: SendspinTrustStore,
        val serverStatic: X25519KeyPair,
        val supervisor: ConnectionSupervisor,
        val transports: MutableList<FakeTransport>,
        val states: MutableList<Pair<ConnectionState, Long>>,
        val job: Job,
    ) {
        /** Every ConnectionState reached, with the virtual time it was reached at. */
        fun statesOf(type: (ConnectionState) -> Boolean) = states.filter { type(it.first) }
    }

    private suspend fun TestScope.harness(
        unpairedAccess: Boolean = true,
        endpoint: Endpoint? = null,
        connect: suspend (attempt: Int) -> FakeTransport = { FakeTransport() },
        companion: suspend CoroutineScope.(NoiseSession) -> Unit = { awaitCancellation() },
    ): Harness {
        val trustStore = SendspinTrustStore.load(FakeSendspinKeyStore(), crypto)
        trustStore.setUnpairedAccessEnabled(unpairedAccess)
        val transports = mutableListOf<FakeTransport>()
        var attempts = 0
        val connector = TransportConnector(openWebSocket = { _ -> connect(attempts++).also { transports += it } })
        val clock = MonotonicClock { testScheduler.currentTime * 1_000 }
        val supervisor = ConnectionSupervisor(
            connector,
            trustStore,
            crypto,
            online,
            clock,
            approvePairing = { pairCalls++ },
            connectionChecks = connectionChecks,
            random = Random(42),
        )
        val states = mutableListOf<Pair<ConnectionState, Long>>()
        val job = launch {
            launch { supervisor.state.collect { states += it to testScheduler.currentTime } }
            supervisor.run(
                endpoint ?: Endpoint.WebRtc(WireVersion.LEGACY_9) { connect(attempts++).also { transports += it } },
                sessionConfig,
                noopHandler,
                companion = companion,
            )
        }
        runCurrent()
        return Harness(trustStore, crypto.generateX25519KeyPair(), supervisor, transports, states, job)
    }

    private fun Harness.server(transport: FakeTransport) =
        FakeNoiseServer(crypto, transport, serverStatic, trustStore.identity.keyPair.publicKey)

    @Test
    fun unsupportedEndpointFailsWithoutOpeningTransport() = runTest {
        val h = harness(endpoint = Endpoint.Unsupported("server too old"))
        advanceTimeBy(120_000)
        runCurrent()

        assertEquals(
            FailureCause.IncompatibleProtocol,
            assertIs<ConnectionState.Failed>(h.supervisor.state.value).cause,
        )
        assertTrue(h.transports.isEmpty())
        h.job.cancel()
    }

    @Test
    fun unsupportedCoreVersionStopsRetrying() = runTest {
        val h = harness()
        val transport = h.transports.single()
        transport.serverSends(
            """{"type":"server/init","payload":{"version":999,"server_id":"unused"}}""",
        )
        runCurrent()
        advanceTimeBy(120_000)
        runCurrent()

        assertEquals(
            FailureCause.IncompatibleProtocol,
            assertIs<ConnectionState.Failed>(h.supervisor.state.value).cause,
        )
        assertEquals(1, h.transports.size)
        assertTrue(transport.closed)
        h.job.cancel()
    }

    @Test
    fun connectFailuresBackOffExponentiallyAndCap() = runTest {
        val h = harness(connect = { error("refused") })
        advanceTimeBy(200_000)
        h.job.cancel()

        val backoffs = h.statesOf { it is ConnectionState.Backoff }.map { it.first as ConnectionState.Backoff }
        assertTrue(backoffs.size >= 8)
        backoffs.take(5).forEachIndexed { i, b ->
            assertEquals(i, b.attempt)
            val delayMs = (b.retryAtMicros / 1_000) - h.states.first { it.first == b }.second
            val base = 1_000L shl i
            assertTrue(delayMs in (base * 0.8).toLong()..(base * 1.2).toLong(), "attempt $i delay $delayMs")
        }
        assertTrue(backoffs.drop(6).all { (it.reason is DropReason.ConnectFailed) })
        val lateDelay = (backoffs[7].retryAtMicros / 1_000) - h.states.first { it.first == backoffs[7] }.second
        assertTrue(lateDelay in 24_000L..36_000L, "capped: $lateDelay")
    }

    @Test
    fun aConnectionCheckEndsALongBackoffAndResetsTheAttempts() = runTest {
        var attempts = 0
        val h = harness(connect = {
            attempts++
            error("refused")
        })
        advanceTimeBy(200_000)
        val capped = assertIs<ConnectionState.Backoff>(h.supervisor.state.value)
        assertTrue(capped.attempt >= 6, "the backoff is capped, attempt ${capped.attempt}")
        val before = attempts

        connectionChecks.value++
        runCurrent()

        assertEquals(before + 1, attempts, "the check retries at once")
        assertEquals(0, assertIs<ConnectionState.Backoff>(h.supervisor.state.value).attempt)
        h.job.cancel()
    }

    @Test
    fun connectTimeoutIsAFailedAttemptNotACancellation() = runTest {
        var attempts = 0
        val h = harness(connect = {
            attempts++
            withTimeout(1_000) { awaitCancellation() }
        })
        advanceTimeBy(20_000)
        h.job.cancel()

        assertTrue(attempts >= 2, "a timed-out connect is retried, attempts=$attempts")
        val backoffs = h.statesOf { it is ConnectionState.Backoff }.map { it.first as ConnectionState.Backoff }
        assertTrue(backoffs.isNotEmpty() && backoffs.all { it.reason is DropReason.ConnectFailed })
    }

    @Test
    fun offlineWaitsForNetworkThenRetriesAtOnce() = runTest {
        var attempts = 0
        val h = harness(connect = {
            attempts++
        error("refused")
        })
        online.value = false
        advanceTimeBy(5_000)
        assertIs<ConnectionState.WaitingForNetwork>(h.supervisor.state.value)
        val before = attempts
        advanceTimeBy(60_000)
        assertEquals(before, attempts, "no attempts while offline")

        online.value = true
        runCurrent()
        assertEquals(before + 1, attempts, "retries as soon as the network is back")
        h.job.cancel()
    }

    @Test
    fun stableActiveSessionResetsTheAttemptCounter() = runTest {
        var attempt = 0
        val h = harness(connect = { if (attempt++ < 3) error("refused") else FakeTransport() })
        // Never advanceUntilIdle() against the supervisor: it always schedules the next retry.
        h.supervisor.state.first { it is ConnectionState.Connecting && it.attempt == 3 }
        runCurrent()
        assertEquals(3, h.statesOf { it is ConnectionState.Backoff }.size)

        val server = h.server(h.transports.last())
        server.bringUp()
        runCurrent()
        val active = assertIs<ConnectionState.Active>(h.supervisor.state.value)
        assertTrue(active.activated)
        assertEquals(1, pairCalls, "sentinel session requested silent pairing")

        advanceTimeBy(ReconnectPolicy.STABLE_ACTIVE_MILLIS + 1)
        h.transports.last().serverDrops(IllegalStateException("cable"))
        runCurrent()
        val backoff = assertIs<ConnectionState.Backoff>(h.supervisor.state.value)
        assertEquals(0, backoff.attempt, "counter reset after a stable session")
        assertIs<DropReason.Lost>(backoff.reason)
        h.job.cancel()
    }

    @Test
    fun repeatedRejectionsEndInFailed() = runTest {
        val h = harness(unpairedAccess = false)
        repeat(ReconnectPolicy.MAX_CONSECUTIVE_REJECTIONS) { i ->
            h.supervisor.state.first { it is ConnectionState.Connecting && it.attempt == i }
            runCurrent()
            val server = h.server(h.transports.last())
            server.establish()
            server.completeHelloExchange()
            server.activate() // playback on a sentinel without unpaired access: pairing_required
            server.receiveJson() // client/goodbye
            runCurrent()
        }
        assertEquals(ConnectionState.Failed(FailureCause.Unauthorized), h.supervisor.state.value)
        assertEquals(5, h.transports.size)
        advanceTimeBy(600_000)
        assertEquals(5, h.transports.size, "no attempts after Failed")
        h.job.cancel()
    }

    @Test
    fun webRtcEndpointOpensAFreshChannelPerAttempt() = runTest {
        var opened = 0
        val endpoint = Endpoint.WebRtc(WireVersion.LEGACY_9) {
            opened++
        FakeTransport().also { it.serverDrops() }
        }
        val h = harness(endpoint = endpoint)
        advanceTimeBy(20_000)
        h.job.cancel()
        assertTrue(opened >= 4, "opened $opened channels")
        assertEquals(opened, h.statesOf { it is ConnectionState.Connecting }.size)
    }

    /** Each attempt's [ChannelRequest], and why the first attempt ended. It goes silent after [silentAfterMillis]. */
    private suspend fun TestScope.requestsAfterFirstAttempt(
        bringUp: Boolean,
        silentAfterMillis: Long = 90_000,
        endFirst: (FakeTransport) -> Unit = {},
    ): Pair<List<ChannelRequest>, DropReason?> {
        val requests = mutableListOf<ChannelRequest>()
        val opened = mutableListOf<FakeTransport>()
        var companions = 0
        val h = harness(
            endpoint = Endpoint.WebRtc(WireVersion.LEGACY_9) { request ->
                requests += request
                FakeTransport().also { opened += it }
            },
            companion = {
                if (companions++ == 0) {
                    delay(silentAfterMillis)
                    throw ServerSilentException()
                }
                awaitCancellation()
            },
        )
        if (bringUp) h.server(opened.single()).bringUp()
        runCurrent()
        endFirst(opened.single())
        advanceTimeBy(silentAfterMillis + 5_000)
        runCurrent()
        h.job.cancel()
        val firstEnd = h.statesOf { it is ConnectionState.Backoff }.firstOrNull()?.first as? ConnectionState.Backoff
        return requests to firstEnd?.reason
    }

    @Test
    fun aStallAfterAnActiveAttemptReachesTheNextChannelRequest() = runTest {
        val (requests, firstEnd) = requestsAfterFirstAttempt(bringUp = true)
        assertEquals(DropReason.Silent, firstEnd)
        assertTrue(requests.size >= 2, "a second attempt opened a channel")
        assertNull(requests[0].stalledAfterMillis, "the first attempt follows no stall")
        val stalledAfter = requests[1].stalledAfterMillis ?: error("the stall is not reported")
        assertTrue(stalledAfter in 89_000..90_000, "active for $stalledAfter ms")
    }

    @Test
    fun aSilenceBeforeTheAttemptWasActiveIsNoStallOfTheLink() = runTest {
        // Silent within the 30 s handshake step, so the watchdog, not a handshake timeout, ends it.
        val (requests, firstEnd) = requestsAfterFirstAttempt(bringUp = false, silentAfterMillis = 10_000)
        assertEquals(DropReason.Silent, firstEnd, "the case under test: silent before the attempt was active")
        assertTrue(requests.size >= 2)
        assertNull(requests[1].stalledAfterMillis, "the link never carried a session")
    }

    @Test
    fun anActiveAttemptThatEndsInAnotherWayIsNoStall() = runTest {
        val (requests, firstEnd) = requestsAfterFirstAttempt(bringUp = true, endFirst = { it.serverDrops() })
        assertTrue(firstEnd != null && firstEnd != DropReason.Silent, "ended by $firstEnd")
        assertTrue(requests.size >= 2)
        assertNull(requests[1].stalledAfterMillis, "a dropped link is not a stalled one")
    }

    @Test
    fun companionFailureEndsTheAttemptAndClosesTheTransport() = runTest {
        val h = harness(companion = {
            delay(500)
        throw ServerSilentException()
        })
        runCurrent()
        val transport = h.transports.single()
        advanceTimeBy(600)
        val backoff = assertIs<ConnectionState.Backoff>(h.supervisor.state.value)
        assertEquals(DropReason.Silent, backoff.reason)
        assertTrue(transport.closed)
        h.job.cancel()
    }

    @Test
    fun cancellingRunLeavesIdleStateAndNoChildren() = runTest {
        val h = harness()
        runCurrent()
        h.server(h.transports.single()).bringUp()
        runCurrent()
        assertIs<ConnectionState.Active>(h.supervisor.state.value)
        h.job.cancel()
        runCurrent()
        assertEquals(ConnectionState.Idle, h.supervisor.state.value)
        assertTrue(h.transports.single().closed)
    }
}
