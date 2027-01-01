package io.music_assistant.client.feature

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.server.ConfigActionResult
import io.music_assistant.client.data.model.server.ProviderMenuAction
import io.music_assistant.client.data.model.server.SERVER_2_11_SCHEMA
import io.music_assistant.client.data.model.server.Scope
import io.music_assistant.client.data.model.server.ServerProviderInstance
import io.music_assistant.client.data.model.server.ServerProviderManifest
import io.music_assistant.client.support.FakeServiceClient
import io.music_assistant.client.support.Qualifiers
import io.music_assistant.client.support.ServerMediaItemFixtures
import io.music_assistant.client.support.ServerPlayerFixtures
import io.music_assistant.client.support.get
import io.music_assistant.client.support.launchLoggedInApp
import io.music_assistant.client.support.pages.assertMediaDisplayed
import io.music_assistant.client.support.pages.clickItemOption
import io.music_assistant.client.support.pages.clickOnMedia
import io.music_assistant.client.support.pages.clickPlaylists
import io.music_assistant.client.support.pages.clickRadio
import io.music_assistant.client.support.pages.longClickItem
import io.music_assistant.client.support.rules.createTestRuleChain
import kotlinx.serialization.json.JsonPrimitive
import musicassistantclient.composeapp.generated.resources.Res
import musicassistantclient.composeapp.generated.resources.action_select_multiple
import musicassistantclient.composeapp.generated.resources.selection_actions
import musicassistantclient.composeapp.generated.resources.selection_select_all
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.java.KoinJavaComponent.inject
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Qualifiers.MEDIUM_PHONE)
class ProviderMenuActionsTest {
    @get:Rule
    val testRuleChain = createTestRuleChain()

    @get:Rule
    val composeTestRule = createComposeRule()

    private val serviceClient: FakeServiceClient by inject(ServiceClient::class.java)

    /** The provider instance the server media item fixtures are mapped to. */
    private fun addFixtureProvider() {
        serviceClient.addProvider(
            ServerProviderInstance("test-instance", "Test Provider", "test-domain", "music"),
        )
    }

    private fun enableDemoPlugin(requiresPlayer: Boolean = false) {
        serviceClient.schemaVersion = SERVER_2_11_SCHEMA
        addFixtureProvider()
        serviceClient.addProvider(
            ServerProviderInstance("demo", "Demo Plugin Provider", "_demo_plugin_provider", "plugin"),
        )
        serviceClient.addProviderManifest(
            ServerProviderManifest(
                domain = "_demo_plugin_provider",
                name = "Demo Plugin Provider",
                menuActions = listOf(
                    ProviderMenuAction(
                        id = "show_item",
                        label = "Ask the demo plugin about this",
                        mediaTypes = listOf("track", "album", "artist", "playlist"),
                        scope = Scope.LIBRARY_READ,
                        icon = "mdi-information-outline",
                        requiresPlayer = requiresPlayer,
                    ),
                ),
            ),
        )
    }

    @Test
    fun `long-press menu offers the provider submenu and runs its action`() {
        val track = ServerMediaItemFixtures.track()
        serviceClient.addItems(track)
        enableDemoPlugin()
        serviceClient.providerMenuActionResult = ConfigActionResult(message = "Demo says hello")

        val home = launchLoggedInApp(composeTestRule, serviceClient)
        home.clickItemOption(track, "Demo Plugin Provider")
        composeTestRule.onNodeWithText("Ask the demo plugin about this")
            .assertIsDisplayed()
            .performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithText("Demo says hello")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Demo says hello").assertIsDisplayed()
        composeTestRule.runOnIdle {
            val request = serviceClient.providerMenuActionRequests.single()
            assertEquals(APICommands.PROVIDERS_INVOKE_MENU_ACTION, request.command)
            assertEquals(JsonPrimitive("demo"), request.args?.get("instance_id"))
            assertEquals(JsonPrimitive("show_item"), request.args?.get("action_id"))
            assertEquals(JsonPrimitive(track.uri), request.args?.get("uri"))
            assertNull(request.args?.get("player_id"))
        }
    }

    @Test
    fun `an action requiring a player is disabled without one`() {
        val track = ServerMediaItemFixtures.track()
        serviceClient.addItems(track)
        enableDemoPlugin(requiresPlayer = true)

        val home = launchLoggedInApp(composeTestRule, serviceClient)
        home.clickItemOption(track, "Demo Plugin Provider")
        composeTestRule.onNodeWithText("Ask the demo plugin about this")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .performClick()

        composeTestRule.runOnIdle {
            assertTrue(serviceClient.providerMenuActionRequests.isEmpty())
        }
    }

