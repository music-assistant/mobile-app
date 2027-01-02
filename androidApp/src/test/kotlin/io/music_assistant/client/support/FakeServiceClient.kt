package io.music_assistant.client.support

import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.ConnectionInfo
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.SERVER_PAGE_SIZE
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.server.AudioDspDetails
import io.music_assistant.client.data.model.server.AudioFidelity
import io.music_assistant.client.data.model.server.AudioFormat
import io.music_assistant.client.data.model.server.AudioOutputDetails
import io.music_assistant.client.data.model.server.AudioProcessingChain
import io.music_assistant.client.data.model.server.AuthProvider
import io.music_assistant.client.data.model.server.ConfigActionResult
import io.music_assistant.client.data.model.server.EventType
import io.music_assistant.client.data.model.server.MIN_SERVER_SCHEMA_VERSION
import io.music_assistant.client.data.model.server.PlayerState
import io.music_assistant.client.data.model.server.SERVER_2_11_SCHEMA
import io.music_assistant.client.data.model.server.Scope
import io.music_assistant.client.data.model.server.SearchResult
import io.music_assistant.client.data.model.server.ServerInfo
import io.music_assistant.client.data.model.server.ServerMediaItem
import io.music_assistant.client.data.model.server.ServerPartyConfig
import io.music_assistant.client.data.model.server.ServerPlayer
import io.music_assistant.client.data.model.server.ServerPlayerMedia
import io.music_assistant.client.data.model.server.ServerProviderInstance
import io.music_assistant.client.data.model.server.ServerProviderManifest
import io.music_assistant.client.data.model.server.ServerQueue
import io.music_assistant.client.data.model.server.ServerQueueItem
import io.music_assistant.client.data.model.server.ServerShareItem
import io.music_assistant.client.data.model.server.ServerSortOption
import io.music_assistant.client.data.model.server.StreamDetails
import io.music_assistant.client.data.model.server.User
import io.music_assistant.client.data.model.server.events.Event
import io.music_assistant.client.data.model.server.events.PlayerUpdatedEvent
import io.music_assistant.client.data.model.server.events.QueueItemsUpdatedEvent
import io.music_assistant.client.data.model.server.events.QueueUpdatedEvent
import io.music_assistant.client.data.model.server.events.RoomCorrectionSessionUpdatedEvent
import io.music_assistant.client.data.model.server.roomcorrection.Design
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionProfile
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSetting
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import io.music_assistant.client.utils.AuthProcessState
import io.music_assistant.client.utils.ConnectionData
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.UniqueIdGenerator
import io.music_assistant.client.utils.myJson
import io.music_assistant.client.utils.update
import io.music_assistant.client.webrtc.DataChannelWrapper
import io.music_assistant.client.webrtc.model.RemoteId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.concurrent.atomic.AtomicBoolean

class FakeServiceClient : ServiceClient {
    private val requestErrors = AtomicBoolean(false)
    private var connectionError: Exception? = null

    private val uniqueIdGenerator = UniqueIdGenerator()

    private val players = mutableListOf<ServerPlayer>()
    private val playerAudioFormats = mutableMapOf<String, AudioFormat>()
    private val playerAudioFidelities = mutableMapOf<String, AudioFidelity>()
    private val playerDspStates = mutableMapOf<String, String>()
    private val queues = mutableListOf<ServerQueue>()
    private val queueItems = mutableMapOf<String, List<ServerQueueItem>>()

    /** The `offset` of every `player_queues/items` request, in order. */
    val queueItemOffsets = mutableListOf<Int>()
    private val mediaItemStore = FakeMediaItemStore()

    // The server keeps one object per user, and an update replaces it whole.
    var preferences = JsonObject(emptyMap())
        private set
    private val providers = mutableListOf<ServerProviderInstance>()
    private val providerManifests = mutableListOf<ServerProviderManifest>()

    /** The provider menu actions the app asked the server to run. */
    val providerMenuActionRequests = mutableListOf<Request>()
    var providerMenuActionResult: ConfigActionResult? = ConfigActionResult(message = "Action completed")
    var failProviderMenuAction = false

    /** The Party plugin: the join link that guest access hands out, and the settings that a save changes. */
    var partyUrl: String? = null
    var partyName: String? = null
    var partyGuestAccess = true

    /** The saved room corrections, null for a server that does not know the commands. */
    var roomCorrections: List<RoomCorrectionProfile>? = emptyList()
    var roomCorrection = RoomCorrectionSetting(playerId = "")

    /** The measurement that is still open on the server, which the app offers to continue. */
    var openRoomCorrectionSession: RoomCorrectionSession? = null

    /** The queries searched so far. */
    val searchQueries = mutableListOf<String>()

    /** The result an adjusted room correction opens with, which a design change updates. */
    var roomCorrectionResult = RoomCorrectionSession.CorrectionResult()

    /** Scopes that the test user gets on top of the default role scopes. */
    val extraScopes = mutableSetOf<String>()

    /** Values that `config/core/get_value` answers by key; another key gets the default of the request. */
    val coreSettings = mutableMapOf<String, String>()

    /** What `music/sort_options` answers by listing (server 2.11); another listing gets no options. */
    val sortOptions = mutableMapOf<String, List<ServerSortOption>>()

    val username = "user"
    val password = "password"
    var accessToken = "token"
    var serverId = "serverId"
    var serverName: String? = null

    // The oldest supported server (2.10.0). A lower value shows the "server too old" dialog.
    var schemaVersion = MIN_SERVER_SCHEMA_VERSION

    /**
     * Allows setting a gate for [authorize] calls to complete
     */
    var authorizeGate: CompletableDeferred<Unit>? = null

    /**
     * Allows setting a gate for reads and writes of the preferences to complete. It completes
     * with whether the server accepts a write.
     */
    var preferencesGate: CompletableDeferred<Boolean>? = null

