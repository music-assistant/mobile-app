package io.music_assistant.client.data

import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.server.GrantedScopes
import io.music_assistant.client.data.model.server.SERVER_2_11_SCHEMA
import io.music_assistant.client.data.model.server.Scope
import io.music_assistant.client.data.model.server.StubServiceClient
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TapSettingsTest {
    @Test
    fun `a server before 2_11 gets the defaults without a request`() = runTest {
        val client = SettingsClient(mapOf("default_click_action_track" to "browse"))

        assertEquals(TapSettings.DEFAULT, client.fetchTapSettings(CORE_READ, SERVER_2_11_SCHEMA - 1))
        assertEquals(TapSettings.DEFAULT, client.fetchTapSettings(CORE_READ, schemaVersion = null))
        assertTrue(client.requests.isEmpty())
    }

    @Test
    fun `a user without config core read gets the defaults without a request`() = runTest {
        val client = SettingsClient(mapOf("default_click_action_track" to "browse"))

        assertEquals(TapSettings.DEFAULT, client.fetchTapSettings(GrantedScopes.NONE, SERVER_2_11_SCHEMA))
        assertTrue(client.requests.isEmpty())
    }

    @Test
    fun `each setting is read from the queue settings with its 2_11 default`() = runTest {
        val client = SettingsClient()

        assertEquals(TapSettings.DEFAULT, client.fetchTapSettings(CORE_READ, SERVER_2_11_SCHEMA))
        assertEquals(
            mapOf(
                "default_click_action_artist" to "browse",
                "default_click_action_album" to "browse",
                "default_click_action_playlist" to "browse",
                "default_click_action_genre" to "browse",
                "default_click_action_track" to "play",
                "default_click_action_radio" to "play",
                "default_click_action_podcast_episode" to "play",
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
    fun `the server values decide what a tap plays`() = runTest {
        val client = SettingsClient(
            mapOf(
                "default_click_action_track" to "browse",
                "default_click_action_album" to "play",
                "default_play_action_album_track" to "play_track",
            ),
        )

        assertEquals(
            TapSettings(
                playOnTap = setOf(MediaType.ALBUM, MediaType.RADIO, MediaType.PODCAST_EPISODE),
                albumTrackPlaysFromHere = false,
                playlistTrackPlaysFromHere = true,
            ),
            client.fetchTapSettings(CORE_READ, SERVER_2_11_SCHEMA),
        )
    }

    @Test
    fun `a setting that fails keeps its default and the others follow the server`() = runTest {
        val client = SettingsClient(
            values = mapOf(
                "default_click_action_album" to "play",
                "default_play_action_playlist_track" to "play_track",
            ),
            refused = setOf("default_click_action_track"),
            failed = setOf("default_click_action_radio"),
        )

        assertEquals(
            TapSettings(
                playOnTap = setOf(MediaType.ALBUM, MediaType.TRACK, MediaType.RADIO, MediaType.PODCAST_EPISODE),
                albumTrackPlaysFromHere = true,
                playlistTrackPlaysFromHere = false,
            ),
            // The admin wildcard grants the scope too.
            client.fetchTapSettings(GrantedScopes(setOf(Scope.ALL)), SERVER_2_11_SCHEMA),
        )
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

        fun Request.arg(name: String): String = args!!.getValue(name).jsonPrimitive.content
    }
}
