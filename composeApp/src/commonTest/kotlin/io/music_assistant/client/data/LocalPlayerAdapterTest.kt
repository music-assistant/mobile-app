package io.music_assistant.client.data

import com.russhwolf.settings.MapSettings
import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.ErrorMessageBus
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.model.client.Player
import io.music_assistant.client.data.model.client.QueueInfo
import io.music_assistant.client.data.model.client.RepeatMode
import io.music_assistant.client.data.model.server.StubServiceClient
import io.music_assistant.client.data.share.DeviceAudioSource
import io.music_assistant.client.data.share.UnsupportedDeviceAudioShare
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.ui.compose.common.action.PlayerAction
import io.music_assistant.client.utils.NetworkLink
import io.music_assistant.client.utils.SessionState
import io.music_assistant.sendspin.api.AudioCodec
import io.music_assistant.sendspin.api.AudioStatus
import io.music_assistant.sendspin.api.ClockQuality
import io.music_assistant.sendspin.api.PlayerEvent
import io.music_assistant.sendspin.api.PlayerState
import io.music_assistant.sendspin.api.SendspinPlayer
import io.music_assistant.sendspin.api.StopCause
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The adapter against a fake Sendspin player: what a local pause does to the hold,
 * to the server, and to the session keep-alive ([LocalPlayerAdapter.wantsSession]).
 * The adapter runs on its own IO scope, so the tests wait on state in real time.
 */
class LocalPlayerAdapterTest {
    private val client = RecordingClient()
    private val settings = SettingsRepository(MapSettings(), MapSettings()).apply { setSendspinEnabled(true) }
    private val player = FakePlayer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tracker = PlayerPositionTracker()
    private val link = MutableStateFlow<NetworkLink?>(NetworkLink(1L, isCellular = false))
    private val adapter = run {
        val preferences = UserPreferences(client)
        LocalPlayerAdapter(
            settings = settings,
            apiClient = client,
            playerRequestFactory = PlayerRequestFactory(tracker, preferences),
            positionTracker = tracker,
            userPreferences = preferences,
            errorBus = ErrorMessageBus(),
            endpoints = LocalPlayerEndpoints(client, settings, scope),
            networkLink = link,
            playerFactory = { _, _, _ -> player },
            deviceAudioSource = DeviceAudioSource(UnsupportedDeviceAudioShare(), MutableStateFlow(null)),
        )
    }

    @AfterTest
    fun tearDown() {
        adapter.cancel()
        scope.cancel()
    }

    @Test
    fun aCodecChangeWhilePlayingRestartsTheStreamOnceTheNewConnectionIsActive() = runBlocking<Unit> {
        playing()
        settings.setSendspinPlayerSettings(settings.sendspinPlayerSettings.value.copy(codecPreference = AudioCodec.PCM))
        delay(SETTLE_MS)
        assertTrue(client.sent.tryReceive().isFailure, "nothing before the new connection")

        // The adapter, and the restart that waits for the new connection.
        player.emit(PlayerEvent.ServerRefreshNeeded, subscribers = 2)

        assertEquals(PAUSE, client.nextSent().command)
        assertEquals(PLAY, client.nextSent().command)
    }

    @Test
    fun aCodecChangeWhileNotPlayingRestartsNothing() = runBlocking<Unit> {
        adapter.onInitialPlayersReceived(hasLocalPlayer = false)
        await { adapter.localPlayerData.value?.player }
        settings.setSendspinPlayerSettings(settings.sendspinPlayerSettings.value.copy(codecPreference = AudioCodec.PCM))
        delay(SETTLE_MS)

        player.emit(PlayerEvent.ServerRefreshNeeded)
        delay(SETTLE_MS)

        assertTrue(client.sent.tryReceive().isFailure)
    }