    /** The number of preferences writes the app asked for, refused ones too. */
    var preferencesWrites = 0
        private set

    var generatedShareLink: String? = null
    val shareRequests = mutableListOf<Request>()

    private val _sessionState: MutableStateFlow<SessionState> =
        MutableStateFlow(SessionState.Disconnected.Initial)
    override val sessionState: StateFlow<SessionState> = _sessionState

    private val _isReadyForCommands = MutableStateFlow(false)
    override val isReadyForCommands: StateFlow<Boolean> = _isReadyForCommands

    override val externalConsumerActive: StateFlow<Boolean> = MutableStateFlow(false)

    override suspend fun sendRequest(request: Request): Result<Answer> {
        if (requestErrors.get()) {
            return Result.failure(Exception())
        }

        return when (request.command) {
            APICommands.SHARE_ITEM -> {
                shareRequests.add(request)
                Result.success(answer(request, ServerShareItem("Example track")))
            }

            APICommands.SHARE_GENERATE -> {
                shareRequests.add(request)
                Result.success(answer(request, generatedShareLink))
            }

            APICommands.PROVIDERS -> {
                Result.success(
                    answer(
                        request = request,
                        result = providers,
                    ),
                )
            }

            APICommands.PROVIDERS_MANIFESTS -> Result.success(answer(request, providerManifests))

            APICommands.PROVIDERS_INVOKE_MENU_ACTION -> {
                providerMenuActionRequests.add(request)
                if (failProviderMenuAction) {
                    Result.failure(IllegalStateException("refused menu action"))
                } else {
                    Result.success(answer(request, providerMenuActionResult))
                }
            }

            APICommands.AUTH_ME -> {
                preferencesGate?.await()
                Result.success(answer(request, buildJsonObject { put("preferences", preferences) }))
            }

            APICommands.AUTH_USER_UPDATE -> {
                preferencesWrites++
                if (preferencesGate?.await() == false) {
                    Result.failure(IllegalStateException("refused preferences"))
                } else {
                    preferences = request.args!!["preferences"] as JsonObject
                    Result.success(answer(request, buildJsonObject { put("preferences", preferences) }))
                }
            }

            APICommands.AUTH_PROVIDERS -> {
                Result.success(
                    answer(
                        request = request,
                        result = listOf(
                            AuthProvider(
                                id = "builtin",
                                type = "builtin",
                                requiresRedirect = false,
                            ),
                        ),
                    ),
                )
            }

            APICommands.AUTH_SCOPES -> {
                // Give the test user admin rights
                Result.success(
                    answer(
                        request = request,
                        result = mapOf(
                            "user" to listOf(
                                Scope.LIBRARY_READ,
                                Scope.LIBRARY_WRITE,
                                Scope.LIBRARY_MANAGE,
                                Scope.QUEUES_CONTROL,
                            ) + extraScopes,
                        ),
                    ),
                )
            }

            APICommands.CONFIG_CORE_GET_VALUE -> {
                Result.success(answer(request, coreSettings[request.getArg("key")] ?: request.getArg("default")))
            }

            APICommands.MUSIC_REFRESH_ITEM -> {
                val uri = request.getArg("media_item")
                val item = mediaItemStore.getByUri(uri)!!.enrichLibraryItem()
                Result.success(answer(request = request, result = item))
            }

            // An external item resolves to an item on a music provider.
            APICommands.MUSIC_ITEM -> {
                val item = when (request.getArg("provider_instance_id_or_domain")) {
                    ServerMediaItem.EXTERNAL_PROVIDER ->
                        mediaItemStore.resolveExternalItem(request.getArg("item_id"))

                    else -> findItem(request)
                }
                Result.success(answer(request = request, result = item.enrichLibraryItem()))
            }

            APICommands.MUSIC_ARTISTS_ARTIST_APPEARS_ON -> {
                Result.success(answer(request, mediaItemStore.getAppearsOn(request.getArg("item_id"))))
            }

            APICommands.MUSIC_ARTISTS_DISCOGRAPHY -> {
                Result.success(answer(request, mediaItemStore.getDiscography(request.getArg("item_id"))))
            }

            APICommands.MUSIC_ITEM_BY_URI -> {
                val item = mediaItemStore.getByUri(request.getArg("uri"))!!
                Result.success(answer(request = request, result = item.enrichLibraryItem()))
            }

            APICommands.MUSIC_RECOMMENDATIONS -> {
                Result.success(
                    answer(
                        request = request,
                        result = recommendationRowIds.map { (itemId, name) ->
                            ServerMediaItem(
                                itemId = itemId,
                                provider = "library",
                                name = name,
                                mediaType = MediaType.FOLDER.serverValue,
                                items = emptyList(),
                            )
                        },
                    ),
                )
            }

            APICommands.MUSIC_RECOMMENDATIONS_ITEMS -> {
                Result.success(
                    answer(
                        request = request,
                        result = recommendationRowItems(request.getArg("item_id")),
                    ),
                )
            }

            APICommands.MUSIC_SEARCH -> {
                searchQueries += request.getArg("search_query")
                val mediaTypes =
                    (request.args!!["media_types"] as JsonArray).map { (it as JsonPrimitive).content }
                val libraryOnly = request.getArgOrNull("library_only") == "true" ||
                    request.args!!["providers"] == JsonArray(listOf(JsonPrimitive("library")))
                val results = mediaItemStore.query(
                    request.getArg("search_query"),
                    inLibraryOnly = libraryOnly,
                )

                val resultsForType: (MediaType) -> List<ServerMediaItem> = {
                    val mediaTypeServerValue = it.serverValue
                    if (mediaTypes.isEmpty() || mediaTypes.contains(mediaTypeServerValue)) {
                        results.filter { it.mediaType == mediaTypeServerValue }.enrichLibraryItems()
                    } else {
                        emptyList()
                    }
                }

                Result.success(
                    answer(
                        request = request,
                        result = SearchResult(
                            artists = resultsForType(MediaType.ARTIST),
                            albums = resultsForType(MediaType.ALBUM),
                            tracks = resultsForType(MediaType.TRACK),
                            playlists = resultsForType(MediaType.PLAYLIST),
                            podcasts = resultsForType(MediaType.PODCAST),
                            audiobooks = resultsForType(MediaType.AUDIOBOOK),
                            radio = resultsForType(MediaType.RADIO),
                            genres = resultsForType(MediaType.GENRE),
                        ),
                    ),
                )
            }

            APICommands.musicGet(APICommands.KIND_ALBUMS) -> {
                Result.success(
                    answer(
                        request = request,
                        result = findItem(request).enrichLibraryItem(),
                    ),
                )
            }

            APICommands.MUSIC_SORT_OPTIONS -> {
                Result.success(answer(request, sortOptions[request.getArg("listing")].orEmpty()))
            }

            APICommands.MUSIC_ALBUMS_ALBUM_TRACKS -> {
                val album = findItem(request)

                Result.success(
                    answer(
                        request = request,
                        result = mediaItemStore.getTracksByAlbum(album),
                    ),
                )
            }

            APICommands.MUSIC_ALBUMS_LIBRARY_ITEMS -> {
                Result.success(
                    answer(
                        request = request,
                        result = filterLibrary(request, MediaType.ALBUM).enrichLibraryItems(),
                    ),
                )
            }

            APICommands.musicGet(APICommands.KIND_ARTISTS) -> {
                Result.success(
                    answer(
                        request = request,
                        result = findItem(request).enrichLibraryItem(),
                    ),
                )
            }

            APICommands.MUSIC_ARTISTS_ARTIST_ALBUMS -> {
                val artist = findItem(request)
                val provider = request.getArg("provider_instance_id_or_domain")
                val albums = mediaItemStore.getAlbumsByArtist(artist, provider)

                Result.success(
                    answer(
                        request = request,
                        result = if (provider == ServerMediaItem.LIBRARY_PROVIDER) {
                            albums.enrichLibraryItems()
                        } else {
                            albums
                        },
                    ),
                )
            }

            APICommands.MUSIC_ARTISTS_LIBRARY_ITEMS -> {
                Result.success(
                    answer(
                        request = request,
                        result = filterLibrary(request, MediaType.ARTIST).enrichLibraryItems(),
                    ),
                )
            }

            APICommands.MUSIC_PLAYLISTS_LIBRARY_ITEMS -> {
                Result.success(
                    answer(
                        request = request,
                        result = filterLibrary(request, MediaType.PLAYLIST).enrichLibraryItems(),
                    ),
                )
            }

            APICommands.musicGet(APICommands.KIND_GENRES) -> {
                Result.success(
                    answer(
                        request = request,
                        result = findItem(request).enrichLibraryItem(),
                    ),
                )
            }

            // No artist or album rows: the genre page shows its header only.
            APICommands.MUSIC_GENRES_OVERVIEW -> {
                Result.success(answer(request, JsonArray(emptyList())))
            }

            APICommands.musicGet(APICommands.KIND_PLAYLISTS),
            APICommands.musicGet(APICommands.KIND_PODCASTS),
                -> {
                Result.success(
                    answer(
                        request = request,
                        result = findItem(request).enrichLibraryItem(),
                    ),
                )
            }

            // Server 2.11 applies `fully_played`; an older server ignores the argument.
            APICommands.MUSIC_PODCASTS_PODCAST_EPISODES -> {
                val fullyPlayed = request.getArgOrNull("fully_played")
                    ?.takeIf { schemaVersion >= SERVER_2_11_SCHEMA }
                    ?.toBoolean()
                Result.success(
                    answer(
                        request = request,
                        result = mediaItemStore.getEpisodesByPodcast(findItem(request))
                            .filter { fullyPlayed == null || (it.fullyPlayed ?: false) == fullyPlayed },
                    ),
                )
            }

            APICommands.MUSIC_ARTISTS_ARTIST_AUDIOBOOKS -> {
                val audiobooks = when (request.getArg("provider_instance_id_or_domain")) {
                    ServerMediaItem.LIBRARY_PROVIDER -> mediaItemStore.getAudiobooksByLibraryArtist(
                        libraryId = request.getArg("item_id"),
                        inLibraryOnly = request.getArgOrNull("in_library_only") == "true",
                    ).enrichLibraryItems()

                    else -> mediaItemStore.getAudiobooksByArtist(findItem(request))
                }
                Result.success(answer(request = request, result = audiobooks))
            }

            APICommands.MUSIC_ARTISTS_LIBRARY_ARTIST_TYPES -> {
                Result.success(answer(request = request, result = mediaItemStore.libraryArtistTypes()))
            }

            APICommands.MUSIC_PLAYLISTS_PLAYLIST_TRACKS -> {
                val playlist = findItem(request)

                Result.success(
                    answer(
                        request = request,
                        result = mediaItemStore.getTracksByPlaylist(playlist),
                    ),
                )
            }

            APICommands.MUSIC_TRACKS_LIBRARY_ITEMS -> {
                Result.success(
                    answer(
                        request = request,
                        result = mediaItemStore.query(
                            mediaType = MediaType.TRACK,
                            inLibraryOnly = true,
                        ).enrichLibraryItems(),
                    ),
                )
            }

            APICommands.MUSIC_AUDIOBOOKS_LIBRARY_ITEMS -> {
                Result.success(
                    answer(
                        request = request,
                        result = filterLibrary(request, MediaType.AUDIOBOOK).enrichLibraryItems(),
                    ),
                )
            }

            APICommands.MUSIC_PODCASTS_LIBRARY_ITEMS -> {
                Result.success(
                    answer(
                        request = request,
                        result = filterLibrary(request, MediaType.PODCAST).enrichLibraryItems(),
                    ),
                )
            }

            APICommands.MUSIC_RADIOS_LIBRARY_ITEMS -> {
                Result.success(
                    answer(
                        request = request,
                        result = filterLibrary(request, MediaType.RADIO).enrichLibraryItems(),
                    ),
                )
            }

            APICommands.MUSIC_GENRES_LIBRARY_ITEMS -> {
                Result.success(
                    answer(
                        request = request,
                        result = filterLibrary(request, MediaType.GENRE).enrichLibraryItems(),
                    ),
                )
            }

            APICommands.PLAYERS_ALL -> {
                Result.success(
                    answer(
                        request = request,
                        result = players,
                    ),
                )
            }

            APICommands.PLAYER_QUEUES_PLAY_MEDIA -> {
                val mediaUri = ((request.args!!["media"] as JsonArray)[0] as JsonPrimitive).content
                val startItemId = request.getArgOrNull("start_item")
                val mediaTracks =
                    mediaItemStore.getByUri(mediaUri)?.let { item ->
                        when (MediaType.fromServer(item.mediaType)) {
                            MediaType.ALBUM -> {
                                val albumTracks = mediaItemStore.getTracksByAlbum(item)
                                val startIndex = if (startItemId != null) {
                                    albumTracks.indexOfFirst { it.itemId == startItemId }
                                } else {
                                    0
                                }

                                albumTracks.drop(startIndex)
                            }

                            MediaType.TRACK -> listOf(item)
                            MediaType.PLAYLIST -> {
                                val playlistTracks = mediaItemStore.getTracksByPlaylist(item)
                                val startIndex = if (startItemId != null) {
                                    playlistTracks.indexOfFirst { it.itemId == startItemId }
                                } else {
                                    0
                                }

                                playlistTracks.drop(startIndex)
                            }

                            else -> TODO()
                        }
                    } ?: emptyList()

                play(request.getArg("queue_id"), mediaTracks)

                Result.success(Answer(JsonObject(emptyMap())))
            }

            APICommands.PLAYER_QUEUES_ALL -> {
                Result.success(
                    answer(
                        request = request,
                        result = queues,
                    ),
                )
            }

            APICommands.PLAYER_QUEUES_ITEMS -> {
                val queueId = request.getArg("queue_id")
                // One page, like the server: `offset` and `limit` slice the list.
                val offset = request.getArgOrNull("offset")?.toInt() ?: 0
                val limit = request.getArgOrNull("limit")?.toInt() ?: SERVER_PAGE_SIZE
                queueItemOffsets += offset

                Result.success(
                    answer(
                        request = request,
                        result = queueItems[queueId]?.drop(offset)?.take(limit),
                    ),
                )
            }

            APICommands.PLAYER_QUEUES_CLEAR -> {
                val queueId = (request.args!!["queue_id"] as JsonPrimitive).content
                updateQueue(queueId, emptyList())
                updatePlayer({ it.activeSource == queueId }) {
                    it.copy(
                        state = PlayerState.IDLE,
                        currentMedia = null,
                    )
                }

                Result.success(Answer(JsonObject(emptyMap())))
            }

            APICommands.playersCmd("play_pause") -> {
                val playerId = (request.args!!["player_id"] as JsonPrimitive).content
                updatePlayer({ it.playerId == playerId }) {
                    it.copy(state = PlayerState.PAUSED)
                }

                Result.success(Answer(JsonObject(emptyMap())))
            }

            APICommands.playersCmd("stop") -> {
                val playerId = request.getArg("player_id")
                updatePlayer({ it.playerId == playerId }) {
                    it.copy(state = PlayerState.IDLE)
                }

                Result.success(Answer(JsonObject(emptyMap())))
            }

            APICommands.PLAYERS_SLEEP_TIMER_SET -> {
                val playerId = request.getArg("player_id")
                val seconds = request.getArg("seconds").toInt()
                val expiresAt = System.currentTimeMillis() / 1000.0 + seconds
                updatePlayer({ it.playerId == playerId }) {
                    it.copy(sleepTimerExpiresAt = expiresAt)
                }

                // The client fires and forgets; the confirming PLAYER_UPDATED above is the contract.
                Result.success(Answer(JsonObject(emptyMap())))
            }

            APICommands.PLAYERS_SLEEP_TIMER_CLEAR -> {
                val playerId = request.getArg("player_id")
                updatePlayer({ it.playerId == playerId }) {
                    it.copy(sleepTimerExpiresAt = null)
                }

                Result.success(Answer(JsonObject(emptyMap())))
            }

            APICommands.PLAYER_QUEUES_TRANSFER -> {
                val queueId = request.getArg("source_queue_id")
                val targetQueueId = request.getArg("target_queue_id")
                val autoPlay = request.getArg("auto_play").toBoolean()

                val queueItems = queueItems[queueId] ?: emptyList()
                updateQueue(queueId, emptyList())
                updatePlayer({ it.activeSource == queueId }) {
                    it.copy(
                        state = PlayerState.IDLE,
                        currentMedia = null,
                    )
                }

                updateQueue(targetQueueId, queueItems)
                updatePlayer({ it.activeSource == targetQueueId }) {
                    it.copy(
                        state = if (autoPlay) PlayerState.PLAYING else PlayerState.PAUSED,
                        currentMedia = queueItems.firstOrNull()?.mediaItem?.let { track ->
                            ServerPlayerMedia(
                                uri = track.uri,
                                mediaType = track.mediaType,
                                title = track.name,
                                sourceId = queueId,
                            )
                        },
                    )
                }

                Result.success(Answer(JsonObject(emptyMap())))
            }

            APICommands.MUSIC_ARTISTS_TOP_TRACKS -> {
                val tracks = when (request.getArg("provider_instance_id_or_domain")) {
                    ServerMediaItem.LIBRARY_PROVIDER -> mediaItemStore.getTopTracksByLibraryArtist(
                        libraryId = request.getArg("item_id"),
                        providerFilter = request.getArgOrNull("provider_filter"),
                    )

                    else -> mediaItemStore.getTracksByArtist(findItem(request), topOnly = true)
                }

                Result.success(
                    answer(
                        request = request,
                        result = tracks,
                    ),
                )
            }

            APICommands.musicGet(APICommands.KIND_TRACKS) -> {
                Result.success(
                    answer(
                        request = request,
                        result = findItem(request).enrichLibraryItem(),
                    ),
                )
            }

            APICommands.MUSIC_TRACKS_TRACK_ALBUMS -> {
                Result.success(
                    answer(
                        request = request,
                        result = listOfNotNull(findItem(request).album),
                    ),
                )
            }

            // A version is another track with the same name.
            APICommands.MUSIC_TRACKS_TRACK_VERSIONS -> {
                val track = findItem(request)

                Result.success(
                    answer(
                        request = request,
                        result = mediaItemStore.query(mediaType = MediaType.TRACK)
                            .filter { it.name == track.name && it.itemId != track.itemId },
                    ),
                )
            }

            APICommands.PARTY_URL -> Result.success(answer(request, partyUrl?.takeIf { partyGuestAccess }))

            APICommands.CONFIG_PROVIDERS_GET -> Result.success(answer(request, partyProviderConfig()))

            APICommands.CONFIG_PROVIDERS_SAVE -> {
                val values = request.args!!["values"]!!.jsonObject
                values["enable_guest_access"]?.jsonPrimitive?.boolean?.let { partyGuestAccess = it }
                values["party_name"]?.jsonPrimitive?.content?.let { partyName = it }
                Result.success(answer(request, partyProviderConfig()))
            }

            APICommands.PARTY_CONFIG -> Result.success(answer(request, ServerPartyConfig(partyName = partyName)))

            APICommands.METADATA_GET_TRACK_LYRICS -> {
                Result.success(
                    answer(
                        request = request,
                        result = listOf<String?>(null, null),
                    ),
                )
            }

            APICommands.ROOM_CORRECTION_PROFILES_LIST ->
                Result.success(roomCorrections?.let { answer(request, it) } ?: unknownCommand(request))

            APICommands.ROOM_CORRECTION_GET ->
                Result.success(roomCorrections?.let { answer(request, roomCorrection) } ?: unknownCommand(request))

            APICommands.ROOM_CORRECTION_SET -> {
                roomCorrection = RoomCorrectionSetting(
                    playerId = request.getArg("player_id"),
                    enabled = request.getArg("enabled") == "true",
                    profileId = request.getArgOrNull("profile_id") ?: roomCorrection.profileId,
                )
                Result.success(answer(request, roomCorrection))
            }

            APICommands.ROOM_CORRECTION_SESSION_LIST ->
                Result.success(answer(request, listOfNotNull(openRoomCorrectionSession)))

            APICommands.ROOM_CORRECTION_SESSION_GET ->
                Result.success(answer(request, checkNotNull(openRoomCorrectionSession)))

            APICommands.ROOM_CORRECTION_SESSION_MEASURE_AGAIN, APICommands.ROOM_CORRECTION_SESSION_FINISH -> {
                val open = checkNotNull(openRoomCorrectionSession)
                val session = if (request.command == APICommands.ROOM_CORRECTION_SESSION_FINISH) {
                    open.copy(
                        state = RoomCorrectionState.COMPUTING,
                        progress = RoomCorrectionSession.Progress(stage = "analyzing"),
                    )
                } else {
                    open.copy(nextSpot = request.getArg("index").toInt(), issues = emptyList())
                }
                openRoomCorrectionSession = session
                emitEvent(
                    RoomCorrectionSessionUpdatedEvent(
                        EventType.ROOM_CORRECTION_SESSION_UPDATED,
                        session.sessionId,
                        session,
                    ),
                )
                Result.success(answer(request, session))
            }

            APICommands.ROOM_CORRECTION_SESSION_PREVIEW -> {
                val session = checkNotNull(openRoomCorrectionSession)
                    .copy(preview = request.getArgOrNull("variant"))
                openRoomCorrectionSession = session
                emitEvent(
                    RoomCorrectionSessionUpdatedEvent(
                        EventType.ROOM_CORRECTION_SESSION_UPDATED,
                        session.sessionId,
                        session,
                    ),
                )
                Result.success(answer(request, session))
            }

            APICommands.ROOM_CORRECTION_SESSION_START -> Result.success(
                answer(
                    request,
                    RoomCorrectionSession(
                        sessionId = "session",
                        playerId = request.getArg("player_id"),
                        mode = request.getArg("mode"),
                        state = RoomCorrectionState.WAITING_FOR_MIC,
                        canSetVolume = true,
                    ),
                ),
            )

            APICommands.ROOM_CORRECTION_PROFILES_EDIT ->
                Result.success(answer(request, adjustSession()))

            APICommands.ROOM_CORRECTION_SESSION_DESIGN -> {
                val design = myJson.decodeFromJsonElement<Design>(request.args!!)
                roomCorrectionResult = roomCorrectionResult.copy(design = design)
                Result.success(answer(request, adjustSession()))
            }

            else -> {
                Result.failure(UnsupportedOperationException())
            }
        }
    }

