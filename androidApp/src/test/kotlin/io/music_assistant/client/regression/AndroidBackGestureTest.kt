package io.music_assistant.client.regression

import android.Manifest
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.server.ROOM_CORRECTION_MIN_SCHEMA
import io.music_assistant.client.data.model.server.Scope
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerMediaItemFixtures
import io.music_assistant.client.support.ServerPlayerFixtures
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.assertOnPage
import io.music_assistant.client.support.pages.clickSettings
import io.music_assistant.client.support.pages.expandPlayer
import io.music_assistant.client.support.pages.playMedia
import io.music_assistant.client.support.rules.createTestRuleChain
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class AndroidBackGestureTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)

    @Test
    fun `using back while on expanded player closes the player instead of popping nav stack`() {
        val album = ServerMediaItemFixtures.album()
        val track = ServerMediaItemFixtures.track(album = album)
        serviceClient.addItems(track)

        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        val itemDetailsPage = launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(album)
        itemDetailsPage
            .clickPlay()
            .expandPlayer(player.displayName, playing = true, item = track.name)

        androidBack()
        itemDetailsPage.assertOnPage()
    }

    @Test
    fun `using back while on expanded player doesn't close app`() {
        val album = ServerMediaItemFixtures.album()
        val track = ServerMediaItemFixtures.track(album = album)
        serviceClient.addItems(track)

        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        val homePage = launchLoggedInApp(composeTestRule, serviceClient)
        homePage
            .playMedia(track)
            .expandPlayer(player.displayName, playing = true, item = track.name)

        androidBack()
        homePage.assertOnPage()
    }

    @Test
    fun `can return from settings with back`() {
        val homePage = launchLoggedInApp(composeTestRule, serviceClient)
        val settingsPage = homePage.clickSettings()
        settingsPage.clickConnection()

        androidBack()
        settingsPage.assertOnPage()
        androidBack()
        homePage.assertOnPage()
    }

    @Test
    fun `using back during a measurement asks before it stops`() {
        val player = ServerPlayerFixtures.player()
        serviceClient.schemaVersion = ROOM_CORRECTION_MIN_SCHEMA
        serviceClient.extraScopes += Scope.CONFIG_PLAYERS_WRITE
        serviceClient.addPlayers(player)
        serviceClient.openRoomCorrectionSession = RoomCorrectionSession(
            "session",
            player.playerId,
            state = RoomCorrectionState.SPOT_DONE,
            phoneChecked = true,
        )
        shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .grantPermissions(Manifest.permission.RECORD_AUDIO)

        val roomCorrectionPage = launchLoggedInApp(composeTestRule, serviceClient)
            .expandPlayer(player.displayName, playing = false, item = null)
            .openRoomCorrection()
            .tap("Continue")
            .assertShows("Finish now")

        androidBack()
        roomCorrectionPage.assertShows("Stop measuring?")
    }

    private fun androidBack() {
        composeTestRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
    }
}
