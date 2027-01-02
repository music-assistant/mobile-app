package io.music_assistant.client.feature

import android.os.Bundle
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.CarConnectionMonitor
import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.data.model.server.ServerMediaItemChapter
import io.music_assistant.client.services.CUSTOM_ACTION_NEXT
import io.music_assistant.client.services.CUSTOM_ACTION_PREVIOUS
import io.music_assistant.client.services.CUSTOM_ACTION_SEEK_BACK
import io.music_assistant.client.services.CUSTOM_ACTION_SEEK_FORWARD
import io.music_assistant.client.services.SESSION_BLOCK_DEBOUNCE_MS
import io.music_assistant.client.services.SharedMediaSessionManager
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.ServerMediaItemFixtures
import io.music_assistant.client.support.ServerPlayerFixtures
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.expandPlayer
import io.music_assistant.client.support.pages.pause
import io.music_assistant.client.support.rules.createTestRuleChain
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AndroidAutoSessionIsolationTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dataSource: MainDataSource by inject(MainDataSource::class.java)
    private val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)
    private val managerDispatcher = StandardTestDispatcher()
    private val carConnection = object : CarConnectionMonitor {
        override val connected = MutableStateFlow(false)
    }
    private val managerScope = TestScope(managerDispatcher)
    private lateinit var sharedSession: SharedMediaSessionManager

    private val noOpHandler = object : SharedMediaSessionManager.AutoPlayHandler {
        override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) = Unit
        override fun onPlayFromSearch(query: String?, extras: Bundle?) = Unit
    }

    @Before
    fun setUp() {
        sharedSession = SharedMediaSessionManager(
            ApplicationProvider.getApplicationContext(),
            dataSource,
            carConnection,
            managerScope,
        )
    }

    @After
    fun tearDown() {
        if (::sharedSession.isInitialized) {
            sharedSession.unbindAutoHost()
        }
        managerScope.cancel()
    }

    @Test
    fun `no car host means no isolation and no block`() = runTest(managerDispatcher) {
        runCurrent()
        assertFalse("car host active without a host", sharedSession.autoHostActive.value)
        assertFalse("session blocked without a host", sharedSession.sessionBlocked.value)
    }

    @Test
    fun `binding a car host with no local player blocks the session`() =
        runTest(managerDispatcher) {
            runCurrent()
            sharedSession.bindAutoHost(noOpHandler, isProjectionHost = true)
            assertTrue("projection host not active after bind", sharedSession.autoHostActive.value)

            awaitBlocked(expected = true)

            sharedSession.unbindAutoHost()
            assertFalse("car host active after unbind", sharedSession.autoHostActive.value)
            awaitBlocked(expected = false)
        }

    @Test
    fun `binding a non-projection host never isolates or blocks the session`() =
        runTest(managerDispatcher) {
            runCurrent()
            sharedSession.bindAutoHost(noOpHandler, isProjectionHost = false)
            assertFalse("non-projection host became active", sharedSession.autoHostActive.value)

            awaitBlocked(expected = false)

            sharedSession.unbindAutoHost()
            assertFalse("car host active after unbind", sharedSession.autoHostActive.value)
        }

    private fun awaitBlocked(expected: Boolean) {
        managerScope.testScheduler.advanceTimeBy(SESSION_BLOCK_DEBOUNCE_MS)
        managerScope.testScheduler.runCurrent()
        if (expected) {
            assertTrue("session not blocked", sharedSession.sessionBlocked.value)
        } else {
            assertFalse("session still blocked", sharedSession.sessionBlocked.value)
        }
    }

    /**
     * The session-level long-form phone layout, seen through a controller bound to the token:
     * the seek pair plus both track moves as custom actions, with the standard skip flags
     * stripped (only the notification's compact view reorders them — see MediaSessionActions).
     */
    private fun expectLongFormPausedPhoneLayout(): (PlaybackStateCompat) -> Boolean = { state ->
        state.state == PlaybackStateCompat.STATE_PAUSED &&
            state.customActions.map { it.action } == listOf(
                CUSTOM_ACTION_SEEK_BACK,
                CUSTOM_ACTION_SEEK_FORWARD,
                CUSTOM_ACTION_NEXT,
                CUSTOM_ACTION_PREVIOUS,
            ) &&
            state.actions and PlaybackStateCompat.ACTION_SKIP_TO_NEXT == 0L &&
            state.actions and PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS == 0L
    }

    private fun awaitControls(condition: (PlaybackStateCompat) -> Boolean) {
        val controller = MediaControllerCompat(
            ApplicationProvider.getApplicationContext(),
            sharedSession.acquire(),
        )
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            // The session's car responsiveness lives on virtual time; real IO runs on real threads.
            managerScope.testScheduler.advanceUntilIdle()
            condition(controller.playbackState)
        }
    }

    @Test
    fun `car connection changes republish long-form controls while paused`() {
        // An audiobook on the single (server) player, playing on the server session side and
        // paused from the app: with nothing else changing, surface flips must republish.
        val audiobook = ServerMediaItemFixtures.audiobook(
            duration = 600.0,
            chapters = listOf(
                ServerMediaItemChapter(position = 1, name = "One", start = 0.0, end = 300.0),
                ServerMediaItemChapter(position = 2, name = "Two", start = 300.0, end = 600.0),
            ),
        )
        val player = ServerPlayerFixtures.player()
        serviceClient.addItems(audiobook)
        serviceClient.addPlayers(player)
        serviceClient.playOnServer(player, audiobook)

        launchLoggedInApp(composeTestRule, serviceClient)
            .expandPlayer(player.displayName, playing = true, item = audiobook.name)
            .pause()

        awaitControls(expectLongFormPausedPhoneLayout())

        // Car connects: with no local player the car presentation empties the session
        // (after its debounce), and the stale phone controls must not linger on the car.
        carConnection.connected.value = true
        awaitControls { state ->
            state.state == PlaybackStateCompat.STATE_NONE && state.customActions.isEmpty()
        }

        // Car disconnects: the paused phone controls come back with the phone layout.
        carConnection.connected.value = false
        awaitControls(expectLongFormPausedPhoneLayout())
    }

    /**
     * Car surfacing only carries controls when a local player is set up: this connects
     * the fake server player under the Sendspin identity, so the car presentation is live
     * (not blocked) the moment the connection flips. Playback stays paused throughout.
     */
    @Test
    fun `car connection shows car controls and hands back phone controls while paused`() {
        val settings: SettingsRepository by inject(SettingsRepository::class.java)
        val localPlayerId = "local-player-id"
        settings.setSendspinEnabled(true)
        settings.setSendspinEffectivePlayerId(localPlayerId)

        val audiobook = ServerMediaItemFixtures.audiobook(
            duration = 600.0,
            chapters = listOf(
                ServerMediaItemChapter(position = 1, name = "One", start = 0.0, end = 300.0),
                ServerMediaItemChapter(position = 2, name = "Two", start = 300.0, end = 600.0),
            ),
        )
        val localPlayer = ServerPlayerFixtures.player(id = localPlayerId)
        serviceClient.addItems(audiobook)
        serviceClient.addPlayers(localPlayer)
        serviceClient.playOnServer(localPlayer, audiobook)

        launchLoggedInApp(composeTestRule, serviceClient)
            .expandPlayer(localPlayer.displayName, playing = true, item = audiobook.name)
            .pause()

        awaitControls(expectLongFormPausedPhoneLayout())

        // Car connects: the live car presentation advertises the standard skip flags and
        // only the seek pair as customs — without any new playback data arriving.
        carConnection.connected.value = true
        awaitControls { state ->
            state.state == PlaybackStateCompat.STATE_PAUSED &&
                state.actions and PlaybackStateCompat.ACTION_SKIP_TO_NEXT != 0L &&
                state.customActions.map { it.action } == listOf(
                    CUSTOM_ACTION_SEEK_BACK,
                    CUSTOM_ACTION_SEEK_FORWARD,
                )
        }

        // Car disconnects: the phone's long-form controls return, playback still paused.
        carConnection.connected.value = false
        awaitControls(expectLongFormPausedPhoneLayout())
    }
}