    private fun adjustSession() = RoomCorrectionSession(
        sessionId = "session",
        playerId = roomCorrection.playerId,
        state = RoomCorrectionState.RESULT,
        result = roomCorrectionResult,
        profileId = roomCorrections?.firstOrNull()?.profileId,
    ).also { openRoomCorrectionSession = it }

    private suspend fun play(queueId: String, tracks: List<ServerMediaItem>) {
        updateQueue(
            queueId,
            tracks.map { ServerQueueItem(uniqueIdGenerator.nextInt().toString(), it) },
        )
        updatePlayer({ it.activeSource == queueId }) {
            it.copy(
                state = PlayerState.PLAYING,
                currentMedia = tracks.firstOrNull()?.let { track ->
                    ServerPlayerMedia(
                        uri = track.uri,
                        mediaType = track.mediaType,
                        title = track.name,
                        duration = track.duration,
                        sourceId = queueId,
                    )
                },
            )
        }
    }

    // A reconnecting client has no socket, so the server events of that time never reach it.
    private suspend fun emitEvent(event: Event<out Any>) {
        if (_sessionState.value !is SessionState.Reconnecting) _events.emit(event)
    }

    private suspend fun updateQueue(
        queueId: String,
        items: List<ServerQueueItem>,
    ) {
        val queueIndex = queues.indexOfFirst { it.queueId == queueId }
        val player = findPlayer { it.activeSource == queueId }.second
        val audioProcessingChain = AudioProcessingChain(
            inputFidelity = AudioFidelity(quality = AudioFidelity.QUALITY_HI_RES),
            outputs = listOf(
                AudioOutputDetails(
                    playerIds = listOf(player.playerId),
                    dsp = playerDspStates[player.playerId]?.let(::AudioDspDetails),
                    fidelity = playerAudioFidelities[player.playerId],
                    format = playerAudioFormats[player.playerId],
                ),
            ),
        )

        val firstItem = items.firstOrNull()
        val currentItem = firstItem?.copy(
            streamDetails = (firstItem.streamDetails ?: StreamDetails(audioFormat = AudioFormat()))
                .copy(
                    audioProcessingChain = audioProcessingChain,
                    provider = firstItem.mediaItem?.providerMappings?.firstOrNull()?.providerInstance,
                ),
        ) ?: firstItem

        // The server names the length and the current index; the client pages the items by index.
        queues[queueIndex] = queues[queueIndex].copy(
            currentItem = currentItem,
            currentIndex = 0.takeIf { items.isNotEmpty() },
            items = items.size,
        )
        queueItems[queueId] = items

        val queue = queues[queueIndex]
        emitEvent(
            QueueUpdatedEvent(
                event = EventType.QUEUE_UPDATED,
                objectId = queue.queueId,
                data = queue,
            ),
        )

        emitEvent(
            QueueItemsUpdatedEvent(
                event = EventType.QUEUE_ITEMS_UPDATED,
                objectId = queue.queueId,
                data = queue,
            ),
        )
    }

