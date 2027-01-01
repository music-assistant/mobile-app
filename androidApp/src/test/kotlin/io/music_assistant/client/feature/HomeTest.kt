package io.music_assistant.client.feature

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerMediaItemFixtures
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.assertFloatingBar
import io.music_assistant.client.support.pages.assertMediaDisplayed
import io.music_assistant.client.support.pages.assertMediaNotDisplayed
import io.music_assistant.client.support.rules.createTestRuleChain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class HomeTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)
    val settings: SettingsRepository by inject(SettingsRepository::class.java)

    @Test
    fun `can refresh home recommendations`() {
        val album1 = ServerMediaItemFixtures.album()
        serviceClient.addItems(album1)

        val homePage = launchLoggedInApp(composeTestRule, serviceClient)
            .assertMediaDisplayed(album1)

        val album2 = ServerMediaItemFixtures.album()
        serviceClient.addItems(album2)

        homePage.refresh()
            .assertMediaDisplayed(album2)
    }

    @Test
    fun `a reconnect that lands on another server loads the home rows again`() {
        val album1 = ServerMediaItemFixtures.album()
        serviceClient.addItems(album1)
        val homePage = launchLoggedInApp(composeTestRule, serviceClient)
            .assertMediaDisplayed(album1)

        // The same address now answers as another server that has a saved token, so the saved
        // sign-in lands on Main with the rows of the first server still on screen.
        serviceClient.setReconnecting(true)
        serviceClient.serverId = "other"
        settings.setTokenForServer("other", serviceClient.accessToken)
        val album2 = ServerMediaItemFixtures.album()
        serviceClient.addItems(album2)
        serviceClient.setReconnecting(false)

        homePage.assertMediaDisplayed(album2)
    }

    @Test
    fun `can refresh home shortcuts`() {
        val album = ServerMediaItemFixtures.album()
        serviceClient.addItems(album)

        val homePage = launchLoggedInApp(composeTestRule, serviceClient)

        serviceClient.addShortcut(album)

        homePage.refresh()
            .assertShortcutDisplayed(album)
    }

    @Test
    fun `shows error if data can't be loaded and can recover with refresh`() {
        val album = ServerMediaItemFixtures.album()
        serviceClient.addItems(album)
        val homePage = launchLoggedInApp(composeTestRule, serviceClient)
            .assertMediaDisplayed(album)

        serviceClient.setRequestErrors(true)
        homePage.refresh()
            .assertErrorLoadingData()
            .assertMediaNotDisplayed(album)

        serviceClient.setRequestErrors(false)
        homePage.refresh()
            .assertMediaDisplayed(album)
    }

    @Test
    fun `edit mode hides the floating player bar`() {
        serviceClient.addItems(ServerMediaItemFixtures.album())

        launchLoggedInApp(composeTestRule, serviceClient)
            .assertFloatingBar(showing = true)
            .editRows()
            .assertFloatingBar(showing = false)
            .saveRows()
            .assertFloatingBar(showing = true)
    }

    @Test
    fun `hiding a row saves it to the server layout`() {
        val album = ServerMediaItemFixtures.album()
        val track = ServerMediaItemFixtures.track()
        serviceClient.addItems(album, track)

        launchLoggedInApp(composeTestRule, serviceClient)
            .assertMediaDisplayed(album)
            .editRows()
            .toggleRow(ALBUMS_ROW_ID)
            .saveRows()
            .assertMediaNotDisplayed(album)

        composeTestRule.waitUntil("the server layout hides the albums row") {
            serviceClient.discoverRowsHidden() == listOf(ALBUMS_ROW_ID)
        }
    }

    @Test
    fun `a failed save puts the server layout back`() {
        val album = ServerMediaItemFixtures.album()
        val track = ServerMediaItemFixtures.track()
        serviceClient.addItems(album, track)

        val homePage = launchLoggedInApp(composeTestRule, serviceClient)
            .assertMediaDisplayed(album)
            .editRows()
            .toggleRow(ALBUMS_ROW_ID)

        serviceClient.setRequestErrors(true)
        homePage.saveRows()
        serviceClient.setRequestErrors(false)

        homePage.assertMediaDisplayed(album)
        assertNull(serviceClient.preferences["discover.rows"])
    }

    private fun FakeServiceClient.discoverRowsHidden(): List<String>? =
        (preferences["discover.rows"] as? JsonObject)?.get("hidden")?.jsonArray?.map { it.jsonPrimitive.content }

    private companion object {
        const val ALBUMS_ROW_ID = "library://folder/recently_added_albums"
    }
}