    @Test
    fun networkHandoffsCheckTheExistingConnectionWithoutIssuingPlaybackCommands() = runBlocking<Unit> {
        playing()
        assertEquals(0, player.connectionChecks)
        link.value = NetworkLink(2L, isCellular = true)
        assertEquals(1, await { player.connectionChecks.takeIf { it > 0 } })
        link.value = null
        delay(SETTLE_MS)
        assertEquals(1, player.connectionChecks)
        link.value = NetworkLink(3L, isCellular = false)
        assertEquals(2, await { player.connectionChecks.takeIf { it > 1 } })
        assertFalse(player.held.value)
        assertTrue(adapter.localPlayerData.value?.player?.isPlaying == true)
        assertTrue(client.sent.tryReceive().isFailure)
    }

    @Test
    fun anAppForegroundAsksThePlayerForAConnectionCheck() = runBlocking<Unit> {
        withTimeoutOrNull(TIMEOUT_MS) { client.foreground.subscriptionCount.first { it > 0 } }
            ?: fail("the adapter does not collect the foreground events")
        client.foreground.emit(Unit)

        assertEquals(1, await { player.connectionChecks.takeIf { it > 0 } })
    }

    @Test
    fun starvationPausesLikeTheUserAndKeepsTheSessionWanted() = runBlocking<Unit> {
        playing()
        player.emit(PlayerEvent.PlaybackStopped(StopCause.Starved))

        assertEquals(PAUSE, client.nextSent().command)
        await { player.held.value.takeIf { it } }
        assertFalse(adapter.localPlayerData.value?.player?.isPlaying == true)
        assertTrue(adapter.wantsSession.value)
    }

    @Test
    fun theServerConfirmingThePauseReleasesTheHoldAndTheSession() = runBlocking<Unit> {
        val local = playing()
        player.emit(PlayerEvent.PlaybackStopped(StopCause.Starved))
        client.nextSent()

        adapter.onServerPlayerUpdate(local.copy(isPlaying = false))

        await { player.held.value.takeUnless { it } }
        await { adapter.wantsSession.value.takeUnless { it } }
        assertFalse(adapter.wantsSession.value)
    }

    @Test
    fun aConfirmedPauseStaysHeldWhileTheServerStreamsItsFadeOut() = runBlocking<Unit> {
        val local = playing()
        player.streaming = true
        adapter.handleLocalCommand(requireNotNull(adapter.localPlayerData.value), PlayerAction.Pause)
        assertEquals(PAUSE, client.nextSent().command)

        adapter.onServerPlayerUpdate(local.copy(isPlaying = false))
        assertTrue(player.held.value, "the fade-out is not heard")
        assertFalse(adapter.wantsSession.value, "the server has the pause")

        // The server runs the play after the fade-out, so the play does not release it either.
        adapter.handleLocalCommand(requireNotNull(adapter.localPlayerData.value), PlayerAction.Play)
        assertEquals(PLAY, client.nextSent().command, "no second pause")
        assertTrue(player.held.value)

        adapter.onServerPlayerUpdate(local.copy(isPlaying = true))
        assertFalse(player.held.value, "real playback is always heard")
    }

    @Test
    fun starvationWhileAlreadyPausedChangesNothing() = runBlocking<Unit> {
        adapter.onInitialPlayersReceived(hasLocalPlayer = false)
        await { adapter.localPlayerData.value }

        player.emit(PlayerEvent.PlaybackStopped(StopCause.Starved))
        delay(SETTLE_MS)

        assertTrue(client.sent.tryReceive().isFailure)
        assertFalse(player.held.value)
        assertFalse(adapter.wantsSession.value)
    }

    @Test
    fun aStreamStartedWhileHeldIsAnsweredWithAnotherPause() = runBlocking<Unit> {
        val local = playing()
        player.emit(PlayerEvent.PlaybackStopped(StopCause.Starved))
        client.nextSent()

        player.emit(PlayerEvent.StreamStartedWhileHeld(local.id))

        assertEquals(PAUSE, client.nextSent().command)
        assertTrue(player.held.value)
    }

