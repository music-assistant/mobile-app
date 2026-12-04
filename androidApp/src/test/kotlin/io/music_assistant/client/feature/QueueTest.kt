package io.music_assistant.client.feature

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerMediaItemFixtures
import io.music_assistant.client.support.ServerPlayerFixtures
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.clickCurrentPlayer
import io.music_assistant.client.support.pages.expandPlayer
import io.music_assistant.client.support.rules.createTestRuleChain
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class QueueTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    private val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)

    @Test
    fun `can view current player queue`() {
        val album = ServerMediaItemFixtures.album()
        val track1 = ServerMediaItemFixtures.track(album = album)
        val track2 = ServerMediaItemFixtures.track(album = album)
        serviceClient.addItems(track1, track2)

        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(album)
            .clickPlay()
            .expandPlayer(player.displayName, playing = true, item = track1.name)
            .openQueue(1, 2)
            .assertQueue(track1.name, track2.name)
    }

    @Test
    fun `shows an item that another client appends to the queue of a group leader`() {
        val album = ServerMediaItemFixtures.album()
        val track1 = ServerMediaItemFixtures.track(album = album)
        val track2 = ServerMediaItemFixtures.track(album = album)
        val appended = ServerMediaItemFixtures.track()
        serviceClient.addItems(track1, track2, appended)

        // The child sorts before the leader and names the queue of the leader, as the server does.
        val leader = ServerPlayerFixtures.player(name = "Living room")
        val child = ServerPlayerFixtures.player(name = "Bedroom")
            .copy(syncedTo = leader.playerId, activeSource = leader.playerId)
        serviceClient.addPlayers(leader.copy(groupMembers = setOf(leader.playerId, child.playerId)), child)

        val page = launchLoggedInApp(composeTestRule, serviceClient)
            .clickCurrentPlayer(child.displayName)
            .selectPlayer(leader.displayName)
            .clickOnMedia(album)
            .clickPlay()
            .expandPlayer(leader.displayName, playing = true, item = track1.name)
            .openQueue(1, 2)
            .assertQueue(track1.name, track2.name)

        serviceClient.enqueueOnServer(leader, appended)

        page.assertQueue(appended.name)
    }

    @Test
    fun `can start an endless mix from a queue item`() {
        val album = ServerMediaItemFixtures.album()
        val track1 = ServerMediaItemFixtures.track(album = album)
        val track2 = ServerMediaItemFixtures.track(album = album)
        serviceClient.addItems(track1, track2)

        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        // The fake replaces the queue with the seed, so the queue shrinks to that one row.
        launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(album)
            .clickPlay()
            .expandPlayer(player.displayName, playing = true, item = track1.name)
            .openQueue(1, 2)
            .startEndlessMixFromQueue(track2.name)
            .assertQueue(track2.name)
            .assertNotInQueue(track1.name)
    }

    @Test
    fun `can clear current player queue`() {
        val album = ServerMediaItemFixtures.album()
        val track = ServerMediaItemFixtures.track(album = album)
        serviceClient.addItems(track)

        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(album)
            .clickPlay()
            .expandPlayer(player.displayName, playing = true, item = track.name)
            .clearQueue()
    }

    @Test
    fun `can transfer queue to another player`() {
        val album = ServerMediaItemFixtures.album()
        val track = ServerMediaItemFixtures.track(album = album)
        serviceClient.addItems(track)

        val player1 = ServerPlayerFixtures.player()
        val player2 = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player1, player2)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(album)
            .clickPlay()
            .expandPlayer(player1.displayName, playing = true, item = track.name)
            .transferQueue(player2.displayName) {
                composeTestRule.waitUntil("'${player2.displayName}' plays '${track.name}'") {
                    serviceClient.getCurrentlyPlaying(player2.playerId) == track
                }
            }
    }
}
