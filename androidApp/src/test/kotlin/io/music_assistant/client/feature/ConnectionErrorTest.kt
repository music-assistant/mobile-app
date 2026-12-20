package io.music_assistant.client.feature

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.HomeAssistantAddressException
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerMediaItemFixtures
import io.music_assistant.client.support.get
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.AuthenticatePage
import io.music_assistant.client.support.pages.ConnectPage
import io.music_assistant.client.support.pages.DiscoverPage
import io.music_assistant.client.support.pages.assertMediaDisplayed
import io.music_assistant.client.support.pages.assertNoNetworkBanner
import io.music_assistant.client.support.pages.assertOnPage
import io.music_assistant.client.support.pages.assertReconnectingBanner
import io.music_assistant.client.support.pages.clickBack
import io.music_assistant.client.support.pages.clickOnMedia
import io.music_assistant.client.support.pages.clickSettings
import io.music_assistant.client.support.rules.createTestRuleChain
import io.music_assistant.client.support.withGate
import io.music_assistant.client.ui.compose.home.HomeScreenSemantics
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.nav_discover
import musicassistantclient.composeapp.generated.resources.settings_error_home_assistant_address
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config
import kotlin.getValue

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class ConnectionErrorTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)

    @Test
    fun `shows error when connection fails`() {
        launchLoggedInApp(composeTestRule, serviceClient)

        serviceClient.setConnectionError(Exception("OH NO!"))
        val connectPage = ConnectPage(composeTestRule, savedCredentials = true)
            .assertOnPage()
            .connectWithError("OH NO!")

        serviceClient.setConnectionError(null)
        connectPage.connect(DiscoverPage(composeTestRule))
    }

    @Test
    fun `explains the error when the address is Home Assistant`() {
        launchLoggedInApp(composeTestRule, serviceClient)

        serviceClient.setConnectionError(HomeAssistantAddressException(Exception("OH NO!")))
        ConnectPage(composeTestRule, savedCredentials = true)
            .assertOnPage()
            .connectWithError(Res.string.settings_error_home_assistant_address.get())
    }

    @Test
    fun `shows reconnecting banner while reconnecting`() {
        val homePage = launchLoggedInApp(composeTestRule, serviceClient)

        serviceClient.setReconnecting(true)
        homePage.assertReconnectingBanner(true)

        serviceClient.setReconnecting(false)
        homePage.assertReconnectingBanner(false)
    }

    @Test
    fun `maintains the navigation stack after reconnecting`() {
        val artist = ServerMediaItemFixtures.artist()
        val album = ServerMediaItemFixtures.album(artist = artist)
        serviceClient.addItems(album)

        val artistPage = launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(artist, withinTag = HomeScreenSemantics.rowTag("recently_added_artists"))
        val albumPage = artistPage
            .clickOnMedia(album, Res.string.nav_discover.get())

        serviceClient.setReconnecting(true)
        albumPage.assertReconnectingBanner(true)

        // Make sure reconnecting takes a meaningful amount of time
        composeTestRule.withGate {
            serviceClient.authorizeGate = it
            serviceClient.setReconnecting(false)
        }

        albumPage.assertOnPage()
            .clickBack(artistPage)
    }

    @Test
    fun `shows no network banner when network is unavailable`() {
        val homePage = launchLoggedInApp(composeTestRule, serviceClient)

        serviceClient.setNetworkAvailable(false)
        homePage.assertNoNetworkBanner(true)

        serviceClient.setNetworkAvailable(true)
        homePage.assertNoNetworkBanner(false)
    }

    @Test
    fun `asks to log in when the address now hosts a different server`() {
        serviceClient.serverId = "1"
        val connectPage = launchLoggedInApp(composeTestRule, serviceClient)
            .clickSettings()
            .clickConnection()
            .disconnect()

        // Tokens are keyed by server id, so server "2" has none: the login form
        // opens instead of the connection failing.
        serviceClient.serverId = "2"
        connectPage.connect()
    }

    @Test
    fun `shows the data of the other server when a lost connection comes back on another server`() {
        val firstServerAlbum = ServerMediaItemFixtures.album()
        serviceClient.addItems(firstServerAlbum)
        serviceClient.serverId = "1"
        launchLoggedInApp(composeTestRule, serviceClient)
            .assertMediaDisplayed(firstServerAlbum)

        // The address now answers as server "2": the connect screen retries the saved
        // connection, and the login form opens because server "2" has no token.
        val secondServerAlbum = ServerMediaItemFixtures.album()
        serviceClient.addItems(secondServerAlbum)
        serviceClient.serverId = "2"
        serviceClient.forceDisconnect(Exception("Link lost"))

        AuthenticatePage(composeTestRule)
            .assertOnPage()
            .login(serviceClient.username, serviceClient.password)
            .assertMediaDisplayed(secondServerAlbum)
    }

    @Test
    fun `can log out and log in after authorizing with a token fails`() {
        launchLoggedInApp(composeTestRule, serviceClient)

        serviceClient.setReconnecting(true)

        serviceClient.accessToken = "new"
        serviceClient.setReconnecting(false)
        AuthenticatePage(composeTestRule)
            .logout()
            .login(serviceClient.username, serviceClient.password)
    }
}