    @Test
    fun aFocusLossWhilePlayingResumesOnFocusRegained() = runBlocking<Unit> {
        playing()
        player.emit(PlayerEvent.PlaybackStopped(StopCause.FocusLost))
        assertEquals(PAUSE, client.nextSent().command)

        player.emit(PlayerEvent.FocusRegained)

        // The play lifts the hold, so a resync pause goes first.
        assertEquals(PAUSE, client.nextSent().command)
        assertEquals(PLAY, client.nextSent().command)
    }

    @Test
    fun anOfflinePauseAsksForRecoveryAndKeepsTheSessionWantedUntilItLands() = runBlocking<Unit> {
        val local = playing()
        client.isReadyForCommands.value = false

        adapter.handleLocalCommand(requireNotNull(adapter.localPlayerData.value), PlayerAction.Pause)

        await { client.recoveries.value.takeIf { it > 0 } }
        assertTrue(client.sent.tryReceive().isFailure)
        assertTrue(adapter.wantsSession.value)

        client.isReadyForCommands.value = true
        assertEquals(PAUSE, client.nextSent().command)
        adapter.onServerPlayerUpdate(local.copy(isPlaying = false))
        await { adapter.wantsSession.value.takeUnless { it } }
        assertFalse(adapter.wantsSession.value)
    }

    @Test
    fun aStopHoldsAtOnceAndTheServerIdleReleasesIt() = runBlocking<Unit> {
        val local = playing()

        adapter.handleLocalCommand(requireNotNull(adapter.localPlayerData.value), PlayerAction.Stop)

        assertEquals(STOP, client.nextSent().command)
        assertTrue(player.held.value)
        assertFalse(adapter.localPlayerData.value?.player?.isPlaying == true)

        adapter.onServerPlayerUpdate(local.copy(isPlaying = false))
        await { player.held.value.takeUnless { it } }
        assertFalse(player.held.value)
    }

    @Test
    fun clearingTheStateDropsTheSessionWantButKeepsTheHold() = runBlocking<Unit> {
        playing()
        player.emit(PlayerEvent.PlaybackStopped(StopCause.Starved))
        client.nextSent()

        adapter.clearState()

        await { adapter.wantsSession.value.takeUnless { it } }
        assertTrue(player.held.value)
    }

    @Test
    fun aNextOnTheLastItemKeepsThePosition() = runBlocking<Unit> {
        playingAt(currentIndex = 0, itemCount = 1)

        adapter.handleLocalCommand(requireNotNull(adapter.localPlayerData.value), PlayerAction.Next)

        assertEquals(NEXT, client.nextSent().command)
        assertFalse(tracker.isFrozenUntilConfirmed(QUEUE_ID))
        assertEquals(EPISODE_POSITION_SEC, tracker.effectiveSec(QUEUE_ID))
    }

    @Test
    fun aNextWithAnItemAfterItFreezesAtTheStart() = runBlocking<Unit> {
        playingAt(currentIndex = 0, itemCount = 2)

        adapter.handleLocalCommand(requireNotNull(adapter.localPlayerData.value), PlayerAction.Next)

        assertEquals(NEXT, client.nextSent().command)
        assertTrue(tracker.isFrozenUntilConfirmed(QUEUE_ID))
        assertEquals(0.0, tracker.effectiveSec(QUEUE_ID))
    }

    @Test
    fun aPlayWhileThePlayerIsDisconnectedWaitsForTheConnection() = runBlocking<Unit> {
        val local = playing()
        adapter.onServerPlayerUpdate(local.copy(isPlaying = false))
        player.state.value = PlayerState.Disabled

        adapter.handleLocalCommand(requireNotNull(adapter.localPlayerData.value), PlayerAction.Play)

        await { client.recoveries.value.takeIf { it > 0 } }
        delay(SETTLE_MS)
        assertTrue(client.sent.tryReceive().isFailure, "nothing before the player is connected")

        player.connect()
        assertEquals(PLAY, client.nextSent().command)
    }

