package io.music_assistant.client.api

import io.music_assistant.client.api.Request.Library.recommendations
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.QueueOption
import io.music_assistant.client.data.model.client.RepeatMode
import io.music_assistant.client.data.model.client.SortOption
import io.music_assistant.client.data.model.server.DspConfig
import io.music_assistant.client.data.model.server.ListSort
import io.music_assistant.client.data.model.server.PlaylistMatchPolicy
import io.music_assistant.client.data.model.server.ServerMediaItem
import io.music_assistant.client.data.model.server.SleepTimerMode
import io.music_assistant.client.data.model.server.SortWire
import io.music_assistant.client.data.model.server.roomcorrection.Sound
import io.music_assistant.client.utils.myJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Shared `library_items` list filters that apply to every media type: music
 * provider `instance_id`s and genre library ids. Each is emitted only when
 * non-empty; the server accepts a JSON array for both.
 */
private fun JsonObjectBuilder.putListFilters(
    providers: List<String>?,
    genres: List<Int>?,
) {
    providers?.takeIf { it.isNotEmpty() }
        ?.let { put("provider", JsonArray(it.map { p -> JsonPrimitive(p) })) }
    genres?.takeIf { it.isNotEmpty() }
        ?.let { put("genre", JsonArray(it.map { g -> JsonPrimitive(g) })) }
}

private fun JsonObjectBuilder.putSort(sort: ListSort?) {
    when (sort?.wire) {
        SortWire.ORDER_BY -> put("order_by", JsonPrimitive(sort.option.toServerString()))
        SortWire.SORT_FIELD -> putSortField(sort.option)
        null -> Unit
    }
}

private fun JsonObjectBuilder.putSortField(option: SortOption) {
    put("sort_field", JsonPrimitive(option.field.serverKey))
    put("sort_direction", JsonPrimitive(if (option.descending) "desc" else "asc"))
}

