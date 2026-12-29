package io.music_assistant.client.feature

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.DeepLinkBus
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.play.PlayLinkRunner
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerPlayerFixtures
import io.music_assistant.client.support.get
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.LibraryListPage
import io.music_assistant.client.support.pages.assertOnPage
import io.music_assistant.client.support.pages.assertPlayer
import io.music_assistant.client.support.rules.createTestRuleChain
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.deep_link_player_not_selected
import musicassistantclient.composeapp.generated.resources.media_type_artists
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** A page link with a player selects that player and shows the page, not the players pager. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class DeepLinkPlayerSelectTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    private val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)
    private val deepLinkBus: DeepLinkBus by inject(DeepLinkBus::class.java)

    private val first = ServerPlayerFixtures.player(name = "Bedroom")
    private val second = ServerPlayerFixtures.player(name = "Kitchen")

    @Test
    fun `library link selects the named player`() {
        serviceClient.addPlayers(first, second)
        launchLoggedInApp(composeTestRule, serviceClient).assertPlayer(first.displayName)

        deepLinkBus.handle("musicassistant://app/library/artists?player=kitchen")

        artistsPage().assertOnPage().assertPlayer(second.displayName)
    }

    @Test
    fun `unknown player shows a message and keeps the selected player`() {
        serviceClient.addPlayers(first, second)
        launchLoggedInApp(composeTestRule, serviceClient).assertPlayer(first.displayName)

        deepLinkBus.handle("musicassistant://app/library/artists?player=Garage")
        val page = artistsPage().assertOnPage()
        ShadowLooper.idleMainLooper(PlayLinkRunner.PLAYER_TIMEOUT.inWholeMilliseconds, TimeUnit.MILLISECONDS)

        val message = Res.string.deep_link_player_not_selected.get("Garage")
        composeTestRule.waitUntil("message '$message'") {
            composeTestRule.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty()
        }
        page.assertPlayer(first.displayName)
    }

    @Test
    fun `new link without a player cancels the lookup of the earlier link`() {
        serviceClient.addPlayers(first, second)
        val home = launchLoggedInApp(composeTestRule, serviceClient).assertPlayer(first.displayName)

        deepLinkBus.handle("musicassistant://app/library/artists?player=Garage")
        artistsPage().assertOnPage()
        deepLinkBus.handle("musicassistant://app/home")
        home.assertOnPage()
        ShadowLooper.idleMainLooper(PlayLinkRunner.PLAYER_TIMEOUT.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        composeTestRule.waitForIdle()

        val message = Res.string.deep_link_player_not_selected.get("Garage")
        composeTestRule.onAllNodesWithText(message).assertCountEquals(0)
        home.assertPlayer(first.displayName)
    }

    private fun artistsPage() = LibraryListPage(Res.string.media_type_artists.get(), composeTestRule)
}