    private suspend fun updatePlayer(
        search: (ServerPlayer) -> Boolean,
        update: (ServerPlayer) -> ServerPlayer,
    ) {
        val (playerIndex, originalPlayer) = findPlayer(search)
        val updatedPlayer = update(originalPlayer)
        players[playerIndex] = updatedPlayer
        emitEvent(
            PlayerUpdatedEvent(
                event = EventType.PLAYER_UPDATED,
                objectId = updatedPlayer.playerId,
                data = updatedPlayer,
            ),
        )
    }

    private fun findPlayer(search: (ServerPlayer) -> Boolean): Pair<Int, ServerPlayer> {
        val playerIndex = players.indexOfFirst(search)
        val originalPlayer = players[playerIndex]
        return Pair(playerIndex, originalPlayer)
    }

    override suspend fun login(username: String, password: String) {
        if (username == this.username && password == this.password) {
            authorize(accessToken, false)
        } else {
            failAuth("Invalid username or password")
        }
    }

    override suspend fun authorize(token: String, isAutoLogin: Boolean) {
        if (token != accessToken) {
            failAuth("Invalid or expired token")
            return
        }

        authorizeGate?.await()

        _sessionState.update {
            when (it) {
                is SessionState.Connected.Direct -> {
                    SessionState.Connected.Direct(
                        it.connectionInfo,
                        it.connectionData.copy(
                            authProcessState = AuthProcessState.NotStarted,
                            user = User("-1", username, username, "user"),
                            wasAutoLogin = isAutoLogin,
                            token = token,
                            needsServerReauth = false,
                        ),
                    )
                }

                else -> error("Unhandled request type in FakeServiceClient")
            }
        }
        _isReadyForCommands.value = true
    }