    /** Paused and confirmed by the server, then the audio link drops: nothing wants the session. */
    private suspend fun pausedWhileTheLinkReconnects(): Player {
        val local = playing()
        adapter.onServerPlayerUpdate(local.copy(isPlaying = false))
        await { adapter.wantsSession.value.takeUnless { it } }
        player.state.value = PlayerState.Reconnecting(attempt = 1, nextRetryAtMs = null, audio = AudioStatus.IDLE)
        return local
    }

    @Test
    fun aWaitingPlayStaysPendingAndKeepsTheSessionWanted() = runBlocking<Unit> {
        pausedWhileTheLinkReconnects()

        adapter.handleLocalCommand(requireNotNull(adapter.localPlayerData.value), PlayerAction.Play)

        assertTrue(await { adapter.localPlayerData.value?.pendingPlay?.takeIf { it } })
        assertTrue(adapter.wantsSession.value, "a background teardown in the wait would drop the Play")
        delay(SETTLE_MS)
        assertTrue(client.sent.tryReceive().isFailure, "nothing before the player is connected")

        player.connect()
        assertEquals(PLAY, client.nextSent().command)
    }

    @Test
    fun aSecondTapWhileAPlayWaitsIsAPauseThatDropsIt() = runBlocking<Unit> {
        pausedWhileTheLinkReconnects()
        client.isReadyForCommands.value = false // the session is gone too: no optimistic update yet
        adapter.handleLocalCommand(requireNotNull(adapter.localPlayerData.value), PlayerAction.TogglePlayPause)
        await { adapter.localPlayerData.value?.pendingPlay?.takeIf { it } }

        adapter.handleLocalCommand(requireNotNull(adapter.localPlayerData.value), PlayerAction.TogglePlayPause)

        assertFalse(adapter.localPlayerData.value?.pendingPlay == true)
        client.isReadyForCommands.value = true
        player.connect()
        assertEquals(PAUSE, client.nextSent().command)
        delay(SETTLE_MS)
        assertTrue(client.sent.tryReceive().isFailure, "the pause dropped the waiting play")
    }

    /** Paused while the session is gone, so the hold waits for the server, then a Play waits too. */
    private suspend fun aPlayWaitsBehindAnUnconfirmedPause(): Player {
        val local = playing()
        client.isReadyForCommands.value = false
        player.state.value = PlayerState.Reconnecting(attempt = 1, nextRetryAtMs = null, audio = AudioStatus.IDLE)
        adapter.handleLocalCommand(requireNotNull(adapter.localPlayerData.value), PlayerAction.Pause)
        await { player.held.value.takeIf { it } }
        adapter.handleLocalCommand(requireNotNull(adapter.localPlayerData.value), PlayerAction.TogglePlayPause)
        await { adapter.localPlayerData.value?.pendingPlay?.takeIf { it } }
        return local
    }

    @Test
    fun aStaleServerPlayingKeepsAWaitingPlayPending() = runBlocking<Unit> {
        val local = aPlayWaitsBehindAnUnconfirmedPause()

        // The session is back, and the server never saw the pause.
        adapter.onServerPlayerUpdate(local.copy(isPlaying = true))

        assertTrue(adapter.localPlayerData.value?.pendingPlay == true, "the held output makes that playing stale")
        adapter.handleLocalCommand(requireNotNull(adapter.localPlayerData.value), PlayerAction.TogglePlayPause)
        assertFalse(adapter.localPlayerData.value?.pendingPlay == true, "the second tap is a Pause")
    }

