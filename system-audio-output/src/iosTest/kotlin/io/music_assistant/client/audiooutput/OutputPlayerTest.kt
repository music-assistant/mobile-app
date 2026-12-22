package io.music_assistant.client.audiooutput

import io.music_assistant.client.data.model.server.ServerPlayer
import io.music_assistant.client.utils.myJson
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals

class OutputPlayerTest {
    private fun offered(vararg players: String, ownPlayerId: String? = null): List<OutputPlayer> {
        val answer: JsonElement = myJson.parseToJsonElement(players.joinToString(prefix = "[", postfix = "]"))
        return outputPlayers(answer.decodeEach<ServerPlayer>(), ownPlayerId)
    }

    private fun player(id: String, extra: String, type: String = "player") =
        """{"player_id":"$id","display_name":"$id","available":true,"type":"$type"$extra}"""

    @Test
    fun onlyPlayersThatPlayOverSendspinAndGroupsAreOffered() {
        val players = offered(
            player("native", ""","provider":"sendspin--1""""),
            player("cast", ""","provider":"chromecast","output_protocols":[{"protocol_domain":"sendspin"}]"""),
            player("airplay", ""","provider":"airplay","output_protocols":[{"protocol_domain":"airplay"}]"""),
            player(
                "offline",
                ""","provider":"x","output_protocols":[{"protocol_domain":"sendspin","available":false}]""",
            ),
            player("group", ""","provider":"sync_group"""", type = "group"),
        )
        assertEquals(listOf("cast", "group", "native"), players.map { it.id })
        assertEquals(listOf(false, true, false), players.map { it.isGroup })
    }

    @Test
    fun hiddenDisabledAndUnavailablePlayersAreNotOffered() {
        val players = offered(
            player("hidden", ""","provider":"sendspin","hide_in_ui":true"""),
            player("disabled", ""","provider":"sendspin","enabled":false"""),
            """{"player_id":"gone","available":false,"type":"player","provider":"sendspin"}""",
        )
        assertEquals(emptyList(), players)
    }

    @Test
    fun thePlayerOfThisPhoneAndItsGroupsAreNotOffered() {
        val players = offered(
            player("phone", ""","provider":"sendspin""""),
            player("with-phone", ""","provider":"sync_group","group_members":["phone","a"]""", type = "group"),
            player("a", ""","provider":"sendspin","group_members":["a","b"]"""),
            ownPlayerId = "phone",
        )
        assertEquals(listOf("a"), players.map { it.id })
    }

    @Test
    fun aPlayerWithoutVolumeControlGivesNoVolume() {
        val players = offered(
            player("a", ""","provider":"sendspin","volume_control":"none","volume_level":40"""),
            player("b", ""","provider":"sendspin","volume_control":"native","volume_level":40,"volume_muted":true"""),
        )
        assertEquals(listOf(null, 40), players.map { it.volume })
        assertEquals(listOf(null, true), players.map { it.muted })
    }

    @Test
    fun aPlayerOfAnUnknownShapeDoesNotHideTheOthers() =
        assertEquals(
            listOf("a"),
            offered("""{"name":"no id"}""", player("a", ""","provider":"sendspin"""")).map { it.id },
        )
}