    // Like the real client, an attempt passes through InProgress and then waits for the server.
    // Without the yield, a collector sees only the final state, and a second failure with the
    // same reason is equal to the first, so the StateFlow does not emit it.
    private suspend fun failAuth(reason: String) {
        setAuthProcessState(AuthProcessState.InProgress)
        yield()
        setAuthProcessState(AuthProcessState.Failed(reason))
    }

    private fun setAuthProcessState(authProcessState: AuthProcessState) {
        _sessionState.update { state ->
            (state as SessionState.Connected).update(authProcessState = authProcessState)
        }
    }

    override fun logout() {
        _sessionState.update {
            (it as? SessionState.Connected)?.update(
                authProcessState = AuthProcessState.LoggedOut,
                user = null,
            ) ?: it
        }
    }

    override fun resolveImageUrl(
        path: String,
        provider: String,
        isRemotelyAccessible: Boolean,
        proxyId: String?,
    ): String? = null

    override fun rebaseServerImageUrl(rawUrl: String): String? = null

    override val webRTCHttpProxy: io.music_assistant.client.webrtc.WebRTCHttpProxy? = null

    override fun forceWebRTCReconnect() {
        TODO("Not yet implemented")
    }

    private val _events = MutableSharedFlow<Event<out Any>>()

    /** How many collectors listen to [events]. The app stops one while the session waits for its sign-in. */
    val eventListeners: Int get() = _events.subscriptionCount.value
    override val events: Flow<Event<out Any>> = _events
    override val webrtcSendspinChannel: DataChannelWrapper
        get() = TODO("Not yet implemented")