    @Test
    fun theAppsOwnPauseOfAHeldStreamKeepsAWaitingPlayPending() = runBlocking<Unit> {
        aPlayWaitsBehindAnUnconfirmedPause()

        player.emit(PlayerEvent.StreamStartedWhileHeld(PLAYER_ID))
        delay(SETTLE_MS)

        assertTrue(adapter.localPlayerData.value?.pendingPlay == true, "the waiting Play still wins")
        adapter.handleLocalCommand(requireNotNull(adapter.localPlayerData.value), PlayerAction.TogglePlayPause)
        assertFalse(adapter.localPlayerData.value?.pendingPlay == true, "the second tap is a Pause")
    }

    /** Paused and confirmed, then the session and the link are both gone. */
    private suspend fun pausedWhileEverythingReconnects() {
        pausedWhileTheLinkReconnects()
        client.isReadyForCommands.value = false
    }

    private fun press(action: PlayerAction) =
        adapter.handleLocalCommand(requireNotNull(adapter.localPlayerData.value), action)

    @Test
    fun serverUpdatesWhileAPlayWaitsForThePlayerKeepItPendingAndCancellable() = runBlocking<Unit> {
        val local = pausedWhileTheLinkReconnects() // the session is ready: the Play lifts the hold at once
        press(PlayerAction.TogglePlayPause)
        await { adapter.localPlayerData.value?.pendingPlay?.takeIf { it } }

        adapter.onServerPlayerUpdate(local.copy(isPlaying = true)) // stale
        adapter.onServerPlayerUpdate(local.copy(isPlaying = false))

        assertTrue(adapter.localPlayerData.value?.pendingPlay == true, "the Play still waits")
        assertTrue(adapter.wantsSession.value, "and still keeps the session")
        press(PlayerAction.TogglePlayPause)
        assertFalse(adapter.localPlayerData.value?.pendingPlay == true, "the second tap is a Pause")
        player.connect()
        assertEquals(PAUSE, client.nextSent().command)
        delay(SETTLE_MS)
        assertTrue(client.sent.tryReceive().isFailure, "the pause dropped the waiting play")
    }

    @Test
    fun aSecondPlayWhileOneWaitsIsIgnored() = runBlocking<Unit> {
        pausedWhileEverythingReconnects()
        press(PlayerAction.Play)
        await { adapter.localPlayerData.value?.pendingPlay?.takeIf { it } }

        press(PlayerAction.Play) // an earbud or a notification shows "paused" and sends Play again

        client.isReadyForCommands.value = true
        player.connect()
        assertEquals(PLAY, client.nextSent().command)
        delay(SETTLE_MS)
        assertTrue(client.sent.tryReceive().isFailure, "one Play, not two")
    }

    @Test
    fun aPlayAfterAPauseIsNotLostToThePlayThePauseDropped() = runBlocking<Unit> {
        pausedWhileEverythingReconnects()
        press(PlayerAction.TogglePlayPause)
        await { adapter.localPlayerData.value?.pendingPlay?.takeIf { it } }
        press(PlayerAction.TogglePlayPause) // Pause: drops the first Play
        press(PlayerAction.TogglePlayPause) // Play again: waits on its own

        assertTrue(adapter.localPlayerData.value?.pendingPlay == true)
        client.isReadyForCommands.value = true
        player.connect()
        assertEquals(PAUSE, client.nextSent().command, "the queued pause")
        assertEquals(PAUSE, client.nextSent().command, "the resync of a Play that lifts the hold")
        assertEquals(PLAY, client.nextSent().command, "the last press wins")
    }

