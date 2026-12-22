package io.music_assistant.client.audiooutput

import io.music_assistant.client.data.model.server.ServerPlayer
import kotlinx.serialization.Serializable

/** One player in the AirPlay menu. */
@Serializable
data class OutputPlayer(
    val id: String,
    val name: String,
    /** 0 to 100. Null if the player has no volume control. */
    val volume: Int? = null,
    /** Null if the player has no mute control. */
    val muted: Boolean? = null,
    /** The icon id that the server gives, for example "speaker" or "tv". */
    val icon: String? = null,
    val isGroup: Boolean = false,
)

private const val GROUP_TYPE = "group"
private const val SENDSPIN_DOMAIN = "sendspin"
private const val NO_CONTROL = "none"
private val PLAYER_TYPES = setOf("player", "multi_channel", "stereo_pair")

/**
 * The players that can play the system audio in time with the picture: the ones that play over
 * Sendspin, and the groups. Another protocol has a delay of its own, which iOS cannot know.
 *
 * [ownPlayerId] is the player of this phone. It must not play the audio of the phone, which has its
 * own sound in it.
 */
internal fun outputPlayers(players: List<ServerPlayer>, ownPlayerId: String?): List<OutputPlayer> = players
    .filter { it.playerId != ownPlayerId && ownPlayerId !in it.groupMembers.orEmpty() }
    .filter { it.available && it.enabled && it.hideInUi != true && (it.type == GROUP_TYPE || it.playsSendspin()) }
    .map {
        OutputPlayer(
            id = it.playerId,
            name = it.displayName,
            volume = it.volumeLevel?.toInt()?.takeIf { _ -> it.volumeControl != NO_CONTROL },
            muted = it.volumeMuted?.takeIf { _ -> it.muteControl != NO_CONTROL },
            icon = it.icon,
            isGroup = it.type == GROUP_TYPE,
        )
    }
    .sortedBy { it.name.lowercase() }

private fun ServerPlayer.playsSendspin(): Boolean = type in PLAYER_TYPES &&
    (provider.startsWith(SENDSPIN_DOMAIN) || outputProtocols.any { it.domain == SENDSPIN_DOMAIN && it.available })