    override fun onAppForeground() {
    }

    override fun onAppBackground() {
    }

    private val _foregroundEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val foregroundEvents: Flow<Unit> = _foregroundEvents

    /** The app comes back from the background, as `SessionMachine` reports it. */
    fun returnToForeground() {
        _foregroundEvents.tryEmit(Unit)
    }

    override fun disconnectByUser() {
        _sessionState.update {
            SessionState.Disconnected.ByUser
        }
    }

    override fun connect(connection: ConnectionInfo) {
        connectionError.let {
            if (it == null) {
                _sessionState.value = SessionState.Connected.Direct(connection, ConnectionData(serverInfo()))
            } else {
                _sessionState.value = SessionState.Disconnected.Error(it)
            }
        }
    }

    override fun connectWebRTC(remoteId: RemoteId) {
        TODO("Not yet implemented")
    }

    override fun onExternalConsumerActive() {
        TODO("Not yet implemented")
    }

    override fun requestCommandRecovery() {
    }

    override fun onPlaybackActive() {
    }

    override fun onExternalConsumerInactive() {
        TODO("Not yet implemented")
    }

    override fun onPlaybackInactive() {
    }

    override fun forceDisconnect(reason: Exception) {
        _sessionState.update {
            SessionState.Disconnected.Error(reason)
        }
    }

