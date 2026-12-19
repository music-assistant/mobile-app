package io.music_assistant.client.data.model.server

import io.music_assistant.client.data.factory.PlayerFactory
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.PlayerType
import io.music_assistant.client.utils.myJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Guards the tolerance contract of [ServerPlayer] deserialization and the
 * client-side enum mapping done by [PlayerFactory]. The server evolves
 * independently of the client, so:
 *
 *  - Only `player_id` is required; every other field has a default so a
 *    missing wire field does not throw `MissingFieldException`.
 *  - `type` is decoded as a raw string (no `@Serializable` enum on the wire),
 *    so an unknown server-side value can't break decoding.
 *  - [PlayerFactory.create] maps `type` through [PlayerType.fromServer],
 *    falling back to [PlayerType.PLAYER] for unknown/missing values so a new
 *    server type still renders as something instead of being misclassified
 *    as a group.
 *  - `state` is still a `@Serializable` enum and relies on
 *    `coerceInputValues = true` in [myJson] for unknown variants.
 */
class ServerPlayerSerializationTest {
    @Test
    fun mapsStepVolumeFeatureWithoutEnablingAbsoluteSlider() {
        val server = ServerPlayer(playerId = "step-only", available = true).copy(
            supportedFeatures = listOf(PlayerFeature.VOLUME_STEP),
        )

        val player = playerFactory.create(server)

        assertTrue(player.canStepVolume)
        assertEquals(false, player.canSetVolume)
        assertEquals(false, player.isVolumeSliderAccessible)
        assertTrue(player.isVolumeStepAccessible)
    }

    private val playerFactory = PlayerFactory(StubServiceClient())

    @Test
    fun deserializesWithOnlyPlayerIdPresent() {
        val json = """{"player_id": "pl1"}"""

        val player = myJson.decodeFromString<ServerPlayer>(json)

        assertEquals("pl1", player.playerId)
        assertEquals("", player.provider)
        assertNull(player.type)
        assertEquals(false, player.available)
        assertNull(player.needsSetup)
        assertTrue(player.supportedFeatures.isEmpty())
        assertEquals(true, player.enabled)
        assertEquals("", player.displayName)
        assertEquals("", player.volumeControl)
    }

    @Test
    fun deserializesUnknownPlayerTypeAsRawString() {
        val json = """{
            "player_id": "pl1",
            "type": "surround_group",
            "display_name": "Living Room"
        }"""

        val server = myJson.decodeFromString<ServerPlayer>(json)

        assertEquals("surround_group", server.type)
        assertEquals("Living Room", server.displayName)
        // Factory must reject the unknown variant and fall back to PLAYER.
        assertEquals(PlayerType.PLAYER, playerFactory.create(server).type)
    }

    @Test
    fun deserializesUnknownPlayerStateAsNull() {
        val json = """{
            "player_id": "pl1",
            "state": "buffering"
        }"""

        val player = myJson.decodeFromString<ServerPlayer>(json)

        assertNull(player.state, "Unknown PlayerState must coerce to null, not throw")
    }

    @Test
    fun toPlayerMapsKnownGroupType() {
        val server = myJson.decodeFromString<ServerPlayer>(
            """{"player_id": "pl1", "type": "group"}""",
        )

        val player = playerFactory.create(server)

        assertEquals(PlayerType.GROUP, player.type)
        assertTrue(player.isGroup)
    }

    @Test
    fun toPlayerMapsMissingTypeToPlainPlayer() {
        val server = myJson.decodeFromString<ServerPlayer>("""{"player_id": "pl1"}""")

        val player = playerFactory.create(server)

        assertEquals(PlayerType.PLAYER, player.type)
        assertEquals(false, player.isGroup)
    }

    @Test
    fun toPlayerMapsTheTypesThatDoNotPlayAudio() {
        listOf("light", "display", "visualizer", "controller", "source").forEach { type ->
            val server = myJson.decodeFromString<ServerPlayer>("""{"player_id": "pl1", "type": "$type"}""")

            val player = playerFactory.create(server)

            assertEquals(type, player.type.serverValue)
            assertFalse(player.playsAudio, type)
        }
    }

