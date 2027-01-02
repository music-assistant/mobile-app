package io.music_assistant.client.feature

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.ClickAction
import io.music_assistant.client.data.ClickActionPreference
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerMediaItemFixtures
import io.music_assistant.client.support.ServerPlayerFixtures
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.DiscoverPage
import io.music_assistant.client.support.pages.SettingsPage
import io.music_assistant.client.support.pages.clickBack
import io.music_assistant.client.support.pages.clickSettings
import io.music_assistant.client.support.pages.playMedia
import io.music_assistant.client.support.rules.createTestRuleChain
import kotlinx.serialization.json.JsonPrimitive
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config

/** What a tap on an item does is the user's choice, kept in the server preferences that the web app shares. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class TapTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    private val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)

    @Test
    fun `a tap on an album plays it when the user chose that in the web app`() {
        val album = ServerMediaItemFixtures.album()
        val tracks = List(2) { ServerMediaItemFixtures.track(album = album) }
        serviceClient.addItems(*tracks.toTypedArray())
        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)
        serviceClient.setPreference(ClickActionPreference.ALBUM.key, JsonPrimitive("play"))

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSettings()
            .clickTap()
            .assertChosen(ClickActionPreference.ALBUM, ClickAction.PLAY)
            .assertChosen(ClickActionPreference.ARTIST, ClickAction.BROWSE)
            .clickBack(SettingsPage(composeTestRule))
            .clickBack(DiscoverPage(composeTestRule))
            .playMedia(album)

        assertThat(serviceClient.getQueueForPlayer(player), equalTo(tracks))
    }

    @Test
    fun `a choice in the Tap settings is saved for the user and a tap follows it`() {
        val album = ServerMediaItemFixtures.album()
        val tracks = List(2) { ServerMediaItemFixtures.track(album = album) }
        serviceClient.addItems(*tracks.toTypedArray())
        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)
        serviceClient.setPreference("theme", JsonPrimitive("dark"))

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickSettings()
            .clickTap()
            .assertChosen(ClickActionPreference.ALBUM, ClickAction.BROWSE)
            .choose(ClickActionPreference.ALBUM, ClickAction.PLAY)
            .assertChosen(ClickActionPreference.ALBUM, ClickAction.PLAY)
            .clickBack(SettingsPage(composeTestRule))
            .clickBack(DiscoverPage(composeTestRule))
            .playMedia(album)

        composeTestRule.waitUntil("the choice is saved") {
            serviceClient.preferences[ClickActionPreference.ALBUM.key] == JsonPrimitive("play")
        }
        // The web app's preferences stay.
        assertThat(serviceClient.preferences["theme"], equalTo(JsonPrimitive("dark")))
        assertThat(serviceClient.getQueueForPlayer(player), equalTo(tracks))
    }
}