    override fun noServer() {
        _sessionState.update { SessionState.Disconnected.NoServerData }
    }

    fun addItems(vararg items: ServerMediaItem) {
        mediaItemStore.addItems(*items)
    }

    fun addToLibrary(vararg items: ServerMediaItem) {
        items.forEach { addToLibrary(it) }
    }

    fun addToLibrary(item: ServerMediaItem) {
        mediaItemStore.addToLibrary(item)
    }

    fun matchItem(libraryItem: ServerMediaItem, providerItem: ServerMediaItem) {
        mediaItemStore.matchItem(libraryItem, providerItem)
    }

    fun addPlayers(vararg players: ServerPlayer) {
        players.forEach { player ->
            // A sync child names the queue of its leader, so the queue can exist already.
            player.activeSource?.takeIf { id -> queues.none { it.queueId == id } }?.let {
                this.queues.add(ServerQueue(queueId = it, available = true))
            }
        }

        this.players.addAll(players)
    }

    fun addShortcut(item: ServerMediaItem) {
        val shortcuts = (preferences["sidebar.shortcuts"] as? JsonArray).orEmpty()
        setPreference("sidebar.shortcuts", JsonArray(shortcuts + JsonPrimitive(item.uri!!)))
    }

    fun setPreference(key: String, value: JsonElement) {
        preferences = JsonObject(preferences + (key to value))
    }

    private fun partyProviderConfig(): JsonObject = buildJsonObject {
        put(
            "values",
            buildJsonObject {
                put("enable_guest_access", configEntry("boolean", "Guest access", JsonPrimitive(partyGuestAccess)))
                put("party_name", configEntry("string", "Party Name", JsonPrimitive(partyName.orEmpty())))
            },
        )
    }

    private fun configEntry(type: String, label: String, value: JsonPrimitive) = buildJsonObject {
        put("type", JsonPrimitive(type))
        put("label", JsonPrimitive(label))
        put("value", value)
    }

    fun addProvider(provider: ServerProviderInstance) {
        providers.add(provider)
    }

    fun addProviderManifest(manifest: ServerProviderManifest) {
        providerManifests.add(manifest)
    }

    fun getState(playerId: String): PlayerState? {
        val player = players.find { it.playerId == playerId }
        return player?.state
    }

    fun getCurrentlyPlaying(playerId: String): ServerMediaItem? {
        val player = players.find { it.playerId == playerId }
        return if (player != null) {
            queues.find { it.queueId == player.activeSource }?.currentItem?.mediaItem
        } else {
            null
        }
    }

    private val recommendationRowIds = listOf(
        "recently_added_albums" to "Recently added albums",
        "recently_added_tracks" to "Recently added tracks",
        "recently_added_artists" to "Recently added artists",
    )

    private fun recommendationRowItems(itemId: String): List<ServerMediaItem> =
        when (itemId) {
            "recently_added_albums" -> mediaItemStore.query(mediaType = MediaType.ALBUM)
            "recently_added_tracks" -> mediaItemStore.query(mediaType = MediaType.TRACK)
            "recently_added_artists" -> mediaItemStore.query(mediaType = MediaType.ARTIST)
            else -> emptyList()
        }

    private fun findItem(request: Request): ServerMediaItem {
        val itemId = request.getArg("item_id")
        val provider = request.getArg("provider_instance_id_or_domain")
        return mediaItemStore.getItem(itemId, provider)
    }

    private fun filterLibrary(
        request: Request,
        mediaType: MediaType,
    ): List<ServerMediaItem> {
        val query = request.getArgOrNull("search")
        val favoritesOnly = request.getArgOrNull("favorite") == "true"
        return mediaItemStore.query(
            query = query,
            mediaType = mediaType,
            inLibraryOnly = true,
            favoritesOnly = favoritesOnly,
            artistType = request.getArgOrNull("artist_type"),
            genreContentType = request.getArgOrNull("content_type"),
        )
    }

    fun setArtistAudiobooks(artist: ServerMediaItem, vararg audiobooks: ServerMediaItem) {
        mediaItemStore.setArtistAudiobooks(artist, *audiobooks)
    }

    fun setGenreContentType(genre: ServerMediaItem, contentType: String) {
        mediaItemStore.setGenreContentType(genre, contentType)
    }