    @Test
    fun toPlayerMapsAnUnknownTypeToAPlayerThatPlaysAudio() {
        val server = myJson.decodeFromString<ServerPlayer>("""{"player_id": "pl1", "type": "multi_channel"}""")

        val player = playerFactory.create(server)

        assertEquals(PlayerType.PLAYER, player.type)
        assertTrue(player.playsAudio)
    }

    @Test
    fun deserializesInsideListEvenWhenOneElementHasUnknownEnum() {
        // RPCs returning List<ServerPlayer> must not lose the entire list when
        // one entry has a `type` the client doesn't know about — the raw
        // string carries through and the factory handles the fallback per item.
        val json = """[
            {"player_id": "good", "type": "player"},
            {"player_id": "weird", "type": "unknown_future_type"}
        ]"""

        val servers = myJson.decodeFromString<List<ServerPlayer>>(json)

        assertEquals(2, servers.size)
        assertEquals(PlayerType.PLAYER, playerFactory.create(servers[0]).type)
        assertEquals(PlayerType.PLAYER, playerFactory.create(servers[1]).type)
    }

    @Test
    fun carriesSleepTimerExpiryThroughToTheClientPlayer() {
        val json = """{
            "player_id": "pl1",
            "sleep_timer_expires_at": 1782000000.5
        }"""

        val server = myJson.decodeFromString<ServerPlayer>(json)

        assertEquals(1782000000.5, server.sleepTimerExpiresAt)
        assertEquals(1782000000.5, playerFactory.create(server).sleepTimerExpiresAt)
    }

    @Test
    fun carriesSleepTimerModeThroughToTheClientPlayer() {
        val json = """{"player_id": "pl1", "sleep_timer_mode": "end_of_chapter"}"""

        val server = myJson.decodeFromString<ServerPlayer>(json)

        assertEquals(SleepTimerMode.END_OF_CHAPTER, server.sleepTimerMode)
        assertEquals(SleepTimerMode.END_OF_CHAPTER, playerFactory.create(server).sleepTimerMode)
    }

    @Test
    fun unknownSleepTimerModeDecodesAsNull() {
        val json = """{"player_id": "pl1", "sleep_timer_mode": "end_of_queue"}"""

        assertNull(myJson.decodeFromString<ServerPlayer>(json).sleepTimerMode)
    }

    @Test
    fun absentSleepTimerMeansNoTimer() {
        // Pre-35 servers omit the field entirely; that must read as "no timer",
        // not as a decoding failure.
        val server = myJson.decodeFromString<ServerPlayer>("""{"player_id": "pl1"}""")

        assertNull(server.sleepTimerExpiresAt)
        assertNull(playerFactory.create(server).sleepTimerExpiresAt)
        assertNull(playerFactory.create(server).sleepTimerMode)
    }

    @Test
    fun mapsAudioSourceMediaAndItsSourceId() {
        // A live external source (Spotify Connect) reports `media_type: audio_source`,
        // `source_id` = the owning player and no `queue_item_id`.
        val json = """{
            "player_id": "pl1",
            "current_media": {
                "uri": "spotify_connect://pl1",
                "media_type": "audio_source",
                "title": "Song",
                "source_id": "pl1"
            }
        }"""

        val media = playerFactory.create(myJson.decodeFromString<ServerPlayer>(json)).currentMedia

        assertEquals(MediaType.AUDIO_SOURCE, media?.mediaType)
        assertEquals("pl1", media?.queueId)
        assertNull(media?.queueItemId)
    }

    @Test
    fun toleratesUnknownTopLevelFields() {
        val json = """{
            "player_id": "pl1",
            "brand_new_field_server_added_last_week": { "nested": true }
        }"""

        val player = myJson.decodeFromString<ServerPlayer>(json)

        assertEquals("pl1", player.playerId)
    }
}
