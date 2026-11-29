package io.music_assistant.client.watch.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Drives [MaRepository] through a real [MaSession] on a scripted [FakeTransport]: the snapshot
 * load, the event reconciliation, the optimistic commands and the serialized volume pipeline run
 * against the actual session wiring.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MaRepositoryTest {
    private val scheduler = TestCoroutineScheduler()
    private val dispatcher = UnconfinedTestDispatcher(scheduler)

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun handshakeLoadsSnapshotsAndSelectsAPlayer() = runTest(dispatcher) {
        val h = RepoHarness(backgroundScope)
        h.connect(players = listOf(player("a", playing = true)), queues = listOf(queue("a")))

        assertEquals(listOf("a"), h.repository.players.value.map { it.id })
        assertEquals("a", h.repository.selectedPlayer.value?.id)
        assertTrue(h.repository.sessionState.value is SessionState.Connected)
    }

    @Test
    fun playerRemovedByObjectIdDropsAndReselects() = runTest(dispatcher) {
        val h = RepoHarness(backgroundScope)
        h.connect(players = listOf(player("a", playing = true), player("b")))
        assertEquals("a", h.repository.selectedPlayer.value?.id)

        h.conn.serverSend(event(EventTypes.PLAYER_REMOVED, objectId = "a"))
        runCurrent()

        assertEquals(listOf("b"), h.repository.players.value.map { it.id })
        assertEquals("b", h.repository.selectedPlayer.value?.id)
    }

    @Test
    fun togglePlayPauseFlipsOptimisticallyAndSends() = runTest(dispatcher) {
        val h = RepoHarness(backgroundScope)
        h.connect(players = listOf(player("a", playing = false)))

        h.repository.togglePlayPause()

        assertEquals(true, h.repository.selectedPlayer.value?.isPlaying)
        val sent = h.conn.expect(ApiCommands.playersCmd(ApiCommands.CMD_PLAY_PAUSE))
        assertEquals("a", sent.arg("player_id")?.jsonPrimitive?.content)
        sent.replySuccess()
    }

    @Test
    fun volumeCommandsAreSerializedAndTheLastWins() = runTest(dispatcher) {
        val h = RepoHarness(backgroundScope)
        h.connect(players = listOf(player("a", volume = 20)))

        // Three detents before the first send completes: the middle one is superseded.
        h.repository.setVolume(30)
        h.repository.setVolume(40)
        h.repository.setVolume(50)
        assertEquals(50, h.repository.selectedPlayer.value?.volume)

        val first = h.conn.expect(ApiCommands.PLAYERS_CMD_VOLUME_SET)
        assertEquals(30, first.arg("volume_level")?.jsonPrimitive?.int)
        first.replySuccess()
        runCurrent()

        val second = h.conn.expect(ApiCommands.PLAYERS_CMD_VOLUME_SET)
        assertEquals(50, second.arg("volume_level")?.jsonPrimitive?.int)
        second.replySuccess()
    }

    @Test
    fun selectionPrefersAPlayingPlayer() = runTest(dispatcher) {
        val h = RepoHarness(backgroundScope)
        h.connect(players = listOf(player("idle", playing = false), player("live", playing = true)))

        assertEquals("live", h.repository.selectedPlayer.value?.id)
    }

    @Test
    fun nowPlayingPrefersTheQueueOverThePlayer() = runTest(dispatcher) {
        val h = RepoHarness(backgroundScope)
        h.connect(
            players = listOf(player("a", playing = true, title = "PlayerTitle")),
            queues = listOf(queue("a", currentTitle = "QueueTitle")),
        )

        val nowPlaying = h.repository.nowPlaying.value
        assertEquals("QueueTitle", nowPlaying?.title)
        assertEquals(true, nowPlaying?.isPlaying)
    }
}

/** A live [MaRepository] on top of a real [MaSession] whose socket is a [FakeTransport]. */
internal class RepoHarness(scope: CoroutineScope) {
    val transport = FakeTransport()
    private val link = MutableStateFlow<PhoneLink>(PhoneLink.Configured(CONFIG))
    val session = MaSession(link, scope, "watch", transport)
    val repository = MaRepository(session, { CONFIG }, FakePreferences(), scope)
    lateinit var conn: FakeConnection

    /** Brings the session up and answers the two snapshot requests the repository then makes. */
    suspend fun connect(players: List<String> = emptyList(), queues: List<String> = emptyList()) {
        session.start()
        conn = transport.awaitConnection()
        conn.serverSend(serverInfo())
        conn.expect(ApiCommands.AUTH).replySuccess()
        conn.expect(ApiCommands.PLAYERS_ALL).replySuccess(players.joinToString(",", "[", "]"))
        conn.expect(ApiCommands.PLAYER_QUEUES_ALL).replySuccess(queues.joinToString(",", "[", "]"))
    }
}