@Serializable
data class Request @OptIn(ExperimentalUuidApi::class) constructor(
    @SerialName("command") val command: String,
    @SerialName("args") val args: JsonObject? = null,
    @SerialName("message_id") val messageId: String = Uuid.random().toString(),
    /** The screen that sends it shows a refusal itself, so the server's text skips the [ErrorMessageBus]. */
    @Transient val showsOwnError: Boolean = false,
) {
    data object Player {
        fun all() = Request(command = APICommands.PLAYERS_ALL)

        fun simpleCommand(
            playerId: String,
            command: String,
        ) = Request(
            command = APICommands.playersCmd(command),
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
            },
        )

        /** [source] is a source of the player, or the id of a queue to make the queue the source again. */
        fun selectSource(
            playerId: String,
            source: String,
        ) = Request(
            command = APICommands.playersCmd("select_source"),
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
                put("source", JsonPrimitive(source))
            },
        )

        fun setPower(
            playerId: String,
            powered: Boolean,
        ) = Request(
            command = APICommands.PLAYERS_CMD_POWER,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
                put("powered", JsonPrimitive(powered))
            },
        )

        fun setSleepTimer(
            playerId: String,
            seconds: Int,
        ) = Request(
            command = APICommands.PLAYERS_SLEEP_TIMER_SET,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
                put("seconds", JsonPrimitive(seconds))
            },
        )

        /** Stops [playerId] at the end of the item or chapter that its queue plays (schema 105). */
        fun setSleepTimer(
            playerId: String,
            mode: SleepTimerMode,
        ) = Request(
            command = APICommands.PLAYERS_SLEEP_TIMER_SET,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
                put("mode", myJson.encodeToJsonElement(SleepTimerMode.serializer(), mode))
            },
        )

        fun clearSleepTimer(
            playerId: String,
        ) = Request(
            command = APICommands.PLAYERS_SLEEP_TIMER_CLEAR,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
            },
        )

        fun seek(
            queueId: String,
            position: Long,
        ) = Request(
            command = APICommands.PLAYERS_CMD_SEEK,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(queueId))
                put("position", JsonPrimitive(position))
            },
        )

        fun setVolume(
            playerId: String,
            volumeLevel: Double,
        ) = Request(
            command = APICommands.PLAYERS_CMD_VOLUME_SET,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
                put("volume_level", JsonPrimitive(volumeLevel))
            },
        )

        fun setMute(
            playerId: String,
            muted: Boolean,
        ) = Request(
            command = APICommands.PLAYERS_CMD_VOLUME_MUTE,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
                put("muted", JsonPrimitive(muted))
            },
        )

        fun setGroupVolume(
            playerId: String,
            volumeLevel: Double,
        ) = Request(
            command = APICommands.PLAYERS_CMD_GROUP_VOLUME,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
                put("volume_level", JsonPrimitive(volumeLevel))
            },
        )

        fun setGroupMute(
            playerId: String,
            muted: Boolean,
        ) = Request(
            command = APICommands.PLAYERS_CMD_GROUP_VOLUME_MUTE,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
                put("muted", JsonPrimitive(muted))
            },
        )

        fun setGroupMembers(
            playerId: String,
            playersToAdd: List<String>?,
            playersToRemove: List<String>?,
        ) = Request(
            command = APICommands.PLAYERS_CMD_SET_MEMBERS,
            args = buildJsonObject {
                put("target_player", JsonPrimitive(playerId))
                playersToAdd?.let {
                    put(
                        "player_ids_to_add",
                        myJson.decodeFromString<JsonArray>(myJson.encodeToString(it)),
                    )
                }
                playersToRemove?.let {
                    put(
                        "player_ids_to_remove",
                        myJson.decodeFromString<JsonArray>(myJson.encodeToString(it)),
                    )
                }
            },
        )

        /**
         * Removes [playerId] from whatever group it is in. For an ad-hoc sync leader
         * the server transfers the queue to a surviving member and resumes there; the
         * client must not pick the new leader or call `player_queues/transfer` itself.
         */
        fun ungroup(playerId: String) = Request(
            command = APICommands.PLAYERS_CMD_UNGROUP,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
            },
        )

        /**
         * Resolves [playerId]'s current on-air stream title to a library item and
         * favourites it. Add-only: the queue's `favorite` flag belongs to the station,
         * not the song, so there is no matching "remove" call. Raises server-side when
         * the player has no stream title or the title can't be resolved to an item.
         */
        fun addCurrentlyPlayingToFavorites(playerId: String) = Request(
            command = APICommands.PLAYERS_ADD_CURRENTLY_PLAYING_TO_FAVORITES,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
            },
        )

        /**
         * Speaks [message] on [playerId] through the server's text-to-speech engine. A null
         * [preAnnounce] or [volumeLevel] is left out, so the player's own settings apply.
         */
        fun playAnnouncement(
            playerId: String,
            message: String,
            preAnnounce: Boolean?,
            volumeLevel: Int?,
        ) = Request(
            command = APICommands.PLAYERS_CMD_PLAY_ANNOUNCEMENT,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
                put("message", JsonPrimitive(message))
                preAnnounce?.let { put("pre_announce", JsonPrimitive(it)) }
                volumeLevel?.let { put("volume_level", JsonPrimitive(it)) }
            },
        )

        fun ttsEngines() = Request(command = APICommands.PLAYERS_TTS_ENGINES)

        /** The full config of [playerId], with every entry that the player offers right now. */
        fun config(playerId: String) = Request(
            command = APICommands.CONFIG_PLAYERS_GET,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
            },
        )

        /** Saves one config value of [playerId]. The server answers with the full config. */
        fun saveConfigValue(playerId: String, key: String, value: Int) = Request(
            command = APICommands.CONFIG_PLAYERS_SAVE,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
                put("values", buildJsonObject { put(key, JsonPrimitive(value)) })
            },
        )
    }

    data object Queue {
        fun all() = Request(command = APICommands.PLAYER_QUEUES_ALL)

        /**
         * The value of the queue setting [key], or [default] when the server has no such setting.
         * Needs `config.core.read`.
         */
        fun settingValue(key: String, default: String) = Request(
            command = APICommands.CONFIG_CORE_GET_VALUE,
            args = buildJsonObject {
                put("domain", JsonPrimitive("player_queues"))
                put("key", JsonPrimitive(key))
                put("default", JsonPrimitive(default))
            },
        )

        fun items(
            queueId: String,
            limit: Int = SERVER_PAGE_SIZE,
            offset: Int = 0,
        ) = Request(
            command = APICommands.PLAYER_QUEUES_ITEMS,
            args = buildJsonObject {
                put("queue_id", JsonPrimitive(queueId))
                put("limit", JsonPrimitive(limit))
                put("offset", JsonPrimitive(offset))
            },
        )

        fun moveItem(
            queueId: String,
            queueItemId: String,
            positionShift: Int,
        ) = Request(
            command = APICommands.PLAYER_QUEUES_MOVE_ITEM,
            args = buildJsonObject {
                put("queue_id", JsonPrimitive(queueId))
                put("queue_item_id", JsonPrimitive(queueItemId))
                put("pos_shift", JsonPrimitive(positionShift))
            },
        )

        /** Moves the item behind the user's own items, in front of the Autoplay items (every server 2.x). */
        fun moveItemEnd(
            queueId: String,
            queueItemId: String,
        ) = Request(
            command = APICommands.PLAYER_QUEUES_MOVE_ITEM_END,
            args = buildJsonObject {
                put("queue_id", JsonPrimitive(queueId))
                put("queue_item_id", JsonPrimitive(queueItemId))
            },
        )

        fun removeItem(
            queueId: String,
            queueItemId: String,
        ) = Request(
            command = APICommands.PLAYER_QUEUES_DELETE_ITEM,
            args = buildJsonObject {
                put("queue_id", JsonPrimitive(queueId))
                put("item_id_or_index", JsonPrimitive(queueItemId))
            },
        )

        fun clear(
            queueId: String,
        ) = Request(
            command = APICommands.PLAYER_QUEUES_CLEAR,
            args = buildJsonObject {
                put("queue_id", JsonPrimitive(queueId))
            },
        )

        fun playIndex(
            queueId: String,
            queueItemId: String,
        ) = Request(
            command = APICommands.PLAYER_QUEUES_PLAY_INDEX,
            args = buildJsonObject {
                put("queue_id", JsonPrimitive(queueId))
                put("index", JsonPrimitive(queueItemId))
            },
        )

        fun transfer(
            sourceId: String,
            targetId: String,
            autoplay: Boolean,
        ) = Request(
            command = APICommands.PLAYER_QUEUES_TRANSFER,
            args = buildJsonObject {
                put("source_queue_id", JsonPrimitive(sourceId))
                put("target_queue_id", JsonPrimitive(targetId))
                put("auto_play", JsonPrimitive(autoplay))
            },
        )

        fun setRepeatMode(
            queueId: String,
            repeatMode: RepeatMode,
        ) = Request(
            command = APICommands.PLAYER_QUEUES_REPEAT,
            args = buildJsonObject {
                put("queue_id", JsonPrimitive(queueId))
                put("repeat_mode", JsonPrimitive(repeatMode.serverValue))
            },
        )

        fun setShuffle(
            queueId: String,
            enabled: Boolean,
        ) = Request(
            command = APICommands.PLAYER_QUEUES_SHUFFLE,
            args = buildJsonObject {
                put("queue_id", JsonPrimitive(queueId))
                put("shuffle_enabled", JsonPrimitive(enabled))
            },
        )

        /**
         * Deliberately still the legacy command. `player_queues/dont_stop_the_music` is a
         * live server-side alias that delegates to `set_autoplay`, so it works on old AND
         * new servers, whereas `player_queues/autoplay` does not exist before 2.10. Do not
         * "modernize" this to match the read path — that would break older servers.
         */
        fun setDontStopTheMusic(
            queueId: String,
            enabled: Boolean,
        ) = Request(
            command = APICommands.PLAYER_QUEUES_DONT_STOP_THE_MUSIC,
            args = buildJsonObject {
                put("queue_id", JsonPrimitive(queueId))
                put("dont_stop_the_music_enabled", JsonPrimitive(enabled))
            },
        )

        /**
         * Absolute setter, not a toggle: the server applies the value it is given.
         * Unlike autoplay this command was never renamed, so there is no legacy alias
         * to prefer — see `ServerQueue.crossfadeEnabled`.
         */
        fun setCrossfade(
            queueId: String,
            enabled: Boolean,
        ) = Request(
            command = APICommands.PLAYER_QUEUES_CROSSFADE,
            args = buildJsonObject {
                put("queue_id", JsonPrimitive(queueId))
                put("crossfade_enabled", JsonPrimitive(enabled))
            },
        )

        fun setPlaybackSpeed(
            queueId: String,
            speed: Double,
            queueItemId: String? = null,
        ) = Request(
            command = APICommands.PLAYER_QUEUES_SET_PLAYBACK_SPEED,
            args = buildJsonObject {
                put("queue_id", JsonPrimitive(queueId))
                put("speed", JsonPrimitive(speed))
                queueItemId?.let { put("queue_item_id", JsonPrimitive(it)) }
            },
        )

        /**
         * Configures the ambient sound overlay. A null argument is left out, and the server
         * keeps its current value. The server applies source, then volume, then enabled, so
         * one call can select a sound and turn it on.
         */
        fun setOverlay(
            queueId: String,
            enabled: Boolean,
            source: String? = null,
            volume: Int? = null,
        ) = Request(
            command = APICommands.PLAYER_QUEUES_OVERLAY,
            args = buildJsonObject {
                put("queue_id", JsonPrimitive(queueId))
                put("enabled", JsonPrimitive(enabled))
                source?.let { put("source", JsonPrimitive(it)) }
                volume?.let { put("volume", JsonPrimitive(it)) }
            },
        )
    }

    data object Playlist {
        fun get(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.get(APICommands.KIND_PLAYLISTS, itemId, providerInstanceIdOrDomain)

        fun listLibrary(
            favorite: Boolean? = null,
            search: String? = null,
            limit: Int = SERVER_PAGE_SIZE,
            offset: Int = 0,
            sort: ListSort? = null,
            providers: List<String>? = null,
            genres: List<Int>? = null,
        ) = Request(
            command = APICommands.MUSIC_PLAYLISTS_LIBRARY_ITEMS,
            args = buildJsonObject {
                favorite?.let { put("favorite", JsonPrimitive(it)) }
                search?.let { put("search", JsonPrimitive(it)) }
                put("limit", JsonPrimitive(limit))
                put("offset", JsonPrimitive(offset))
                putSort(sort)
                putListFilters(providers, genres)
            },
        )

        fun getTracks(
            itemId: String,
            providerInstanceIdOrDomain: String,
            forceRefresh: Boolean? = null,
            sort: ListSort? = null,
        ) = Request(
            command = APICommands.MUSIC_PLAYLISTS_PLAYLIST_TRACKS,
            args = buildJsonObject {
                put("item_id", JsonPrimitive(itemId))
                put("provider_instance_id_or_domain", JsonPrimitive(providerInstanceIdOrDomain))
                forceRefresh?.let { put("force_refresh", JsonPrimitive(it)) }
                putSort(sort)
            },
        )

        fun addTracks(playlistId: String, trackUris: List<String>) = Request(
            command = APICommands.MUSIC_PLAYLISTS_ADD_PLAYLIST_TRACKS,
            args = buildJsonObject {
                put("db_playlist_id", JsonPrimitive(playlistId))
                put("uris", myJson.decodeFromString<JsonArray>(myJson.encodeToString(trackUris)))
            },
        )

        /**
         * Removes the items at [positions]. [uris] has the uri of the item at each position, in the
         * same order. With them, a removal can wait for one that is in progress.
         */
        fun removeTracks(playlistId: String, positions: List<Int>, uris: List<String>?) = Request(
            command = APICommands.MUSIC_PLAYLISTS_REMOVE_PLAYLIST_TRACKS,
            args = buildJsonObject {
                put("db_playlist_id", JsonPrimitive(playlistId))
                put(
                    "positions_to_remove",
                    myJson.decodeFromString<JsonArray>(myJson.encodeToString(positions)),
                )
                uris?.let { put("uris", JsonArray(it.map(::JsonPrimitive))) }
            },
        )

        /** The M3U8 text of a library playlist. */
        fun export(dbPlaylistId: String) = Request(
            command = APICommands.MUSIC_PLAYLISTS_EXPORT_PLAYLIST,
            args = buildJsonObject {
                put("db_playlist_id", JsonPrimitive(dbPlaylistId))
            },
        )

        /**
         * Creates a library playlist from [m3uData] and matches its tracks, like the web frontend.
         * A null [matchProviders] searches every music source. Send [matchPolicy] only to a server
         * that has it ([supportsPlaylistMatchPolicy]).
         */
        fun import(
            m3uData: String,
            matchProviders: List<String>?,
            matchPolicy: PlaylistMatchPolicy?,
        ) = Request(
            command = APICommands.MUSIC_PLAYLISTS_IMPORT_PLAYLIST,
            args = buildJsonObject {
                put("m3u_data", JsonPrimitive(m3uData))
                put("library_matching", JsonPrimitive(true))
                matchProviders?.let { put("match_providers", JsonArray(it.map(::JsonPrimitive))) }
                matchPolicy?.let { put("match_policy", JsonPrimitive(it.serverValue)) }
            },
        )
    }

    data object Podcast {
        fun get(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.get(APICommands.KIND_PODCASTS, itemId, providerInstanceIdOrDomain)

        fun listLibrary(
            favorite: Boolean? = null,
            search: String? = null,
            limit: Int = SERVER_PAGE_SIZE,
            offset: Int = 0,
            sort: ListSort? = null,
            providers: List<String>? = null,
            genres: List<Int>? = null,
        ) = Request(
            command = APICommands.MUSIC_PODCASTS_LIBRARY_ITEMS,
            args = buildJsonObject {
                favorite?.let { put("favorite", JsonPrimitive(it)) }
                search?.let { put("search", JsonPrimitive(it)) }
                put("limit", JsonPrimitive(limit))
                put("offset", JsonPrimitive(offset))
                putSort(sort)
                putListFilters(providers, genres)
            },
        )

        /**
         * [fullyPlayed] false lists the episodes the user has not played to the end. Server 2.11
         * applies it; an older server ignores the argument, so the caller filters the answer too.
         */
        fun getEpisodes(
            itemId: String,
            providerInstanceIdOrDomain: String,
            fullyPlayed: Boolean? = null,
        ) = Request(
            command = APICommands.MUSIC_PODCASTS_PODCAST_EPISODES,
            args = buildJsonObject {
                put("item_id", JsonPrimitive(itemId))
                put("provider_instance_id_or_domain", JsonPrimitive(providerInstanceIdOrDomain))
                fullyPlayed?.let { put("fully_played", JsonPrimitive(it)) }
            },
        )

        /** One episode by its provider id. */
        fun getEpisode(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.subItems(
            APICommands.MUSIC_PODCASTS_PODCAST_EPISODE,
            itemId,
            providerInstanceIdOrDomain,
        )

        /** The transcript of an episode as a `[text, cues]` tuple. Server 2.11 (`supportsEpisodeTranscript`). */
        fun getEpisodeTranscript(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.subItems(
            APICommands.MUSIC_PODCASTS_PODCAST_EPISODE_TRANSCRIPT,
            itemId,
            providerInstanceIdOrDomain,
        )
    }

    data object Provider {
        fun all() = Request(command = APICommands.PROVIDERS)

        /** All provider manifests, including their `menu_actions`. Needs `providers.read`. */
        fun manifests() = Request(command = APICommands.PROVIDERS_MANIFESTS)

        /**
         * Runs a menu action a provider instance declares for a media item. [playerId] is passed
         * for an action that requires a player, and is null for any other.
         */
        fun invokeMenuAction(
            instanceId: String,
            actionId: String,
            uri: String,
            playerId: String? = null,
        ) = Request(
            command = APICommands.PROVIDERS_INVOKE_MENU_ACTION,
            args = buildJsonObject {
                put("instance_id", JsonPrimitive(instanceId))
                put("action_id", JsonPrimitive(actionId))
                put("uri", JsonPrimitive(uri))
                if (playerId != null) put("player_id", JsonPrimitive(playerId))
            },
        )

        /** The users a playlist can be shared with, the caller included. Server 2.11. */
        fun shareCandidates() = Request(command = APICommands.CONFIG_PROVIDERS_SHARE_CANDIDATES)

        /** The config of a loaded instance, with its entries. Needs `config.providers.read`. */
        fun config(instanceId: String) = Request(
            command = APICommands.CONFIG_PROVIDERS_GET,
            args = buildJsonObject { put("instance_id", JsonPrimitive(instanceId)) },
        )

        /**
         * Stores [values] (only the given keys) and answers with the full config. The server then
         * reloads the provider. Needs `config.providers.write` for a provider the user does not own.
         */
        fun saveConfig(domain: String, instanceId: String, values: Map<String, JsonPrimitive>) = Request(
            command = APICommands.CONFIG_PROVIDERS_SAVE,
            args = buildJsonObject {
                put("provider_domain", JsonPrimitive(domain))
                put("instance_id", JsonPrimitive(instanceId))
                put("values", JsonObject(values))
            },
        )

        fun icon(providerDomain: String, variant: String? = null) = Request(
            command = APICommands.PROVIDERS_ICON,
            args = buildJsonObject {
                put("provider", JsonPrimitive(providerDomain))

                if (variant != null) {
                    put("variant", JsonPrimitive(variant))
                }
            },
        )
    }

    data object RadioStation {
        fun get(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.get(APICommands.KIND_RADIOS, itemId, providerInstanceIdOrDomain)

        fun getTracks(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.subItems(
            APICommands.MUSIC_RADIOS_RADIO_TRACKS,
            itemId,
            providerInstanceIdOrDomain,
        )

        fun getVersions(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.subItems(
            APICommands.MUSIC_RADIOS_RADIO_VERSIONS,
            itemId,
            providerInstanceIdOrDomain,
        )

        fun listLibrary(
            favorite: Boolean? = null,
            search: String? = null,
            limit: Int = SERVER_PAGE_SIZE,
            offset: Int = 0,
            sort: ListSort? = null,
            providers: List<String>? = null,
            genres: List<Int>? = null,
        ) = Request(
            command = APICommands.MUSIC_RADIOS_LIBRARY_ITEMS,
            args = buildJsonObject {
                favorite?.let { put("favorite", JsonPrimitive(it)) }
                search?.let { put("search", JsonPrimitive(it)) }
                put("limit", JsonPrimitive(limit))
                put("offset", JsonPrimitive(offset))
                putSort(sort)
                putListFilters(providers, genres)
            },
        )
    }

    data object Audiobook {
        fun get(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.get(APICommands.KIND_AUDIOBOOKS, itemId, providerInstanceIdOrDomain)

        fun listLibrary(
            favorite: Boolean? = null,
            search: String? = null,
            limit: Int = SERVER_PAGE_SIZE,
            offset: Int = 0,
            sort: ListSort? = null,
            providers: List<String>? = null,
            genres: List<Int>? = null,
            collapseCollections: Boolean = false,
        ) = Request(
            command = APICommands.MUSIC_AUDIOBOOKS_LIBRARY_ITEMS,
            args = buildJsonObject {
                favorite?.let { put("favorite", JsonPrimitive(it)) }
                search?.let { put("search", JsonPrimitive(it)) }
                put("limit", JsonPrimitive(limit))
                put("offset", JsonPrimitive(offset))
                putSort(sort)
                putListFilters(providers, genres)
                // Groups series into `collection` rows. Servers before 2.10 ignore it.
                if (collapseCollections) put("collapse_collections", JsonPrimitive(true))
            },
        )

        fun getCollectionByTitle(title: String) = getCollection("audiobook___$title")

        fun getCollection(itemId: String) = Request(
            command = APICommands.MUSIC_AUDIOBOOKS_GET_COLLECTION,
            args = buildJsonObject {
                put("item_id", JsonPrimitive(itemId))
            },
        )
    }

    data object Genre {
        fun get(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.get(APICommands.KIND_GENRES, itemId, providerInstanceIdOrDomain)

        /** The library genres mapped to a library item. The server answers `[]` for any other item. */
        fun forItem(
            mediaType: MediaType,
            itemId: String,
        ) = Request(
            command = APICommands.MUSIC_GENRES_FOR_MEDIA_ITEM,
            args = buildJsonObject {
                put("media_type", JsonPrimitive(mediaType.serverValue))
                put("media_id", JsonPrimitive(itemId))
            },
        )

        fun listLibrary(
            favorite: Boolean? = null,
            search: String? = null,
            limit: Int = SERVER_PAGE_SIZE,
            offset: Int = 0,
            sort: ListSort? = null,
            providers: List<String>? = null,
            hideEmpty: Boolean? = null,
            mediaType: String? = null,
            contentType: String? = null,
        ) = Request(
            command = APICommands.MUSIC_GENRES_LIBRARY_ITEMS,
            args = buildJsonObject {
                favorite?.let { put("favorite", JsonPrimitive(it)) }
                search?.let { put("search", JsonPrimitive(it)) }
                put("limit", JsonPrimitive(limit))
                put("offset", JsonPrimitive(offset))
                putSort(sort)
                putListFilters(providers, null)
                hideEmpty?.let { put("hide_empty", JsonPrimitive(it)) }
                mediaType?.let { put("media_type", JsonPrimitive(it)) }
                contentType?.let { put("content_type", JsonPrimitive(it)) }
            },
        )

        fun overview(
            itemId: String,
            providerInstanceIdOrDomain: String? = null,
            limit: Int = 25,
        ) = Request(
            command = APICommands.MUSIC_GENRES_OVERVIEW,
            args = buildJsonObject {
                put("item_id", JsonPrimitive(itemId))
                providerInstanceIdOrDomain?.let {
                    put("provider_instance_id_or_domain", JsonPrimitive(it))
                }
                put("limit", JsonPrimitive(limit))
            },
        )
    }

    data object Artist {
        fun get(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.get(APICommands.KIND_ARTISTS, itemId, providerInstanceIdOrDomain)

        fun listLibrary(
            favorite: Boolean? = null,
            search: String? = null,
            limit: Int = SERVER_PAGE_SIZE,
            offset: Int = 0,
            sort: ListSort? = null,
            albumArtistsOnly: Boolean = false,
            providers: List<String>? = null,
            genres: List<Int>? = null,
            artistType: String? = null,
        ) = Request(
            command = APICommands.MUSIC_ARTISTS_LIBRARY_ITEMS,
            args = buildJsonObject {
                favorite?.let { put("favorite", JsonPrimitive(it)) }
                search?.let { put("search", JsonPrimitive(it)) }
                put("limit", JsonPrimitive(limit))
                put("offset", JsonPrimitive(offset))
                putSort(sort)
                put("album_artists_only", JsonPrimitive(albumArtistsOnly))
                putListFilters(providers, genres)
                artistType?.let { put("artist_type", JsonPrimitive(it)) }
            },
        )

        /** The `ArtistType` values of the library artists, as server strings. */
        fun libraryTypes() = Request(command = APICommands.MUSIC_ARTISTS_LIBRARY_ARTIST_TYPES)

        /**
         * The audiobooks of an author or a narrator. The server reads [artistType] for a provider
         * artist only; a library artist has its own. Server 2.10 answers the whole list, and 2.11
         * answers its first page of 500.
         */
        fun getAudiobooks(
            itemId: String,
            providerInstanceIdOrDomain: String,
            artistType: String,
            inLibraryOnly: Boolean = false,
        ) = Request(
            command = APICommands.MUSIC_ARTISTS_ARTIST_AUDIOBOOKS,
            args = buildJsonObject {
                put("item_id", JsonPrimitive(itemId))
                put("provider_instance_id_or_domain", JsonPrimitive(providerInstanceIdOrDomain))
                put("artist_type", JsonPrimitive(artistType))
                put("in_library_only", JsonPrimitive(inLibraryOnly))
            },
        )

        fun getAlbums(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.subItems(
            APICommands.MUSIC_ARTISTS_ARTIST_ALBUMS,
            itemId,
            providerInstanceIdOrDomain,
        )

        fun getTracks(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.subItems(
            APICommands.MUSIC_ARTISTS_ARTIST_TRACKS,
            itemId,
            providerInstanceIdOrDomain,
        )

        fun getTopAlbums(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.subItems(
            APICommands.MUSIC_ARTISTS_TOP_ALBUMS,
            itemId,
            providerInstanceIdOrDomain,
        )

        fun getTopTracks(
            itemId: String,
            providerInstanceIdOrDomain: String,
            providerFilter: String? = null,
        ) = Library.subItems(
            APICommands.MUSIC_ARTISTS_TOP_TRACKS,
            itemId,
            providerInstanceIdOrDomain,
            providerFilter = providerFilter,
        )

        fun getSimilarArtists(
            itemId: String,
            providerInstanceIdOrDomain: String,
            limit: Int = 15,
        ) = Library.subItems(
            APICommands.MUSIC_ARTISTS_SIMILAR_ARTISTS,
            itemId,
            providerInstanceIdOrDomain,
            limit = limit,
        )

        /** The albums a library artist appears on without being an album artist (server 2.11). */
        fun getAppearsOn(libraryItemId: String) = Library.subItems(
            APICommands.MUSIC_ARTISTS_ARTIST_APPEARS_ON,
            libraryItemId,
            ServerMediaItem.LIBRARY_PROVIDER,
        )

        /**
         * The discography of a library artist as MusicBrainz knows it (server 2.11): the library
         * albums, and an external album for each release outside the library. [albumTypes] limits
         * it to releases of those types; a server without the argument ignores it.
         */
        fun getDiscography(libraryItemId: String, albumTypes: List<String> = emptyList()) = Library.subItems(
            APICommands.MUSIC_ARTISTS_DISCOGRAPHY,
            libraryItemId,
            ServerMediaItem.LIBRARY_PROVIDER,
            albumTypes = albumTypes,
        )
    }

    data object Album {
        fun get(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.get(APICommands.KIND_ALBUMS, itemId, providerInstanceIdOrDomain)

        fun listLibrary(
            favorite: Boolean? = null,
            search: String? = null,
            limit: Int = SERVER_PAGE_SIZE,
            offset: Int = 0,
            sort: ListSort? = null,
            albumTypes: List<String>? = null,
            providers: List<String>? = null,
            genres: List<Int>? = null,
        ) = Request(
            command = APICommands.MUSIC_ALBUMS_LIBRARY_ITEMS,
            args = buildJsonObject {
                favorite?.let { put("favorite", JsonPrimitive(it)) }
                search?.let { put("search", JsonPrimitive(it)) }
                put("limit", JsonPrimitive(limit))
                put("offset", JsonPrimitive(offset))
                putSort(sort)
                albumTypes?.takeIf { it.isNotEmpty() }
                    ?.let { types ->
                        put(
                            "album_types",
                            JsonArray(types.map { JsonPrimitive(it) }),
                        )
                    }
                putListFilters(providers, genres)
            },
        )

        fun getTracks(
            itemId: String,
            providerInstanceIdOrDomain: String,
            sort: ListSort? = null,
        ) = Request(
            command = APICommands.MUSIC_ALBUMS_ALBUM_TRACKS,
            args = buildJsonObject {
                put("item_id", JsonPrimitive(itemId))
                put("provider_instance_id_or_domain", JsonPrimitive(providerInstanceIdOrDomain))
                putSort(sort)
            },
        )
    }

    data object Track {
        fun list(
            favorite: Boolean? = null,
            search: String? = null,
            limit: Int = SERVER_PAGE_SIZE,
            offset: Int = 0,
            sort: ListSort? = null,
            providers: List<String>? = null,
            genres: List<Int>? = null,
        ) = Request(
            command = APICommands.MUSIC_TRACKS_LIBRARY_ITEMS,
            args = buildJsonObject {
                favorite?.let { put("favorite", JsonPrimitive(it)) }
                search?.let { put("search", JsonPrimitive(it)) }
                put("limit", JsonPrimitive(limit))
                put("offset", JsonPrimitive(offset))
                putSort(sort)
                putListFilters(providers, genres)
            },
        )

        fun get(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.get(APICommands.KIND_TRACKS, itemId, providerInstanceIdOrDomain)

        fun getAlbums(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.subItems(
            APICommands.MUSIC_TRACKS_TRACK_ALBUMS,
            itemId,
            providerInstanceIdOrDomain,
        )

        fun getVersions(
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Library.subItems(
            APICommands.MUSIC_TRACKS_TRACK_VERSIONS,
            itemId,
            providerInstanceIdOrDomain,
        )

        fun getSimilar(
            itemId: String,
            providerInstanceIdOrDomain: String,
            limit: Int = 25,
        ) = Library.subItems(
            APICommands.MUSIC_TRACKS_SIMILAR_TRACKS,
            itemId,
            providerInstanceIdOrDomain,
            limit = limit,
        )
    }

    data object Browse {
        fun atPath(path: String?) = Request(
            command = APICommands.MUSIC_BROWSE,
            args = buildJsonObject {
                path?.let { put("path", JsonPrimitive(it)) }
            },
        )
    }

    data object SoundEffects {
        fun all() = Request(command = APICommands.MUSIC_SOUND_EFFECTS)
    }

    data object Sort {
        /** The sort options of [listing], a server `ListingType` value. From server 2.11. */
        fun options(listing: String) = Request(
            command = APICommands.MUSIC_SORT_OPTIONS,
            args = buildJsonObject {
                put("listing", JsonPrimitive(listing))
            },
        )
    }

    data object AudioAnalysis {
        /** The RMS waveform of a track: 1800 bins of 0.0 to 1.0, or null without analysis. `supportsWaveform`. */
        fun waveForm(itemId: String, providerInstanceIdOrDomain: String) = Request(
            command = APICommands.AUDIO_ANALYSIS_WAVE_FORM,
            args = buildJsonObject {
                put("item_id", JsonPrimitive(itemId))
                put("provider_instance_id_or_domain", JsonPrimitive(providerInstanceIdOrDomain))
            },
        )
    }

    // Only request is `getTrackLyrics`, which takes a Track; it lives as a client-side
    // extension (RequestClientExtensions.kt) so the request core carries no domain models.
    data object Metadata

    data object Library {
        internal fun get(
            kind: String,
            itemId: String,
            providerInstanceIdOrDomain: String,
        ) = Request(
            command = APICommands.musicGet(kind),
            args = buildJsonObject {
                put("item_id", JsonPrimitive(itemId))
                put("provider_instance_id_or_domain", JsonPrimitive(providerInstanceIdOrDomain))
            },
        )

        fun add(
            itemUri: String,
        ) = Request(
            command = APICommands.MUSIC_LIBRARY_ADD_ITEM,
            args = buildJsonObject {
                put("item", JsonPrimitive(itemUri))
            },
        )

        fun remove(
            itemId: String,
            mediaType: MediaType,
        ) = Request(
            command = APICommands.MUSIC_LIBRARY_REMOVE_ITEM,
            args = buildJsonObject {
                put("library_item_id", JsonPrimitive(itemId))
                put("media_type", JsonPrimitive(mediaType.serverValue))
            },
        )

        /** A null [option] lets the server apply its default queue option for the media type. */
        fun play(
            media: List<String>,
            queueOrPlayerId: String,
            option: QueueOption?,
            endlessMixMode: Boolean,
            startItem: String? = null,
            shuffle: Boolean = false,
            startFromBeginning: Boolean = false,
            sort: SortOption? = null,
            startPosition: Double? = null,
        ) = Request(
            command = APICommands.PLAYER_QUEUES_PLAY_MEDIA,
            args = buildJsonObject {
                put("media", JsonArray(media.map { JsonPrimitive(it) }))
                option?.let { put("option", JsonPrimitive(it.serverValue)) }
                put("radio_mode", JsonPrimitive(endlessMixMode))
                put("queue_id", JsonPrimitive(queueOrPlayerId))
                startItem?.let { put("start_item", JsonPrimitive(it)) }
                startPosition?.let { put("start_position", JsonPrimitive(it)) }
                // Absent flags keep the default of the server: an omitted `shuffle` follows the
                // queue setting, and a server before the flag ignores an unknown argument anyway.
                if (shuffle) put("shuffle", JsonPrimitive(true))
                if (startFromBeginning) put("start_from_beginning", JsonPrimitive(true))
                sort?.let { putSortField(it) }
            },
        )

        fun addFavorite(
            itemUri: String,
        ) = Request(
            command = APICommands.MUSIC_FAVORITES_ADD_ITEM,
            args = buildJsonObject {
                put("item", JsonPrimitive(itemUri))
            },
        )

        fun removeFavorite(
            libraryItemId: String,
            mediaType: MediaType,
        ) = Request(
            command = APICommands.MUSIC_FAVORITES_REMOVE_ITEM,
            args = buildJsonObject {
                put("library_item_id", JsonPrimitive(libraryItemId))
                put("media_type", JsonPrimitive(mediaType.serverValue))
            },
        )

        /** Server 2.11 only: true is a like, false is a dislike, null clears the state. */
        fun setFavorite(
            itemUri: String,
            favorite: Boolean?,
        ) = Request(
            command = APICommands.MUSIC_FAVORITES_SET_ITEM,
            args = buildJsonObject {
                put("item", JsonPrimitive(itemUri))
                put("favorite", JsonPrimitive(favorite))
            },
        )

        /** Any item by type and provider. Answers the item that an external item was found as (server 2.11). */
        fun item(mediaType: MediaType, itemId: String, providerInstanceIdOrDomain: String) = Request(
            command = APICommands.MUSIC_ITEM,
            args = buildJsonObject {
                put("media_type", JsonPrimitive(mediaType.serverValue))
                put("item_id", JsonPrimitive(itemId))
                put("provider_instance_id_or_domain", JsonPrimitive(providerInstanceIdOrDomain))
            },
        )

        /** The library item of a provider item. Answers null when the library does not hold it. */
        fun libraryItem(mediaType: MediaType, itemId: String, providerInstanceIdOrDomain: String) = Request(
            command = APICommands.MUSIC_GET_LIBRARY_ITEM,
            args = buildJsonObject {
                put("media_type", JsonPrimitive(mediaType.serverValue))
                put("item_id", JsonPrimitive(itemId))
                put("provider_instance_id_or_domain", JsonPrimitive(providerInstanceIdOrDomain))
            },
        )

        fun itemByUri(uri: String) = Request(
            command = APICommands.MUSIC_ITEM_BY_URI,
            args = buildJsonObject {
                put("uri", JsonPrimitive(uri))
            },
        )

        /** True if the uri names an item that the server can find. The answer is never an error. */
        fun verifyItemUri(uri: String) = Request(
            command = APICommands.MUSIC_VERIFY_ITEM_URI,
            args = buildJsonObject {
                put("uri", JsonPrimitive(uri))
            },
        )

        /**
         * The server loads the item again from its music services, or finds a substitute when
         * none of them has it any more. Answers the refreshed item. Needs `library.manage` before
         * server 2.11 and `library.write` from 2.11.
         */
        fun refreshItem(itemUri: String) = Request(
            command = APICommands.MUSIC_REFRESH_ITEM,
            args = buildJsonObject {
                put("media_item", JsonPrimitive(itemUri))
            },
        )

        fun search(
            query: String,
            mediaTypes: List<MediaType>,
            limit: Int = 20,
            libraryOnly: Boolean,
            // From server 2.10.0 (`supportsSearchSources`): "library" and provider ids. Null searches all.
            providers: List<String>? = null,
        ) = Request(
            command = APICommands.MUSIC_SEARCH,
            args = buildJsonObject {
                put("search_query", JsonPrimitive(query.replace("-", " ")))
                put(
                    "media_types",
                    JsonArray(mediaTypes.map { JsonPrimitive(it.serverValue) }),
                )
                put("limit", JsonPrimitive(limit))
                put("library_only", JsonPrimitive(libraryOnly))
                providers?.let { put("providers", JsonArray(it.map(::JsonPrimitive))) }
            },
        )

        fun recommendations() = Request(command = APICommands.MUSIC_RECOMMENDATIONS)

        /**
         * Items of a single recommendation row. Only exists on servers that
         * return [recommendations] rows without embedded items.
         */
        fun recommendationItems(provider: String, itemId: String) = Request(
            command = APICommands.MUSIC_RECOMMENDATIONS_ITEMS,
            args = buildJsonObject {
                put("provider", JsonPrimitive(provider))
                put("item_id", JsonPrimitive(itemId))
            },
        )

        internal fun subItems(
            command: String,
            itemId: String,
            providerInstanceIdOrDomain: String,
            limit: Int? = null,
            providerFilter: String? = null,
            albumTypes: List<String> = emptyList(),
        ) = Request(
            command = command,
            args = buildJsonObject {
                put("item_id", JsonPrimitive(itemId))
                put("provider_instance_id_or_domain", JsonPrimitive(providerInstanceIdOrDomain))
                limit?.let { put("limit", JsonPrimitive(it)) }
                providerFilter?.let { put("provider_filter", JsonPrimitive(it)) }
                albumTypes.takeIf { it.isNotEmpty() }
                    ?.let { types -> put("album_types", JsonArray(types.map(::JsonPrimitive))) }
            },
        )
    }

    data object Auth {
        fun providers() = Request(command = APICommands.AUTH_PROVIDERS)

        /** The sign-in methods with the sign-in policy, for a server with `supportsSignInPolicy`. */
        fun signInMethods() = Request(command = APICommands.AUTH_SIGNIN_METHODS)

        fun me() = Request(command = APICommands.AUTH_ME)

        /** Replaces ALL preferences of the signed-in user with [preferences]. */
        fun updatePreferences(preferences: JsonObject) = Request(
            command = APICommands.AUTH_USER_UPDATE,
            args = buildJsonObject { put("preferences", preferences) },
        )

        /**
         * A [codeChallenge] makes the browser return to the app, which then sends [exchange].
         * [redirectTarget] is "app" over Remote Access and "server" on a direct connection.
         */
        fun authorizationUrl(
            providerId: String,
            returnUrl: String? = null,
            codeChallenge: String? = null,
            redirectTarget: String? = null,
        ) = Request(
            command = APICommands.AUTH_AUTHORIZATION_URL,
            args = buildJsonObject {
                put("provider_id", JsonPrimitive(providerId))
                returnUrl?.let { put("return_url", JsonPrimitive(it)) }
                codeChallenge?.let {
                    put("code_challenge", JsonPrimitive(it))
                    put("code_challenge_method", JsonPrimitive("S256"))
                }
                redirectTarget?.let { put("redirect_target", JsonPrimitive(it)) }
            },
        )

        fun exchange(state: String, code: String, codeVerifier: String, deviceName: String) = Request(
            command = APICommands.AUTH_EXCHANGE,
            args = buildJsonObject {
                put("state", JsonPrimitive(state))
                put("code", JsonPrimitive(code))
                put("code_verifier", JsonPrimitive(codeVerifier))
                put("device_name", JsonPrimitive(deviceName))
            },
        )

        fun login(username: String, password: String, deviceName: String) = Request(
            command = APICommands.AUTH_LOGIN,
            args = buildJsonObject {
                put("username", JsonPrimitive(username))
                put("password", JsonPrimitive(password))
                put("device_name", JsonPrimitive(deviceName))
            },
        )

        fun logout() = Request(command = APICommands.AUTH_LOGOUT)

        fun authorize(
            token: String,
            deviceName: String,
            locale: String? = null,
        ) = Request(
            command = APICommands.AUTH,
            args = buildJsonObject {
                put("token", JsonPrimitive(token))
                put("device_name", JsonPrimitive(deviceName))
                locale?.let { put("locale", JsonPrimitive(it)) }
            },
        )
    }

    data object Config {
        /** The configuration of a core controller, e.g. `players`. */
        fun coreGet(domain: String) = Request(
            command = APICommands.CONFIG_CORE_GET,
            args = buildJsonObject {
                put("domain", JsonPrimitive(domain))
            },
        )
    }

    data object Dsp {
        fun getPlayerConfig(playerId: String) = Request(
            command = APICommands.CONFIG_PLAYERS_DSP_GET,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
            },
        )

        fun savePlayerConfig(playerId: String, config: DspConfig) = Request(
            command = APICommands.CONFIG_PLAYERS_DSP_SAVE,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
                put("config", myJson.encodeToJsonElement(DspConfig.serializer(), config))
            },
        )

        fun applyPreset(playerId: String, presetId: String) = Request(
            command = APICommands.CONFIG_PLAYERS_DSP_APPLY_PRESET,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
                put("preset_id", JsonPrimitive(presetId))
            },
        )

        fun getPresets() = Request(command = APICommands.CONFIG_DSP_PRESETS_GET)
    }

    data object RoomCorrection {
        /**
         * [replace] ends the session the player has, which the server refuses with `session_exists` otherwise.
         * [mono] measures a stereo player as one speaker. [keepRecordings] stores what the microphone records on the
         * server.
         */
        fun start(playerId: String, mode: String, replace: Boolean, mono: Boolean, keepRecordings: Boolean) = command(
            name = APICommands.ROOM_CORRECTION_SESSION_START,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
                put("mode", JsonPrimitive(mode))
                put("replace", JsonPrimitive(replace))
                put("mono", JsonPrimitive(mono))
                put("keep_recordings", JsonPrimitive(keepRecordings))
            },
        )

        fun get(sessionId: String) = sessionCommand(APICommands.ROOM_CORRECTION_SESSION_GET, sessionId)

        fun cancel(sessionId: String) = sessionCommand(APICommands.ROOM_CORRECTION_SESSION_CANCEL, sessionId)

        fun startLevel(sessionId: String) = sessionCommand(APICommands.ROOM_CORRECTION_SESSION_LEVEL_START, sessionId)

        fun stopLevel(sessionId: String) = sessionCommand(APICommands.ROOM_CORRECTION_SESSION_LEVEL_STOP, sessionId)

        fun setVolume(sessionId: String, volume: Int) = command(
            name = APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME,
            args = buildJsonObject {
                put("session_id", JsonPrimitive(sessionId))
                put("volume", JsonPrimitive(volume))
            },
        )

        fun profiles(playerId: String) = playerCommand(APICommands.ROOM_CORRECTION_PROFILES_LIST, playerId)

        fun renameProfile(profileId: String, name: String) = command(
            name = APICommands.ROOM_CORRECTION_PROFILES_RENAME,
            args = buildJsonObject {
                put("profile_id", JsonPrimitive(profileId))
                put("name", JsonPrimitive(name))
            },
        )

        fun deleteProfile(profileId: String) = command(
            name = APICommands.ROOM_CORRECTION_PROFILES_DELETE,
            args = buildJsonObject { put("profile_id", JsonPrimitive(profileId)) },
        )

        fun setting(playerId: String) = playerCommand(APICommands.ROOM_CORRECTION_GET, playerId)

        /** [profileId] null keeps the profile the player has. */
        fun set(playerId: String, enabled: Boolean, profileId: String?) = command(
            name = APICommands.ROOM_CORRECTION_SET,
            args = buildJsonObject {
                put("player_id", JsonPrimitive(playerId))
                put("enabled", JsonPrimitive(enabled))
                profileId?.let { put("profile_id", JsonPrimitive(it)) }
            },
        )

        /** Runs the next step: the microphone check first. */
        fun measure(sessionId: String) = sessionCommand(APICommands.ROOM_CORRECTION_SESSION_MEASURE, sessionId)

        fun continueAnyway(sessionId: String) =
            sessionCommand(APICommands.ROOM_CORRECTION_SESSION_CONTINUE_ANYWAY, sessionId)

        /** The sessions of [playerId] that have not ended or been saved. */
        fun listSessions(playerId: String) = playerCommand(APICommands.ROOM_CORRECTION_SESSION_LIST, playerId)

        /** Makes the kept spot [index] the next one to measure. */
        fun measureAgain(sessionId: String, index: Int) = command(
            name = APICommands.ROOM_CORRECTION_SESSION_MEASURE_AGAIN,
            args = buildJsonObject {
                put("session_id", JsonPrimitive(sessionId))
                put("index", JsonPrimitive(index))
            },
        )

        fun skipSpot(sessionId: String) = sessionCommand(APICommands.ROOM_CORRECTION_SESSION_SKIP_SPOT, sessionId)

        fun finish(sessionId: String) = sessionCommand(APICommands.ROOM_CORRECTION_SESSION_FINISH, sessionId)

        /** Ends a session and drops its result, also one that was not saved. */
        fun discard(sessionId: String) = sessionCommand(APICommands.ROOM_CORRECTION_SESSION_DISCARD, sessionId)

        /** Lets the player play [variant] of the result without storing it. Null ends the preview. */
        fun preview(sessionId: String, variant: String?) = command(
            name = APICommands.ROOM_CORRECTION_SESSION_PREVIEW,
            args = buildJsonObject {
                put("session_id", JsonPrimitive(sessionId))
                put("variant", JsonPrimitive(variant))
            },
        )

        /** Designs the result for [sound] and the design [options], which a running preview then plays. */
        fun design(sessionId: String, sound: Sound, options: Map<String, Boolean>) = command(
            name = APICommands.ROOM_CORRECTION_SESSION_DESIGN,
            args = buildJsonObject {
                put("session_id", JsonPrimitive(sessionId))
                put("sound", myJson.encodeToJsonElement(Sound.serializer(), sound))
                put("options", buildJsonObject { options.forEach { (name, on) -> put(name, JsonPrimitive(on)) } })
            },
        )

        /** Picks the stored calibration [calibrationId] for the session's microphone, null for none. */
        fun setCalibration(sessionId: String, calibrationId: String?) = command(
            name = APICommands.ROOM_CORRECTION_SESSION_SET_CALIBRATION,
            args = buildJsonObject {
                put("session_id", JsonPrimitive(sessionId))
                put("calibration_id", JsonPrimitive(calibrationId))
            },
        )

        fun calibrations() = command(APICommands.ROOM_CORRECTION_CALIBRATION_LIST)

        /** Stores the calibration file [name] with its [text], a frequency and its dB on each line. */
        fun addCalibration(name: String, text: String) = command(
            name = APICommands.ROOM_CORRECTION_CALIBRATION_ADD,
            args = buildJsonObject {
                put("name", JsonPrimitive(name))
                put("text", JsonPrimitive(text))
            },
        )

        fun removeCalibration(calibrationId: String) = command(
            name = APICommands.ROOM_CORRECTION_CALIBRATION_REMOVE,
            args = buildJsonObject { put("calibration_id", JsonPrimitive(calibrationId)) },
        )

        /** Opens the saved profile [profileId] as a session with its result, which saving changes in place. */
        fun editProfile(profileId: String) = command(
            name = APICommands.ROOM_CORRECTION_PROFILES_EDIT,
            args = buildJsonObject { put("profile_id", JsonPrimitive(profileId)) },
        )

        /** [name] null lets the server name the profile by date and keeps the name of an edited profile. */
        fun saveProfile(sessionId: String, variant: String, name: String?) = command(
            name = APICommands.ROOM_CORRECTION_PROFILES_SAVE,
            args = buildJsonObject {
                put("session_id", JsonPrimitive(sessionId))
                put("variant", JsonPrimitive(variant))
                put("name", JsonPrimitive(name))
            },
        )

        private fun sessionCommand(command: String, sessionId: String) = command(
            name = command,
            args = buildJsonObject { put("session_id", JsonPrimitive(sessionId)) },
        )

        private fun playerCommand(command: String, playerId: String) = command(
            name = command,
            args = buildJsonObject { put("player_id", JsonPrimitive(playerId)) },
        )

        /** The room correction pages show a refused command themselves. */
        private fun command(name: String, args: JsonObject? = null) =
            Request(command = name, args = args, showsOwnError = true)
    }

    /**
     * The optional `ai_radio` plugin provider. Every one of these fails on a server without
     * the plugin, so gate the call sites on the availability flow rather than calling blind.
     */
    data object AiRadio {
        fun stations() = Request(command = APICommands.AI_RADIO_STATIONS_LIST)

        /** All hosts, sorted by name server-side. Needs `config.providers.read`. */
        fun hosts() = Request(command = APICommands.AI_RADIO_HOSTS_LIST)

        /** The `queue_id -> {host_id, station_id}` map of queues that have a DJ. Needs `queues.control`. */
        fun queueDjStatus() = Request(command = APICommands.AI_RADIO_QUEUE_DJ_STATUS)

        /**
         * Attaches [hostId] as the DJ of [queueId], or detaches the DJ when [hostId] is null.
         * Off is an explicit JSON `null`, which is what the server's `host_id: str | None`
         * expects. Answers with the full status map after the change.
         */
        fun setQueueDj(queueId: String, hostId: String?) = Request(
            command = APICommands.AI_RADIO_QUEUE_DJ_SET,
            args = buildJsonObject {
                put("queue_id", JsonPrimitive(queueId))
                put("host_id", hostId?.let(::JsonPrimitive) ?: JsonNull)
            },
        )
    }

    data object Share {
        fun item(uri: String) = Request(
            command = APICommands.SHARE_ITEM,
            args = buildJsonObject { put("uri", JsonPrimitive(uri)) },
        )

        fun generate(uri: String) = Request(
            command = APICommands.SHARE_GENERATE,
            args = buildJsonObject { put("uri", JsonPrimitive(uri)) },
        )
    }

    /**
     * The optional `party` plugin provider (checked on server 2.10.9 and 2.11). Gate the call sites on
     * `PartyRepository.available`. Both need `providers.read`.
     */
    data object Party {
        /** The guest join URL, or null while guest access is off. */
        fun url() = Request(command = APICommands.PARTY_URL)

        fun config() = Request(command = APICommands.PARTY_CONFIG)
    }

    /** Bookmarks of the user on audiobooks and podcast episodes. Server 2.11 (`supportsBookmarks`). */
    data object Bookmark {
        /** The bookmarks of every copy of the item that the user can see. */
        fun list(mediaType: MediaType, itemId: String, providerInstanceIdOrDomain: String) = Request(
            command = APICommands.MUSIC_BOOKMARKS,
            args = buildJsonObject {
                put("media_type", JsonPrimitive(mediaType.serverValue))
                put("item_id", JsonPrimitive(itemId))
                put("provider_instance_id_or_domain", JsonPrimitive(providerInstanceIdOrDomain))
            },
        )

        /** Adds a bookmark at [start] seconds on the copy, or renames the one there. */
        fun set(mediaType: MediaType, providerInstanceId: String, providerItemId: String, start: Double, name: String) =
            Request(
                command = APICommands.MUSIC_SET_BOOKMARK,
                args = buildJsonObject {
                    putBookmarkCopy(mediaType, providerInstanceId, providerItemId, start)
                    put("name", JsonPrimitive(name))
                },
            )

        fun remove(mediaType: MediaType, providerInstanceId: String, providerItemId: String, start: Double) = Request(
            command = APICommands.MUSIC_REMOVE_BOOKMARK,
            args = buildJsonObject { putBookmarkCopy(mediaType, providerInstanceId, providerItemId, start) },
        )

        private fun JsonObjectBuilder.putBookmarkCopy(
            mediaType: MediaType,
            providerInstanceId: String,
            providerItemId: String,
            start: Double,
        ) {
            put("media_type", JsonPrimitive(mediaType.serverValue))
            put("provider_instance_id", JsonPrimitive(providerInstanceId))
            put("provider_item_id", JsonPrimitive(providerItemId))
            put("start", JsonPrimitive(start))
        }
    }

    data object Builtin {
        fun addRadio(url: String, name: String) = addByUrl(APICommands.BUILTIN_ADD_RADIO, url, name)

        fun addTrack(url: String, name: String) = addByUrl(APICommands.BUILTIN_ADD_TRACK, url, name)

        private fun addByUrl(command: String, url: String, name: String) = Request(
            command = command,
            args = buildJsonObject {
                put("url", JsonPrimitive(url.trim()))
                put("name", JsonPrimitive(name.trim()))
            },
        )
    }
}
