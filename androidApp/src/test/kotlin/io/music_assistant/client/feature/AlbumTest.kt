package io.music_assistant.client.feature

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.server.SERVER_2_11_SCHEMA
import io.music_assistant.client.data.model.server.Scope
import io.music_assistant.client.data.model.server.ServerSortOption
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerMediaItemFixtures
import io.music_assistant.client.support.ServerPlayerFixtures
import io.music_assistant.client.support.get
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.clickItemOption
import io.music_assistant.client.support.pages.playMedia
import io.music_assistant.client.support.rules.createTestRuleChain
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.action_play_album_from_here
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class AlbumTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    private val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)

    @Test
    fun `clicking on a track plays the album from that track`() {
        val album = ServerMediaItemFixtures.album()
        val track1 = ServerMediaItemFixtures.track(album = album)
        val track2 = ServerMediaItemFixtures.track(album = album)
        val track3 = ServerMediaItemFixtures.track(album = album)
        serviceClient.addItems(track1, track2, track3)

        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(album)
            .playMedia(track2)

        assertThat(serviceClient.getQueueForPlayer(player), equalTo(listOf(track2, track3)))
    }

    @Test
    fun `clicking on a track plays just that track when the server says so`() {
        val album = ServerMediaItemFixtures.album()
        val track1 = ServerMediaItemFixtures.track(album = album)
        val track2 = ServerMediaItemFixtures.track(album = album)
        val track3 = ServerMediaItemFixtures.track(album = album)
        serviceClient.addItems(track1, track2, track3)
        serviceClient.extraScopes += Scope.CONFIG_CORE_READ
        serviceClient.coreSettings["default_play_action_album_track"] = "play_track"

        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(album)
            .playMedia(track2)

        assertThat(serviceClient.getQueueForPlayer(player), equalTo(listOf(track2)))
    }

    // Tall enough to draw every track: a grid key collides only between items on the screen.
    @Config(qualifiers = "w412dp-h1600dp")
    @Test
    fun `an album opens when the server order comes back to an earlier disc`() {
        serviceClient.schemaVersion = SERVER_2_11_SCHEMA
        serviceClient.sortOptions["album_tracks"] = listOf(ServerSortOption("track_number"), ServerSortOption("name"))
        val album = ServerMediaItemFixtures.album()
        val track1 = ServerMediaItemFixtures.track(album = album).copy(discNumber = 1)
        val track2 = ServerMediaItemFixtures.track(album = album).copy(discNumber = 2)
        val track3 = ServerMediaItemFixtures.track(album = album).copy(discNumber = 1)
        serviceClient.addItems(track1, track2, track3)

        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(album)
            .playMedia(track2)

        assertThat(serviceClient.getQueueForPlayer(player), equalTo(listOf(track2, track3)))
    }

    @Test
    fun `long pressing a track and clicking 'Play album from here' queues the rest of the album`() {
        val album = ServerMediaItemFixtures.album()
        val track1 = ServerMediaItemFixtures.track(album = album)
        val track2 = ServerMediaItemFixtures.track(album = album)
        val track3 = ServerMediaItemFixtures.track(album = album)
        serviceClient.addItems(track1, track2, track3)

        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(album)
            .clickItemOption(track2, Res.string.action_play_album_from_here.get())

        assertThat(serviceClient.getQueueForPlayer(player), equalTo(listOf(track2, track3)))
    }
}
