package io.music_assistant.client.data

import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.server.GrantedScopes
import io.music_assistant.client.data.model.server.Scope
import io.music_assistant.client.data.model.server.StubServiceClient
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TapSettingsTest {
    @Test
    fun `a user without config core read gets the default play actions without a request`() = runTest {
        val client = SettingsClient(mapOf("default_play_action_album_track" to "play_track"))

        assertEquals(PlayActions(), client.fetchPlayActions(GrantedScopes(setOf(Scope.QUEUES_CONTROL))))
        assertTrue(client.requests.isEmpty())
    }

    @Test
    fun `each play action is read from the queue settings with its default`() = runTest {
        val client = SettingsClient()

        assertEquals(PlayActions(), client.fetchPlayActions(CORE_READ))
        assertEquals(
            mapOf(
                "default_play_action_album_track" to "play_from_here",
                "default_play_action_playlist_track" to "play_from_here",
            ),
            client.requests.associate { it.arg("key") to it.arg("default") },
        )
        client.requests.forEach {
            assertEquals(APICommands.CONFIG_CORE_GET_VALUE, it.command)
            assertEquals("player_queues", it.arg("domain"))
        }
    }

    @Test
    fun `the server values decide how a tapped track plays`() = runTest {
        val client = SettingsClient(mapOf("default_play_action_album_track" to "play_track"))

        assertEquals(
            PlayActions(albumTrackPlaysFromHere = false, playlistTrackPlaysFromHere = true),
            client.fetchPlayActions(CORE_READ),
        )
    }

    @Test
    fun `a play action that fails keeps its default and the other follows the server`() = runTest {
        val refused = SettingsClient(
            values = mapOf("default_play_action_playlist_track" to "play_track"),
            refused = setOf("default_play_action_album_track"),
        )
        val failed = SettingsClient(
            values = mapOf("default_play_action_album_track" to "play_track"),
            failed = setOf("default_play_action_playlist_track"),
        )

        assertEquals(
            PlayActions(albumTrackPlaysFromHere = true, playlistTrackPlaysFromHere = false),
            // The admin wildcard grants the scope too.
            refused.fetchPlayActions(GrantedScopes(setOf(Scope.ALL))),
        )
        assertEquals(
            PlayActions(albumTrackPlaysFromHere = false, playlistTrackPlaysFromHere = true),
            failed.fetchPlayActions(CORE_READ),
        )
    }

    @Test
    fun `a tap plays the types that the user chose to play`() {
        val clickActions = DEFAULT_CLICK_ACTIONS + mapOf(
            ClickActionPreference.ALBUM to ClickAction.PLAY,
            ClickActionPreference.TRACK to ClickAction.BROWSE,
        )
        val playActions = PlayActions(albumTrackPlaysFromHere = false)

        assertEquals(
            TapSettings(
                playOnTap = setOf(MediaType.ALBUM, MediaType.RADIO, MediaType.PODCAST_EPISODE),
                playActions = playActions,
            ),
            TapSettings.of(clickActions, QUEUES_CONTROL, playActions),
        )
    }

    @Test
    fun `a user who may not control queues opens every item`() {
        val everythingPlays = ClickActionPreference.entries.associateWith { ClickAction.PLAY }

        val settings = TapSettings.of(everythingPlays, GrantedScopes(setOf(Scope.LIBRARY_READ)), PlayActions())

        assertEquals(emptySet(), settings.playOnTap)
        ClickActionPreference.entries.forEach { assertEquals(false, settings.playsOnTap(it.mediaType)) }
        // The admin wildcard grants the scope.
        val admin = TapSettings.of(everythingPlays, GrantedScopes(setOf(Scope.ALL)), PlayActions())
        assertTrue(admin.playOnTap.isNotEmpty())
    }

    @Test
    fun `by default a tap plays a track and a radio station and a podcast episode`() {
        assertEquals(TapSettings.of(DEFAULT_CLICK_ACTIONS, QUEUES_CONTROL, PlayActions()), TapSettings.DEFAULT)
        assertEquals(
            setOf(MediaType.TRACK, MediaType.RADIO, MediaType.PODCAST_EPISODE),
            TapSettings.DEFAULT.playOnTap,
        )
        assertEquals(false, TapSettings.DEFAULT.playsOnTap(MediaType.ALBUM))
        assertNull(TapSettings.DEFAULT.playsOnTap(MediaType.PODCAST))
    }

    /**
     * Answers `config/core/get_value` like the server: the stored value, else the passed default.
     * A key in [refused] gets an error answer, a key in [failed] a transport failure.
     */
    private class SettingsClient(
        private val values: Map<String, String> = emptyMap(),
        private val refused: Set<String> = emptySet(),
        private val failed: Set<String> = emptySet(),
    ) : StubServiceClient() {
        val requests = mutableListOf<Request>()

        override suspend fun sendRequest(request: Request): Result<Answer> {
            requests += request
            val key = request.arg("key")
            if (key in failed) return Result.failure(IllegalStateException("Not connected"))
            return Result.success(
                Answer(
                    buildJsonObject {
                        put("message_id", JsonPrimitive(request.messageId))
                        if (key in refused) {
                            put("error_code", JsonPrimitive(999))
                        } else {
                            put("result", JsonPrimitive(values[key] ?: request.arg("default")))
                        }
                    },
                ),
            )
        }
    }

    private companion object {
        val CORE_READ = GrantedScopes(setOf(Scope.CONFIG_CORE_READ))
        val QUEUES_CONTROL = GrantedScopes(setOf(Scope.QUEUES_CONTROL))
        val DEFAULT_CLICK_ACTIONS = ClickActionPreference.entries.associateWith { it.default }

        fun Request.arg(name: String): String = args!!.getValue(name).jsonPrimitive.content
    }
}