    @Test
    fun aFocusLossCancelsAWaitingPlayAndTheRegainResumesIt() = runBlocking<Unit> {
        pausedWhileEverythingReconnects()
        press(PlayerAction.Play)
        await { adapter.localPlayerData.value?.pendingPlay?.takeIf { it } }

        player.emit(PlayerEvent.PlaybackStopped(StopCause.FocusLost)) // a phone call
        await { adapter.localPlayerData.value?.pendingPlay?.takeUnless { it } }

        player.emit(PlayerEvent.FocusRegained)
        await { adapter.localPlayerData.value?.pendingPlay?.takeIf { it } }
        client.isReadyForCommands.value = true
        player.connect()
        assertEquals(PAUSE, client.nextSent().command, "the queued pause of the interruption")
        assertEquals(PAUSE, client.nextSent().command, "the resync of a Play that lifts the hold")
        assertEquals(PLAY, client.nextSent().command, "the call is over: the Play goes out")
    }

    @Test
    fun preparingAnOwnedQueueLiftsTheHoldAndWaitsForTheConnection() = runBlocking<Unit> {
        val local = playing()
        player.emit(PlayerEvent.PlaybackStopped(StopCause.Starved))
        client.nextSent()
        assertTrue(player.held.value)

        adapter.prepareQueue("someone-elses-queue")
        assertTrue(player.held.value, "a foreign queue changes nothing")

        player.state.value = PlayerState.Disabled
        val prepared = launch { adapter.prepareQueue(local.id) }
        await { player.held.value.takeUnless { it } }
        delay(SETTLE_MS)
        assertTrue(prepared.isActive, "waits for the player")
        await { client.recoveries.value.takeIf { it > 0 } }

        player.connect()
        prepared.join()
    }

    @Test
    fun theLocalPlayerOwnsItsIdItsQueueAndTheQueueItIsSyncedTo() = runBlocking<Unit> {
        val local = playing()
        adapter.onServerPlayerUpdate(local.copy(queueId = "leader-queue"))

        assertTrue(adapter.ownsQueue(local.id))
        assertTrue(adapter.ownsQueue("leader-queue"))
        assertFalse(adapter.ownsQueue("office"))
        assertNull(adapter.localPlayerData.value?.queueId, "no queue forwarded yet")
    }

    @Test
    fun aToggleTheServerRefusesGetsItsValueBack() = runBlocking<Unit> {
        playingAt(currentIndex = 0, itemCount = 1, crossfadeEnabled = false)
        val data = await { adapter.localPlayerData.value?.takeIf { it.queueInfo?.crossfadeEnabled == false } }
        client.refused += APICommands.PLAYER_QUEUES_CROSSFADE
        // The send runs on the adapter scope: without the gate, the refusal can revert the
        // toggle before the optimistic value is read.
        val answer = CompletableDeferred<Unit>().also { client.answerGate = it }

        adapter.handleLocalCommand(data, PlayerAction.ToggleCrossfade(current = false))
        assertEquals(true, adapter.localPlayerData.value?.queueInfo?.crossfadeEnabled, "optimistic")

        assertEquals(APICommands.PLAYER_QUEUES_CROSSFADE, client.nextSent().command)
        answer.complete(Unit)
        val restored = await { adapter.localPlayerData.value?.queueInfo?.crossfadeEnabled?.takeUnless { it } }
        assertFalse(restored)
    }

    /** The local player plays item [currentIndex] of [itemCount], paused in the tracker at a known position. */
    private suspend fun playingAt(currentIndex: Int, itemCount: Int, crossfadeEnabled: Boolean? = null) {
        playing()
        adapter.onServerQueueUpdate(
            QueueInfo(
                id = QUEUE_ID,
                available = true,
                currentIndex = currentIndex,
                shuffleEnabled = false,
                repeatMode = RepeatMode.OFF,
                autoPlayEnabled = false,
                elapsedTime = EPISODE_POSITION_SEC,
                elapsedTimeLastUpdated = null,
                currentItem = null,
                radioSource = emptyList(),
                itemCount = itemCount,
                crossfadeEnabled = crossfadeEnabled,
            ),
        )
        tracker.setAnchor(QUEUE_ID, elapsedSec = EPISODE_POSITION_SEC, isPlaying = false)
    }