    @Test
    fun `an action requiring a player passes the selected player`() {
        val track = ServerMediaItemFixtures.track()
        serviceClient.addItems(track)
        enableDemoPlugin(requiresPlayer = true)
        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        val home = launchLoggedInApp(composeTestRule, serviceClient)
        home.clickItemOption(track, "Demo Plugin Provider")
        composeTestRule.onNodeWithText("Ask the demo plugin about this")
            .assertIsDisplayed()
            .performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            serviceClient.providerMenuActionRequests.isNotEmpty()
        }
        composeTestRule.runOnIdle {
            val request = serviceClient.providerMenuActionRequests.single()
            assertEquals(JsonPrimitive(player.playerId), request.args?.get("player_id"))
        }
    }

    @Test
    fun `a failed action shows an error message`() {
        val track = ServerMediaItemFixtures.track()
        serviceClient.addItems(track)
        enableDemoPlugin()
        serviceClient.failProviderMenuAction = true

        val home = launchLoggedInApp(composeTestRule, serviceClient)
        home.clickItemOption(track, "Demo Plugin Provider")
        composeTestRule.onNodeWithText("Ask the demo plugin about this").performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithText("Could not run the action")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Could not run the action").assertIsDisplayed()
    }

    @Test
    fun `older servers show no provider submenu`() {
        val track = ServerMediaItemFixtures.track()
        serviceClient.addItems(track)
        enableDemoPlugin()
        serviceClient.schemaVersion = 63

        val home = launchLoggedInApp(composeTestRule, serviceClient)
        home.longClickItem(track)

        composeTestRule.onNodeWithText("Demo Plugin Provider").assertDoesNotExist()
        composeTestRule.runOnIdle {
            assertTrue(serviceClient.providerMenuActionRequests.isEmpty())
        }
    }

    @Test
    fun `the demo action is offered for albums, artists and playlists`() {
        val album = ServerMediaItemFixtures.album()
        val artist = ServerMediaItemFixtures.artist()
        val playlist = ServerMediaItemFixtures.playlist()
        serviceClient.addItems(album, artist, playlist)
        serviceClient.addToLibrary(playlist)
        enableDemoPlugin()

        val home = launchLoggedInApp(composeTestRule, serviceClient)
        home.assertMediaDisplayed(album)
        home.clickItemOption(album, "Demo Plugin Provider")
        composeTestRule.onNodeWithText("Ask the demo plugin about this")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            serviceClient.providerMenuActionRequests.size == 1
        }

        home.assertMediaDisplayed(artist)
        home.clickItemOption(artist, "Demo Plugin Provider")
        composeTestRule.onNodeWithText("Ask the demo plugin about this")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            serviceClient.providerMenuActionRequests.size == 2
        }

        home.clickPlaylists()
            .clickItemOption(playlist, "Demo Plugin Provider")
        composeTestRule.onNodeWithText("Ask the demo plugin about this")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            serviceClient.providerMenuActionRequests.size == 3
        }
        composeTestRule.runOnIdle {
            assertEquals(
                listOf(JsonPrimitive(album.uri), JsonPrimitive(artist.uri), JsonPrimitive(playlist.uri)),
                serviceClient.providerMenuActionRequests.map { it.args?.get("uri") },
            )
        }
    }

    @Test
    fun `a BBC Sounds radio station shows and runs its listen-from-start action`() {
        val radio = ServerMediaItemFixtures.radio().copy(uri = "library://radio/bbc1")
        serviceClient.addItems(radio)
        serviceClient.addToLibrary(radio)
        serviceClient.schemaVersion = SERVER_2_11_SCHEMA
        addFixtureProvider()
        serviceClient.addProvider(
            ServerProviderInstance("bbc--1", "BBC Sounds", "bbc_sounds", "music"),
        )
        serviceClient.addProviderManifest(
            ServerProviderManifest(
                domain = "bbc_sounds",
                name = "BBC Sounds",
                menuActions = listOf(
                    ProviderMenuAction(
                        id = "listen_from_start",
                        label = "Listen from start",
                        mediaTypes = listOf("radio"),
                        scope = Scope.QUEUES_CONTROL,
                        icon = "mdi-restart",
                        requiresPlayer = true,
                    ),
                ),
            ),
        )
        val player = ServerPlayerFixtures.player()
        serviceClient.addPlayers(player)

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickRadio()
            .clickItemOption(radio, "BBC Sounds")
        composeTestRule.onNodeWithText("Listen from start")
            .assertIsDisplayed()
            .performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            serviceClient.providerMenuActionRequests.isNotEmpty()
        }
        composeTestRule.runOnIdle {
            val request = serviceClient.providerMenuActionRequests.single()
            assertEquals(APICommands.PROVIDERS_INVOKE_MENU_ACTION, request.command)
            assertEquals(JsonPrimitive("bbc--1"), request.args?.get("instance_id"))
            assertEquals(JsonPrimitive("listen_from_start"), request.args?.get("action_id"))
            assertEquals(JsonPrimitive(radio.uri), request.args?.get("uri"))
            assertEquals(JsonPrimitive(player.playerId), request.args?.get("player_id"))
        }
    }

    @Test
    fun `mismatched media types and missing scopes show no provider submenu`() {
        val track = ServerMediaItemFixtures.track()
        serviceClient.addItems(track)
        serviceClient.schemaVersion = SERVER_2_11_SCHEMA
        addFixtureProvider()
        serviceClient.addProvider(
            ServerProviderInstance("demo", "Demo Plugin Provider", "_demo_plugin_provider", "plugin"),
        )
        serviceClient.addProviderManifest(
            ServerProviderManifest(
                domain = "_demo_plugin_provider",
                name = "Demo Plugin Provider",
                menuActions = listOf(
                    ProviderMenuAction(
                        id = "radio_only",
                        label = "Radio only",
                        mediaTypes = listOf("radio"),
                        scope = Scope.LIBRARY_READ,
                    ),
                    ProviderMenuAction(
                        id = "no_scope",
                        label = "No scope",
                        mediaTypes = listOf("track"),
                        scope = Scope.CONFIG_PROVIDERS_READ,
                    ),
                ),
            ),
        )

        launchLoggedInApp(composeTestRule, serviceClient).longClickItem(track)

        composeTestRule.onNodeWithText("Demo Plugin Provider").assertDoesNotExist()
    }

    @Test
    fun `an outcome opens its web address once and shows its message`() {
        val track = ServerMediaItemFixtures.track()
        serviceClient.addItems(track)
        enableDemoPlugin()
        serviceClient.providerMenuActionResult = ConfigActionResult(
            message = "Opened the page",
            openUrl = "https://example.com/item",
        )
        val opened = mutableListOf<String>()
        val handler = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }

        val home = launchLoggedInApp(
            composeTestRule,
            serviceClient,
            wrapContent = { content ->
                CompositionLocalProvider(LocalUriHandler provides handler) { content() }
            },
        )
        home.clickItemOption(track, "Demo Plugin Provider")
        composeTestRule.onNodeWithText("Ask the demo plugin about this").performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithText("Opened the page")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Opened the page").assertIsDisplayed()
        composeTestRule.runOnIdle {
            assertEquals(listOf("https://example.com/item"), opened)
        }
    }

    @Test
    fun `an outcome without a message shows the generic success message`() {
        val track = ServerMediaItemFixtures.track()
        serviceClient.addItems(track)
        enableDemoPlugin()
        serviceClient.providerMenuActionResult = ConfigActionResult()

        val home = launchLoggedInApp(composeTestRule, serviceClient)
        home.clickItemOption(track, "Demo Plugin Provider")
        composeTestRule.onNodeWithText("Ask the demo plugin about this").performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithText("Action completed")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Action completed").assertIsDisplayed()
    }

    @Test
    fun `a selection of several items shows no provider submenu`() {
        val album = ServerMediaItemFixtures.album()
        val track1 = ServerMediaItemFixtures.track(album = album)
        val track2 = ServerMediaItemFixtures.track(album = album)
        serviceClient.addItems(album, track1, track2)
        enableDemoPlugin()

        launchLoggedInApp(composeTestRule, serviceClient)
            .clickOnMedia(album)
            .longClickItem(track1)
        composeTestRule.onNodeWithText(Res.string.action_select_multiple.get()).performClick()
        composeTestRule.onNodeWithContentDescription(Res.string.selection_select_all.get()).performClick()
        composeTestRule.onNodeWithText("2 selected").assertExists()
        composeTestRule.onNodeWithContentDescription(Res.string.selection_actions.get()).performClick()

        composeTestRule.onNodeWithText("Play now").assertIsDisplayed()
        composeTestRule.onNodeWithText("Demo Plugin Provider").assertDoesNotExist()
    }
}
