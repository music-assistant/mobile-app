package io.music_assistant.client.feature

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.DeepLinkBus
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.server.AudioDspDetails
import io.music_assistant.client.data.model.server.PlayerFeature
import io.music_assistant.client.data.model.server.PlayerState
import io.music_assistant.client.data.model.server.ROOM_CORRECTION_MIN_SCHEMA
import io.music_assistant.client.data.model.server.Scope
import io.music_assistant.client.data.model.server.roomcorrection.Design
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionProfile
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession.CorrectionResult
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession.Issue
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession.Spot
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSetting
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import io.music_assistant.client.data.model.server.roomcorrection.STANDARD_VARIANT
import io.music_assistant.client.data.model.server.roomcorrection.SpotStatus
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerMediaItemFixtures
import io.music_assistant.client.support.ServerPlayerFixtures
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.ExpandedPlayerPage
import io.music_assistant.client.support.pages.RoomCorrectionPage
import io.music_assistant.client.support.pages.assertOnPage
import io.music_assistant.client.support.pages.expandPlayer
import io.music_assistant.client.support.rules.createTestRuleChain
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class RoomCorrectionTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    private val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)
    private val deepLinkBus: DeepLinkBus by inject(DeepLinkBus::class.java)
    private val player = ServerPlayerFixtures.player()
        .copy(volumeLevel = 20f, supportedFeatures = listOf(PlayerFeature.VOLUME_SET))

    @Before
    fun addPlayer() {
        serviceClient.schemaVersion = ROOM_CORRECTION_MIN_SCHEMA
        serviceClient.extraScopes += Scope.CONFIG_PLAYERS_WRITE
        serviceClient.addPlayers(player)
    }

    @Test
    fun `the user chooses which saved correction plays`() {
        serviceClient.roomCorrections =
            listOf(RoomCorrectionProfile("p1", "Sofa"), RoomCorrectionProfile("p2", "Dining table"))

        expandPlayer()
            .openRoomCorrection()
            .assertPlays("Off")
            .choose("Dining table")
            .assertPlays("Dining table")
    }

    @Test
    fun `the menu names the correction that plays`() {
        serviceClient.roomCorrections = listOf(RoomCorrectionProfile("p1", "Sofa"))
        serviceClient.roomCorrection = RoomCorrectionSetting(player.playerId, enabled = true, profileId = "p1")

        expandPlayer().assertRoomCorrection("Sofa")
    }

    @Test
    fun `the menu says when grouping pauses the correction`() {
        val track = ServerMediaItemFixtures.track()
        serviceClient.roomCorrections = listOf(RoomCorrectionProfile("p1", "Sofa"))
        serviceClient.roomCorrection = RoomCorrectionSetting(player.playerId, enabled = true, profileId = "p1")
        serviceClient.setPlayerDspState(player, AudioDspDetails.STATE_DISABLED_BY_UNSUPPORTED_GROUP)
        serviceClient.playOnServer(player, track)

        launchLoggedInApp(composeTestRule, serviceClient)
            .expandPlayer(player.displayName, playing = true, item = track.name)
            .assertRoomCorrection("Sofa · Paused while grouped")
    }

    @Test
    fun `the menu says when a saved correction is off`() {
        serviceClient.roomCorrections = listOf(RoomCorrectionProfile("p1", "Sofa"))

        expandPlayer().assertRoomCorrection("Off")
    }

    @Test
    fun `the menu shows only the title without a saved correction`() {
        serviceClient.roomCorrections = emptyList()

        expandPlayer().assertRoomCorrection(subtitle = null)
    }

    @Test
    fun `the menu says when the server does not know the commands`() {
        serviceClient.roomCorrections = null

        expandPlayer().assertRoomCorrection("Your server does not have this yet. Update it.")
    }

    @Test
    fun `an older server has no room correction entry`() {
        serviceClient.schemaVersion = ROOM_CORRECTION_MIN_SCHEMA - 1

        expandPlayer().assertNoRoomCorrection()
    }

    @Test
    fun `a server that does not know the commands asks for an update`() {
        serviceClient.roomCorrections = null

        expandPlayer().openRoomCorrection().assertServerNeedsUpdate()
    }

    @Test
    fun `measuring starts with the listening area and then the test volume`() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .grantPermissions(Manifest.permission.RECORD_AUDIO)

        expandPlayer()
            .openRoomCorrection()
            .tap("Measure your room")
            .tap("Whole room")
            .tap("Start measuring")
            .tap("Got it")
            .tap("My microphone is somewhere else")
            .tap("My phone's microphone is not at the bottom")
            .assertShows("Set the test volume")
    }

    @Test
    fun `the virtual bass of a saved correction is switched beside its sound`() {
        val on = mapOf("dip_lift" to false, "virtual_bass" to true)
        serviceClient.roomCorrections = listOf(RoomCorrectionProfile("p1", "Sofa"))
        serviceClient.roomCorrectionResult = CorrectionResult(
            design = Design(options = on),
            availableOptions = listOf("dip_lift", "virtual_bass"),
            defaultOptions = on,
        )

        expandPlayer()
            .openRoomCorrection()
            .adjustSound()
            .assertSwitch("Virtual bass", on = true)
            .toggle("Virtual bass")
            .assertSwitch("Virtual bass", on = false)

        assertEquals(on + ("virtual_bass" to false), serviceClient.roomCorrectionResult.design.options)
    }

    @Test
    fun `a server without virtual bass offers no switch for it`() {
        serviceClient.roomCorrections = listOf(RoomCorrectionProfile("p1", "Sofa"))
        serviceClient.roomCorrectionResult = CorrectionResult(
            availableOptions = listOf("dip_lift"),
            defaultOptions = mapOf("dip_lift" to false),
        )

        expandPlayer()
            .openRoomCorrection()
            .adjustSound()
            .assertShows("Bass and treble")
            .assertNotShown("Virtual bass")
    }

    @Test
    fun `a link asks before it opens a measurement for its player`() {
        launchLoggedInApp(composeTestRule, serviceClient)

        deepLinkBus.handle("musicassistant://app/room-correction?player_id=${player.playerId}")

        RoomCorrectionPage(composeTestRule).assertAsksToMeasure(player.displayName)
    }

    @Test
    fun `the same link opened again checks again after an error`() {
        val link = "musicassistant://app/room-correction?player_id=${player.playerId}"
        serviceClient.extraScopes -= Scope.CONFIG_PLAYERS_WRITE
        launchLoggedInApp(composeTestRule, serviceClient)
        deepLinkBus.handle(link)
        val page = RoomCorrectionPage(composeTestRule)
            .assertShows("Your account on this server is not allowed to change speaker settings.")

        serviceClient.extraScopes += Scope.CONFIG_PLAYERS_WRITE
        deepLinkBus.handle(link)

        page.assertAsksToMeasure(player.displayName)
    }

    @Test
    fun `a link on an older server asks for an update and closes`() {
        serviceClient.schemaVersion = ROOM_CORRECTION_MIN_SCHEMA - 1
        val home = launchLoggedInApp(composeTestRule, serviceClient)

        deepLinkBus.handle("musicassistant://app/room-correction?player_id=${player.playerId}")

        RoomCorrectionPage(composeTestRule).assertServerNeedsUpdate().clickDone()
        home.assertOnPage()
    }

    @Test
    fun `finishing with all recommended spots does not ask again`() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .grantPermissions(Manifest.permission.RECORD_AUDIO)
        serviceClient.openRoomCorrectionSession = RoomCorrectionSession(
            "session",
            player.playerId,
            state = RoomCorrectionState.SPOT_DONE,
            spots = listOf(Spot(0, SpotStatus.OK), Spot(1, SpotStatus.OK)),
            nextSpot = 2,
            spotsRecommended = 2,
            spotsMax = 2,
            phoneChecked = true,
            canFinish = true,
        )

        expandPlayer()
            .openRoomCorrection()
            .tap("Continue")
            .tap("Finish now")
            .assertShows("Working out the correction")
    }

    @Test
    fun `a spot is measured again when both speakers changed their sound`() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .grantPermissions(Manifest.permission.RECORD_AUDIO)
        val issues = listOf(Issue("speaker_changed", "info", "FL"), Issue("speaker_changed", "info", "FR"))
        serviceClient.openRoomCorrectionSession = RoomCorrectionSession(
            "session",
            player.playerId,
            state = RoomCorrectionState.SPOT_DONE,
            spots = listOf(Spot(0, SpotStatus.OK, issues)),
            issues = issues,
            nextSpot = 1,
            phoneChecked = true,
            canMeasure = true,
        )

        expandPlayer()
            .openRoomCorrection()
            .tap("Continue")
            .scrollAndTap("Measure again")
            .assertShows("Go back to spot 1 and measure it again.")
    }

    @Test
    fun `the last spot is measured again when the speaker changed its sound`() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .grantPermissions(Manifest.permission.RECORD_AUDIO)
        val issues = listOf(Issue("speaker_changed", "info", "FL"))
        serviceClient.openRoomCorrectionSession = RoomCorrectionSession(
            "session",
            player.playerId,
            state = RoomCorrectionState.SPOT_DONE,
            spots = listOf(Spot(0, SpotStatus.OK, issues)),
            issues = issues,
            nextSpot = 1,
            spotsMax = 1,
            phoneChecked = true,
            canMeasure = false,
        )

        expandPlayer()
            .openRoomCorrection()
            .tap("Continue")
            .scrollAndTap("Measure again")
            .assertShows("Go back to spot 1 and measure it again.")
    }

    @Test
    fun `the music for a result is searched once the query is submitted`() {
        val track = ServerMediaItemFixtures.track()
        serviceClient.addItems(track)

        openResult()
            .tap("Choose music")
            .typeQuery(track.name.dropLast(1))
            .typeQuery(track.name.takeLast(1))
            .submitQuery(track.name)
            .assertListed(track.name)

        assertEquals(listOf(track.name), serviceClient.searchQueries)
    }

    @Test
    fun `a query that was not submitted is not searched when the music picker opens again`() {
        openResult()
            .tap("Choose music")
            .typeQuery("Unfinished")
            .closeSheet()
            .tap("Choose music")
            .submitQuery("Unfinished")

        composeTestRule.waitUntil("the submitted query is searched") { serviceClient.searchQueries.isNotEmpty() }
        assertEquals(listOf("Unfinished"), serviceClient.searchQueries)
    }

    @Test
    fun `a recent search in the music picker fills the search field and runs again`() {
        val track = ServerMediaItemFixtures.track(name = "Onion")
        serviceClient.addItems(track)
        serviceClient.setPreference("search.recent", JsonArray(listOf(JsonPrimitive("onio"))))

        openResult()
            .tap("Choose music")
            .tap("onio")
            .assertListed(track.name)
            .submitQuery("onio")
    }

    @Test
    fun `a search that finds the same track twice lists both`() {
        val track = ServerMediaItemFixtures.track()
        serviceClient.addItems(track, track.copy(name = "${track.name} (live)"))

        openResult()
            .tap("Choose music")
            .typeQuery(track.name)
            .submitQuery(track.name)
            .assertListed(track.name)
            .assertListed("${track.name} (live)")
    }

    @Test
    fun `the chosen player volume stays while the player has not reported it yet`() {
        openResult().assertVolume(20).setVolume(60).assertVolume(60)
    }

    @Test
    fun `the player volume cannot be changed while the player is off`() {
        val page = openResult().assertVolume(20)
        val features = player.supportedFeatures + PlayerFeature.POWER

        serviceClient.changeOnServer(
            player.copy(supportedFeatures = features, powerControl = "native", powered = false),
        )

        page.assertVolumeDisabled()
    }

    @Test
    fun `an unknown player volume is not shown as zero`() {
        val page = openResult().assertVolume(20)

        serviceClient.changeOnServer(player.copy(volumeLevel = null))

        page.assertVolumeDisabled().assertNotShown("0")
    }

    @Test
    fun `radio that plays for a result is stopped instead of paused`() {
        val page = openResult()
        serviceClient.playOnServer(player, ServerMediaItemFixtures.radio())

        page.scrollAndTapIcon("Stop")

        composeTestRule.waitUntil("the radio stopped") { serviceClient.getState(player.playerId) == PlayerState.IDLE }
    }

    @Test
    fun `the note about a quieter correction stays while the preview plays without it`() {
        val note = "Your music plays a little quieter than before."
        openResult(CorrectionResult(quieterDb = mapOf(STANDARD_VARIANT to 3.0)))
            .scrollAndAssertShows(note)
            .scrollAndTap("Off")
            .assertPlays("Off")
            .scrollAndAssertShows(note)
    }

    @Test
    fun `the note about a quieter correction follows a precision picked while the correction is off`() {
        openResult(
            CorrectionResult(
                variants = mapOf("detailed" to RoomCorrectionSession.Variant()),
                quieterDb = mapOf(STANDARD_VARIANT to 3.0, "detailed" to 7.0),
            ),
        )
            .scrollAndTap("Off")
            .assertPlays("Off")
            .tap("Adjust the sound")
            .scrollAndTap("Advanced settings")
            .scrollAndTap("More detail")
            .scrollAndTap("Listen")
            .scrollAndAssertShows("Your music plays noticeably quieter than before. Turn the volume up if you like.")
    }

    /** Continues the open [result] of a measurement. */
    private fun openResult(result: CorrectionResult = CorrectionResult()): RoomCorrectionPage {
        serviceClient.openRoomCorrectionSession = RoomCorrectionSession(
            "session",
            player.playerId,
            state = RoomCorrectionState.RESULT,
            result = result,
        )
        return expandPlayer().openRoomCorrection().tap("Continue")
    }

    private fun expandPlayer(): ExpandedPlayerPage =
        launchLoggedInApp(composeTestRule, serviceClient)
            .expandPlayer(player.displayName, playing = false, item = null)
}