    /**
     * Injects the synthetic local player and lets the server report it as playing. The adapter
     * mirrors the connected player id into the settings on its own scope, so the injection waits
     * for it: a synthetic made before the mirror lands carries the old id, and the test would then
     * push that id back through the server update.
     */
    private suspend fun playing(): Player {
        player.connect()
        await { settings.sendspinEffectivePlayerId.value.takeIf { it == PLAYER_ID } }
        adapter.onInitialPlayersReceived(hasLocalPlayer = false)
        val synthetic = await { adapter.localPlayerData.value?.player }
        adapter.onServerPlayerUpdate(synthetic.copy(isPlaying = true))
        await { adapter.wantsSession.value.takeIf { it } }
        return synthetic
    }

    private suspend fun <T : Any> await(read: () -> T?): T = withTimeout(TIMEOUT_MS) {
        var value = read()
        while (value == null) {
            delay(POLL_MS)
            value = read()
        }
        value
    }

    private class FakePlayer : SendspinPlayer {
        override val state = MutableStateFlow<PlayerState>(PlayerState.Disabled)
        private val _events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 16)
        override val events: Flow<PlayerEvent> = _events
        val held = MutableStateFlow(false)

        override fun hold(held: Boolean) {
            this.held.value = held
        }

        /** While true, the server still streams, so a confirmed pause stays held. */
        var streaming = false

        override fun releaseHoldAtStreamEnd() {
            if (!streaming) held.value = false
        }

        @kotlin.concurrent.Volatile
        var connectionChecks = 0

        override fun checkConnection() {
            connectionChecks++
        }

        fun connect() {
            state.value = PlayerState.Connected(PLAYER_ID, "server", ClockQuality.Good, AudioStatus.IDLE)
        }

        /** Waits for [subscribers] collectors first: the flow has no replay. */
        suspend fun emit(event: PlayerEvent, subscribers: Int = 1) {
            withTimeoutOrNull(TIMEOUT_MS) { _events.subscriptionCount.first { it >= subscribers } }
                ?: fail("$subscribers collectors of the player events not subscribed within $TIMEOUT_MS ms")
            _events.emit(event)
        }
    }

    private class RecordingClient : StubServiceClient() {
        override val sessionState = MutableStateFlow<SessionState>(SessionState.Disconnected.Initial)
        override val isReadyForCommands = MutableStateFlow(true)
        val sent = Channel<Request>(Channel.UNLIMITED)

        /** Commands that the server answers with an error. */
        val refused = mutableSetOf<String>()

        /** While set, each answer waits for it, so a test can read the state before the answer lands. */
        var answerGate: CompletableDeferred<Unit>? = null
        val recoveries = MutableStateFlow(0)
        val foreground = MutableSharedFlow<Unit>()
        override val foregroundEvents: Flow<Unit> = foreground

        override suspend fun sendRequest(request: Request): Result<Answer> {
            sent.send(request)
            answerGate?.await()
            return Result.success(
                Answer(
                    buildJsonObject {
                        if (request.command in refused) put("error_code", JsonPrimitive(INVALID_COMMAND))
                    },
                ),
            )
        }

        suspend fun nextSent(): Request =
            withTimeoutOrNull(TIMEOUT_MS) { sent.receive() } ?: fail("no request sent within $TIMEOUT_MS ms")

        override fun requestCommandRecovery() {
            recoveries.value++
        }
    }

    private companion object {
        val PAUSE = APICommands.playersCmd("pause")
        val PLAY = APICommands.playersCmd("play")
        val NEXT = APICommands.playersCmd("next")
        val STOP = APICommands.playersCmd("stop")
        const val QUEUE_ID = "queue"
        const val PLAYER_ID = "player"
        const val EPISODE_POSITION_SEC = 1800.0
        const val TIMEOUT_MS = 5_000L
        const val INVALID_COMMAND = 5
        const val POLL_MS = 10L
        const val SETTLE_MS = 300L
    }
}
