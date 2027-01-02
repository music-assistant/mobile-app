package io.music_assistant.client.watch.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Drives [MaSession] through a scripted [FakeTransport], so the handshake, the token round-trip,
 * reconnect, request correlation and the malformed-frame tolerance run without a real socket.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MaSessionTest {
    private val scheduler = TestCoroutineScheduler()
    private val dispatcher = UnconfinedTestDispatcher(scheduler)

    @BeforeTest
    fun setUp() {
        // MaSession's phone-link watcher launches on Dispatchers.Main.
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun handshakeReachesConnected() = runTest(dispatcher) {
        val transport = FakeTransport()
        val session = MaSession(configured(), backgroundScope, "watch", transport)

        session.start()
        val conn = transport.awaitConnection()
        conn.serverSend(serverInfo())
        conn.expect(ApiCommands.AUTH).replySuccess()

        assertEquals(SessionState.Connected(SERVER_INFO_DTO), session.state.value)
        assertEquals(1, transport.connectCount)
    }

    @Test
    fun authRejectionIsUnauthorizedAndDoesNotReconnect() = runTest(dispatcher) {
        val transport = FakeTransport()
        val session = MaSession(configured(), backgroundScope, "watch", transport)

        session.start()
        val conn = transport.awaitConnection()
        conn.serverSend(serverInfo())
        conn.expect(ApiCommands.AUTH).replyError(code = 9)

        assertTrue(session.state.value is SessionState.Unauthorized)

        // A rejection is terminal: the loop returns instead of backing off and retrying.
        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(1, transport.connectCount)
    }

    @Test
    fun unparseableFrameIsSkippedAndSessionSurvives() = runTest(dispatcher) {
        val transport = FakeTransport()
        val session = MaSession(configured(), backgroundScope, "watch", transport)
        val events = mutableListOf<JsonObject>()
        backgroundScope.launch { session.events.toList(events) }

        session.start()
        val conn = transport.awaitConnection()
        conn.serverSend(serverInfo())
        conn.expect(ApiCommands.AUTH).replySuccess()

        conn.serverSend("this is not json {{{")
        conn.serverSend(event("player_updated", data = "{}"))
        runCurrent()

        // The bad frame was dropped, not fatal: the next event still arrived and the session
        // is still connected.
        assertEquals(1, events.size)
        assertTrue(session.state.value is SessionState.Connected)
    }

    @Test
    fun requestResolvesWithTheCorrelatedReply() = runTest(dispatcher) {
        val transport = FakeTransport()
        val session = MaSession(configured(), backgroundScope, "watch", transport)
        session.start()
        val conn = transport.awaitConnection()
        conn.serverSend(serverInfo())
        conn.expect(ApiCommands.AUTH).replySuccess()

        val pending = async { session.request(ApiCommands.PLAYERS_ALL) }
        conn.expect(ApiCommands.PLAYERS_ALL).replySuccess(result = """[{"player_id":"x"}]""")

        val result = pending.await()
        assertTrue(result.isSuccess)
        val answer = result.getOrNull()
        assertTrue(answer is JsonArray && answer.size == 1, "the reply's result is returned to the caller")
    }

    @Test
    fun concurrentRequestsUseDistinctMessageIds() = runTest(dispatcher) {
        val transport = FakeTransport()
        val session = MaSession(configured(), backgroundScope, "watch", transport)
        session.start()
        val conn = transport.awaitConnection()
        conn.serverSend(serverInfo())
        conn.expect(ApiCommands.AUTH).replySuccess()

        val count = 20
        repeat(count) { backgroundScope.launch { session.request(ApiCommands.PLAYERS_ALL) } }

        val ids = buildSet { repeat(count) { add(conn.nextRequest().messageId()) } }
        assertEquals(count, ids.size, "every concurrent request must get its own message_id")
    }

    @Test
    fun requestWithoutAConnectionFails() = runTest(dispatcher) {
        val session = MaSession(MutableStateFlow(PhoneLink.SignedOut), backgroundScope, "watch", FakeTransport())

        val result = session.request(ApiCommands.PLAYERS_ALL)

        assertTrue(result.isFailure)
    }

    @Test
    fun droppedConnectionReconnectsAfterBackoff() = runTest(dispatcher) {
        val transport = FakeTransport()
        val session = MaSession(configured(), backgroundScope, "watch", transport)
        session.start()
        val conn = transport.awaitConnection()
        conn.serverSend(serverInfo())
        conn.expect(ApiCommands.AUTH).replySuccess()
        assertEquals(1, transport.connectCount)

        conn.serverClose()
        runCurrent()
        // The first retry waits one backoff step (1 s) before opening a new connection.
        advanceTimeBy(1_100)
        runCurrent()

        assertEquals(2, transport.connectCount)
        assertTrue(session.state.value is SessionState.Reconnecting)
    }

    @Test
    fun stopEndsTheSession() = runTest(dispatcher) {
        val transport = FakeTransport()
        val session = MaSession(configured(), backgroundScope, "watch", transport)
        session.start()
        val conn = transport.awaitConnection()
        conn.serverSend(serverInfo())
        conn.expect(ApiCommands.AUTH).replySuccess()

        session.stop()
        runCurrent()

        assertEquals(SessionState.Idle, session.state.value)
    }

    private fun configured() = MutableStateFlow<PhoneLink>(PhoneLink.Configured(CONFIG))
}
