package io.music_assistant.client.feature

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.UserPreferences.Companion.SHOW_GROUPED_PLAYERS
import io.music_assistant.client.data.repository.QueueItemsStore
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerMediaItemFixtures
import io.music_assistant.client.support.ServerPlayerFixtures
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.clickCurrentPlayer
import io.music_assistant.client.support.pages.expandPlayer
import io.music_assistant.client.support.rules.createTestRuleChain
import io.music_assistant.client.ui.compose.home.CollapsibleQueueSemantics
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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
        // The user lists the grouped players, so the child has a page.
        serviceClient.setPreference(SHOW_GROUPED_PLAYERS, JsonPrimitive(true))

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
    fun `loads the rows of a long queue by page as they scroll into view`() {
        val album = ServerMediaItemFixtures.album()
        // Four pages: the system window around the current item covers the first three.
        val tracks = List(4 * QueueItemsStore.PAGE_SIZE) { ServerMediaItemFixtures.track(album = album) }
        val lastPageOffset = 3 * QueueItemsStore.PAGE_SIZE
        serviceClient.addItems(*tracks.toTypedArray())

        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        val page = launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(album)
            .clickPlay()
            .expandPlayer(player.displayName, playing = true, item = tracks.first().name)
            .openQueue(1, tracks.size)
            .assertQueue(tracks.first().name)
        composeTestRule.runOnIdle {
            assertFalse(lastPageOffset in serviceClient.queueItemOffsets, "the last page loads only when it is shown")
        }

        composeTestRule.onNodeWithTag(CollapsibleQueueSemantics.QUEUE_TAG).performScrollToIndex(tracks.lastIndex)

        page.assertQueue(tracks.last().name)
        composeTestRule.waitUntil("the placeholder rows are gone") {
            composeTestRule.onAllNodesWithTag(CollapsibleQueueSemantics.PLACEHOLDER_TAG).fetchSemanticsNodes().isEmpty()
        }
        composeTestRule.runOnIdle {
            assertTrue(lastPageOffset in serviceClient.queueItemOffsets)
            assertTrue(serviceClient.queueItemOffsets.all { it % QueueItemsStore.PAGE_SIZE == 0 })
        }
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
