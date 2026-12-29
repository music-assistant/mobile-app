package io.music_assistant.client.feature

import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.UserPreferences.Companion.SHOW_GROUPED_PLAYERS
import io.music_assistant.client.data.model.server.PlayerState
import io.music_assistant.client.data.model.server.ServerMediaItem
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerMediaItemFixtures
import io.music_assistant.client.support.ServerPlayerFixtures
import io.music_assistant.client.support.get
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.Page
import io.music_assistant.client.support.pages.assertPlayer
import io.music_assistant.client.support.pages.clickCurrentPlayer
import io.music_assistant.client.support.pages.expandPlayer
import io.music_assistant.client.support.pages.pause
import io.music_assistant.client.support.pages.playMedia
import io.music_assistant.client.support.rules.createTestRuleChain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.JsonPrimitive
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.cd_current_player
import musicassistantclient.composeapp.generated.resources.cd_more
import musicassistantclient.composeapp.generated.resources.players_hide_unavailable
import musicassistantclient.composeapp.generated.resources.players_show_grouped
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class PlayerTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    private val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)

    @Test
    fun `shows message when nothing is playing`() {
        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        launchLoggedInApp(composeTestRule, serviceClient)
            .assertPlayer(player.displayName, playing = false, item = null)
            .expandPlayer(player.displayName, playing = false, item = null)
    }

    @Test
    fun `can play album`() {
        val album = ServerMediaItemFixtures.album()
        val track = ServerMediaItemFixtures.track(album = album)
        serviceClient.addItems(track)

        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(album)
            .clickPlay()
            .assertPlayer(player.displayName, playing = true, item = track.name)
            .assertPlayerState(
                serviceClient,
                player.playerId,
                playerState = PlayerState.PLAYING,
                serverMediaItem = track,
            )
    }

    @Test
    fun `can play track from album`() {
        val album = ServerMediaItemFixtures.album()
        val track1 = ServerMediaItemFixtures.track(album = album)
        val track2 = ServerMediaItemFixtures.track(album = album)
        serviceClient.addItems(track1, track2)

        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(album)
            .playMedia(track2)
            .assertPlayer(player.displayName, playing = true, item = track2.name)
            .assertPlayerState(
                serviceClient,
                player.playerId,
                playerState = PlayerState.PLAYING,
                serverMediaItem = track2,
            )
            .playMedia(track1)
            .assertPlayer(player.displayName, playing = true, item = track1.name)
            .assertPlayerState(
                serviceClient,
                player.playerId,
                playerState = PlayerState.PLAYING,
                serverMediaItem = track1,
            )
    }

    @Test
    fun `can pause playback`() {
        val track = ServerMediaItemFixtures.track()
        serviceClient.addItems(track)

        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        launchLoggedInApp(composeTestRule, serviceClient)
            .playMedia(track)
            .assertPlayer(player.displayName, playing = true, item = track.name)
            .pause()
            .assertPlayer(player.displayName, playing = false, item = track.name)
            .assertPlayerState(
                serviceClient,
                player.playerId,
                playerState = PlayerState.PAUSED,
                serverMediaItem = track,
            )
    }

    @Test
    fun `shows track that started while reconnecting`() {
        val track1 = ServerMediaItemFixtures.track()
        val track2 = ServerMediaItemFixtures.track()
        serviceClient.addItems(track1, track2)

        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        val page = launchLoggedInApp(composeTestRule, serviceClient)
            .playMedia(track1)
            .assertPlayer(player.displayName, playing = true, item = track1.name)

        val listeners = serviceClient.eventListeners
        val signIn = CompletableDeferred<Unit>()
        serviceClient.authorizeGate = signIn
        serviceClient.setReconnecting(true)
        serviceClient.playOnServer(player, track2)
        serviceClient.setReconnecting(false)

        // A StateFlow drops a value that nobody read yet. If the app misses the whole reconnect,
        // it sees the same session and does not fetch the players again.
        composeTestRule.waitUntil("the app sees the reconnect") { serviceClient.eventListeners < listeners }
        signIn.complete(Unit)

        // The track shows only after re-auth, a re-fetch of players and queues and the
        // player debounce, which takes more than the default second on a slow runner.
        page.assertPlayer(player.displayName, playing = true, item = track2.name, timeoutMillis = 5_000)
    }

    @Test
    fun `can change current player`() {
        val album = ServerMediaItemFixtures.album()
        val track = ServerMediaItemFixtures.track(album = album)
        serviceClient.addItems(track)

        // By default, players are sorted alphabetically
        val player1 = ServerPlayerFixtures.player(name = "A")
        val player2 = ServerPlayerFixtures.player(name = "B")
        serviceClient.addPlayers(player1, player2)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickCurrentPlayer(player1.displayName)
            .selectPlayer(player2.displayName)
            .clickOnMedia(album)
            .clickPlay()
            .assertPlayer(player2.displayName, playing = true, item = track.name)
            .assertPlayerState(
                serviceClient,
                player2.playerId,
                playerState = PlayerState.PLAYING,
                serverMediaItem = track,
            )
    }

    @Test
    fun `lists a grouped player only with the show grouped players option`() {
        // By default, players are sorted alphabetically: the member comes before its leader.
        val leader = ServerPlayerFixtures.player(name = "Living room")
        val member = ServerPlayerFixtures.player(name = "Bedroom")
            .copy(syncedTo = leader.playerId, activeSource = leader.playerId)
        serviceClient.addPlayers(leader.copy(groupMembers = setOf(leader.playerId, member.playerId)), member)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickCurrentPlayer(leader.displayName)
        composeTestRule.onNodeWithText(member.displayName).assertDoesNotExist()

        toggleShowGroupedPlayers()

        composeTestRule.waitUntil("the grouped player is listed") {
            composeTestRule.onAllNodesWithText(member.displayName).fetchSemanticsNodes().isNotEmpty()
        }
        assertThat(serviceClient.preferences[SHOW_GROUPED_PLAYERS], equalTo(JsonPrimitive(true)))
    }

    @Test
    fun `selects the leader while the chosen player is grouped and has no page`() {
        // The leader is not the first player, so it is not the fallback for a missing player.
        val first = ServerPlayerFixtures.player(name = "Attic")
        val leader = ServerPlayerFixtures.player(name = "Living room")
        val member = ServerPlayerFixtures.player(name = "Bedroom")
            .copy(syncedTo = leader.playerId, activeSource = leader.playerId)
        serviceClient.addPlayers(first, leader.copy(groupMembers = setOf(leader.playerId, member.playerId)), member)
        serviceClient.setPreference(SHOW_GROUPED_PLAYERS, JsonPrimitive(true))

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickCurrentPlayer(first.displayName)
            .selectPlayer(member.displayName)
            .clickCurrentPlayer(member.displayName)
        toggleShowGroupedPlayers()
        waitForCurrentPlayer(leader.displayName)

        // The choice of the user stays, so the player is selected again when it has a page.
        toggleShowGroupedPlayers()
        waitForCurrentPlayer(member.displayName)
    }

    @Test
    fun `lists an unavailable player until the hide unavailable option is on`() {
        val player = ServerPlayerFixtures.player(name = "Living room")
        val unavailable = ServerPlayerFixtures.player(name = "Bedroom").copy(available = false)
        serviceClient.addPlayers(player, unavailable)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickCurrentPlayer(player.displayName)
        composeTestRule.waitUntil("the unavailable player is listed") {
            composeTestRule.onAllNodesWithText(unavailable.displayName).fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithContentDescription(Res.string.cd_more.get()).performClick()
        composeTestRule.onNodeWithText(Res.string.players_hide_unavailable.get()).performClick()

        composeTestRule.waitUntil("the unavailable player is hidden") {
            composeTestRule.onAllNodesWithText(unavailable.displayName).fetchSemanticsNodes().isEmpty()
        }
    }

    private fun toggleShowGroupedPlayers() {
        composeTestRule.onNodeWithContentDescription(Res.string.cd_more.get()).performClick()
        composeTestRule.onNodeWithText(Res.string.players_show_grouped.get()).performClick()
    }

    private fun waitForCurrentPlayer(name: String) {
        composeTestRule.waitUntil("current player is '$name'") {
            composeTestRule
                .onNodeWithContentDescription(Res.string.cd_current_player.get().format(name))
                .isDisplayed()
        }
    }
}

private fun <T : Page> T.assertPlayerState(
    serviceClient: FakeServiceClient,
    playerId: String,
    playerState: PlayerState,
    serverMediaItem: ServerMediaItem?,
): T {
    assertThat(serviceClient.getState(playerId), equalTo(playerState))
    assertThat(serviceClient.getCurrentlyPlaying(playerId), equalTo(serverMediaItem))
    return this
}