    fun getQueueForPlayer(player: ServerPlayer): List<ServerMediaItem> {
        return queueItems[player.activeSource]!!.map { it.mediaItem!! }
    }

    fun setPlaylist(playlist: ServerMediaItem, vararg tracks: ServerMediaItem) {
        mediaItemStore.setPlaylist(playlist, *tracks)
    }

    fun setAppearsOn(artist: ServerMediaItem, vararg albums: ServerMediaItem) {
        mediaItemStore.setAppearsOn(artist, *albums)
    }

    /** [releases] holds library albums and external albums, like the server listing. */
    fun setDiscography(artist: ServerMediaItem, vararg releases: ServerMediaItem) {
        mediaItemStore.setDiscography(artist, *releases)
    }

    /** `music/item` answers [resolved] for the external item [external]. */
    fun setExternalItem(external: ServerMediaItem, resolved: ServerMediaItem) {
        mediaItemStore.setExternalItem(external.itemId, resolved)
    }

    fun setTopTracks(artist: ServerMediaItem, vararg tracks: ServerMediaItem) {
        mediaItemStore.setTopTracks(artist, *tracks)
    }

    /** Plays [track] on [player] from the server side, for example when a track ends. */
    fun playOnServer(player: ServerPlayer, track: ServerMediaItem) = runBlocking {
        play(requireNotNull(player.activeSource), listOf(track))
    }

    /** Tells the app that the player with the id of [player] is now [player], for example when it is switched off. */
    fun changeOnServer(player: ServerPlayer) = runBlocking {
        updatePlayer({ it.playerId == player.playerId }) { player }
    }

    /** Appends [track] to the queue of [player] from another client (`enqueue: add`). */
    fun enqueueOnServer(player: ServerPlayer, track: ServerMediaItem) = runBlocking {
        val queueId = requireNotNull(player.activeSource)
        updateQueue(
            queueId,
            queueItems[queueId].orEmpty() + ServerQueueItem(uniqueIdGenerator.nextInt().toString(), track),
        )
    }

    fun setRequestErrors(requestError: Boolean) {
        requestErrors.set(requestError)
    }

    /** What the server answers in `server/hello`, so a reconnect names the server of now. */
    private fun serverInfo() = ServerInfo(
        serverId = serverId,
        serverVersion = "fake",
        schemaVersion = schemaVersion,
        baseUrl = "http://homeassistant.example",
        name = serverName,
    )

    fun setReconnecting(reconnecting: Boolean) {
        if (reconnecting) {
            _sessionState.update {
                when (it) {
                    is SessionState.Connected.Direct -> {
                        SessionState.Reconnecting.Direct(
                            attempt = 1,
                            connectionInfo = it.connectionInfo,
                            connectionData = it.connectionData,
                        )
                    }

                    else -> error("Unhandled SessionState: $it")
                }
            }
        } else {
            _sessionState.update {
                when (it) {
                    is SessionState.Reconnecting.Direct -> {
                        SessionState.Connected.Direct(
                            connectionInfo = it.connectionInfo,
                            connectionData = it.connectionData.copy(
                                serverInfo = serverInfo(),
                                needsServerReauth = true,
                                authProcessState = AuthProcessState.NotStarted,
                            ),
                        )
                    }

                    else -> error("Unhandled SessionState: $it")
                }
            }
        }
    }

    fun setConnectionError(error: Exception?) {
        this.connectionError = error

        if (error != null) {
            _sessionState.value = SessionState.Disconnected.Error(error)
        }
    }

    fun setNetworkAvailable(available: Boolean) {
        if (available) {
            _sessionState.update {
                when (it) {
                    is SessionState.Reconnecting.Direct -> {
                        SessionState.Connected.Direct(
                            connectionInfo = it.connectionInfo,
                            connectionData = it.connectionData,
                        )
                    }

                    else -> error("Unhandled SessionState: $it")
                }
            }
        } else {
            _sessionState.update {
                when (it) {
                    is SessionState.Connected.Direct -> {
                        SessionState.Reconnecting.Direct(
                            attempt = 1,
                            connectionInfo = it.connectionInfo,
                            connectionData = it.connectionData,
                            isOnline = false,
                        )
                    }

                    else -> error("Unhandled SessionState: $it")
                }
            }
        }
    }

    fun setPlayerAudioFormat(player: ServerPlayer, audioFormat: AudioFormat) {
        playerAudioFormats[player.playerId] = audioFormat
    }

    fun setPlayerDspState(player: ServerPlayer, state: String) {
        playerDspStates[player.playerId] = state
    }

    fun setPlayerQuality(player: ServerPlayer, quality: String) {
        playerAudioFidelities[player.playerId] = AudioFidelity(quality = quality)
    }

    private fun ServerMediaItem.enrichLibraryItem(): ServerMediaItem {
        return mediaItemStore.enrichLibraryItem(this)
    }

    private fun List<ServerMediaItem>.enrichLibraryItems(): List<ServerMediaItem> {
        return this.map { mediaItemStore.enrichLibraryItem(it) }
    }
}

private fun answer(request: Request, result: JsonElement): Answer {
    return Answer(
        JsonObject(
            mapOf(
                "message_id" to JsonPrimitive(request.messageId),
                "result" to result,
            ),
        ),
    )
}

/** What a server answers to a command it does not have. */
private fun unknownCommand(request: Request): Answer = Answer(
    buildJsonObject {
        put("message_id", request.messageId)
        put("error_code", 12)
        put("details", "Invalid command: ${request.command}")
    },
)

private inline fun <reified T> answer(request: Request, result: T): Answer {
    return answer(request, myJson.encodeToJsonElement(result))
}

private fun Request.getArg(arg: String): String {
    return getArgOrNull(arg)!!
}

private fun Request.getArgOrNull(arg: String): String? {
    return (args!![arg] as JsonPrimitive?)?.content
}
