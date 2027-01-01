package io.music_assistant.client.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertIsNot
import kotlin.time.Duration.Companion.seconds

class DirectTransportTest {
    // Offline, so the reconnection loop reports its first attempt and parks.
    private val network = MutableStateFlow(false)

    private fun TestScope.transport(
        retryInitialFailure: Boolean,
        basePath: String = "",
        page: MockRequestHandler = { throw IOException("no answer") },
        onStateChange: () -> Unit = {},
    ): DirectTransport {
        // No WebSockets plugin, so every connect attempt fails at once. [page] answers the plain GET.
        val client = HttpClient(MockEngine) {
            engine {
                dispatcher = StandardTestDispatcher(testScheduler)
                addHandler(page)
            }
        }
        return DirectTransport(
            clientProvider = { client },
            connectionInfoProvider = { ConnectionInfo("localhost", 8095, isTls = false, basePath) },
            parentScope = backgroundScope,
            networkAvailable = network,
            retryInitialFailure = retryInitialFailure,
            onStateChange = onStateChange,
        )
    }

    private fun TestScope.failureOf(transport: DirectTransport): Exception {
        transport.connect()
        advanceTimeBy(5.seconds)
        return assertIs<TransportState.Failed>(transport.state.value).error
    }

    @Test
    fun aFreshConnectFailsOnAFailedFirstAttempt() = runTest {
        val transport = transport(retryInitialFailure = false)
        transport.connect()
        runCurrent()

        assertIs<TransportState.Failed>(transport.state.value)
    }

    @Test
    fun anAddressOfHomeAssistantIsNamedInTheFailure() = runTest {
        val requested = mutableListOf<String>()
        val transport = transport(retryInitialFailure = false, basePath = "/d5369777_music_assistant", page = {
            requested += it.url.toString()
            respond("<!DOCTYPE html><html><head><title>Home Assistant</title></head></html>")
        })

        assertIs<HomeAssistantAddressException>(failureOf(transport))
        assertEquals(listOf("http://localhost:8095/d5369777_music_assistant"), requested)
    }

    @Test
    fun anotherPageKeepsTheConnectionError() = runTest {
        val transport = transport(retryInitialFailure = false, page = {
            respond("<html><head><title>502 Bad Gateway</title></head></html>", HttpStatusCode.BadGateway)
        })

        assertIsNot<HomeAssistantAddressException>(failureOf(transport))
    }

    @Test
    fun aPageThatNeverAnswersKeepsTheConnectionError() = runTest {
        val transport = transport(retryInitialFailure = false, page = { awaitCancellation() })

        assertIsNot<HomeAssistantAddressException>(failureOf(transport))
    }

    @Test
    fun aDisconnectDuringTheAddressCheckStaysDisconnected() = runTest {
        val transport = transport(retryInitialFailure = false, page = { awaitCancellation() })
        transport.connect()
        runCurrent()
        assertEquals(TransportState.Connecting, transport.state.value)

        transport.disconnect()
        advanceTimeBy(5.seconds)

        assertEquals(TransportState.Disconnected, transport.state.value)
    }

    @Test
    fun aResumedConnectRetriesAFailedFirstAttempt() = runTest {
        val transport = transport(retryInitialFailure = true)
        transport.connect()
        runCurrent()

        assertEquals(TransportState.Reconnecting(1), transport.state.value)
        transport.disconnect()
    }

    @Test
    fun eachStateWriteIsReportedAtOnceWithItsValue() = runTest {
        val seen = mutableListOf<TransportState>()
        lateinit var transport: DirectTransport
        transport = transport(retryInitialFailure = false) { seen += transport.state.value }
        transport.connect()
        runCurrent()

        assertEquals(TransportState.Connecting, seen.first())
        assertIs<TransportState.Failed>(seen.last())
        assertEquals(2, seen.size)
    }

    @Test
    fun aCancellationThatIsNotTheTransportsOwnFailsTheConnect() = runTest {
        // Ktor ends a dead Darwin socket with a CancellationException.
        val transport = DirectTransport(
            clientProvider = { throw CancellationException("Error receiving pong") },
            connectionInfoProvider = { ConnectionInfo("localhost", 8095, isTls = false) },
            parentScope = backgroundScope,
            networkAvailable = network,
        )
        transport.connect()
        runCurrent()

        assertIs<TransportState.Failed>(transport.state.value)
    }
}
