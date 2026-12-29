package io.music_assistant.client.feature

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.DeepLinkBus
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerMediaItemFixtures
import io.music_assistant.client.support.ServerPlayerFixtures
import io.music_assistant.client.support.get
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.LibraryListPage
import io.music_assistant.client.support.pages.SearchPage
import io.music_assistant.client.support.pages.assertOnPage
import io.music_assistant.client.support.pages.expandPlayer
import io.music_assistant.client.support.rules.createTestRuleChain
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.media_type_artists
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config

/** A page link must collapse the expanded player, or the page opens behind it. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class DeepLinkPlayerCollapseTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    private val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)
    private val deepLinkBus: DeepLinkBus by inject(DeepLinkBus::class.java)

    @Test
    fun `library category link collapses the expanded player`() {
        openLinkOverExpandedPlayer("musicassistant://app/library/artists")

        LibraryListPage(Res.string.media_type_artists.get(), composeTestRule).assertOnPage()
    }

    @Test
    fun `search link collapses the expanded player`() {
        openLinkOverExpandedPlayer("musicassistant://app/search")

        SearchPage(composeTestRule).assertOnPage()
    }

    private fun openLinkOverExpandedPlayer(url: String) {
        val album = ServerMediaItemFixtures.album()
        val track = ServerMediaItemFixtures.track(album = album)
        serviceClient.addItems(track)
        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(album)
            .clickPlay()
            .expandPlayer(player.displayName, playing = true, item = track.name)

        deepLinkBus.handle(url)

        composeTestRule.waitUntil("expanded player collapsed after $url") {
            composeTestRule.onAllNodesWithContentDescription("Collapse").fetchSemanticsNodes().isEmpty()
        }
    }
}
