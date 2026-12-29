// Position update intervals and debounce values inline-documented at use site.
@file:Suppress("MagicNumber")

package io.music_assistant.client.data

import co.touchlab.kermit.Logger
import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.factory.PlayerFactory
import io.music_assistant.client.data.factory.QueueFactory
import io.music_assistant.client.data.model.client.ImageType
import io.music_assistant.client.data.model.client.Player
import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.client.PlayerFilter
import io.music_assistant.client.data.model.client.PlayerListOptions
import io.music_assistant.client.data.model.client.Queue
import io.music_assistant.client.data.model.client.QueueInfo
import io.music_assistant.client.data.model.client.QueueItems
import io.music_assistant.client.data.model.client.QueueTrack
import io.music_assistant.client.data.model.client.QueueWindow
import io.music_assistant.client.data.model.client.SongTiming
import io.music_assistant.client.data.model.client.advancesOn
import io.music_assistant.client.data.model.client.byId
import io.music_assistant.client.data.model.client.chapterSeekSeconds
import io.music_assistant.client.data.model.client.isBefore
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.LongFormSeekDefaults
import io.music_assistant.client.data.model.client.items.PlayableItem
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.data.model.client.items.image
import io.music_assistant.client.data.model.client.pageable
import io.music_assistant.client.data.model.server.AI_RADIO_DOMAIN
import io.music_assistant.client.data.model.server.AI_RADIO_QUEUE_DJ_SCOPES
import io.music_assistant.client.data.model.server.AI_RADIO_STATIONS_SCOPES
import io.music_assistant.client.data.model.server.DspConfig
import io.music_assistant.client.data.model.server.DspConfigPreset
import io.music_assistant.client.data.model.server.GrantedScopes
import io.music_assistant.client.data.model.server.PlayMediaSupport
import io.music_assistant.client.data.model.server.RefreshItemAccess
import io.music_assistant.client.data.model.server.Scope
import io.music_assistant.client.data.model.server.ServerCoreConfig
import io.music_assistant.client.data.model.server.ServerPlayer
import io.music_assistant.client.data.model.server.ServerQueue
import io.music_assistant.client.data.model.server.ServerQueueItem
import io.music_assistant.client.data.model.server.SleepTimerMode
import io.music_assistant.client.data.model.server.events.MediaItemDeletedEvent
import io.music_assistant.client.data.model.server.events.MediaItemPlayedEvent
import io.music_assistant.client.data.model.server.events.PlayerAddedEvent
import io.music_assistant.client.data.model.server.events.PlayerRemovedEvent
import io.music_assistant.client.data.model.server.events.PlayerUpdatedEvent
import io.music_assistant.client.data.model.server.events.QueueAddedEvent
import io.music_assistant.client.data.model.server.events.QueueItemsUpdatedEvent
import io.music_assistant.client.data.model.server.events.QueueTimeUpdatedEvent
import io.music_assistant.client.data.model.server.events.QueueUpdatedEvent
import io.music_assistant.client.data.model.server.playMediaSupport
import io.music_assistant.client.data.model.server.refreshItemAccess
import io.music_assistant.client.data.model.server.supportsAiRadio
import io.music_assistant.client.data.model.server.supportsDislike
import io.music_assistant.client.data.model.server.supportsExternalItems
import io.music_assistant.client.data.model.server.supportsPlaylistAccess
import io.music_assistant.client.data.model.server.supportsSearchSources
import io.music_assistant.client.data.play.PlayDispatcher
import io.music_assistant.client.data.repository.MediaItemChange
import io.music_assistant.client.data.repository.MediaItemRepository
import io.music_assistant.client.data.repository.ProviderRepository
import io.music_assistant.client.data.repository.QueueItemsStore
import io.music_assistant.client.data.repository.favoriteAfter
import io.music_assistant.client.player.MediaSessionBridge
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.ui.Timings
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.StaleReason
import io.music_assistant.client.ui.compose.common.action.PlayerAction
import io.music_assistant.client.ui.compose.common.action.QueueAction
import io.music_assistant.client.ui.compose.home.QueueDisplayRow
import io.music_assistant.client.utils.AuthProcessState
import io.music_assistant.client.utils.DataConnectionState
import io.music_assistant.client.utils.HasConnectionData
import io.music_assistant.client.utils.SessionOrigin
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.currentTimeMillis
import io.music_assistant.client.utils.origin
import io.music_assistant.client.utils.resultAs
import io.music_assistant.client.utils.resultAsEach
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext

/**
 * Marks the players whose queue has a play request in flight: [localBusyQueueIds] from this
 * app's PlayDispatcher, or the server flag in [serverQueues] for requests from any client.
 * The flag is read from the server queues, not from PlayerData.queueInfo, because the local
 * player's queue info comes from LocalPlayerAdapter and does not carry it.
 */
internal fun List<PlayerData>.withPlayRequestsPending(
    localBusyQueueIds: Set<String>,
    serverQueues: List<QueueInfo>,
): List<PlayerData> {
    val busy = localBusyQueueIds + serverQueues.filter { it.playActionInProgress }.map { it.id }
    return map { it.copy(playRequestPending = it.queueOrPlayerId in busy) }
}

/**
 * The song each queue's radio stream reports, or null; see [PlayerPositionTracker.setSong].
 * Media stamped for another queue item is not that queue's stream.
 */
internal fun radioSongTimings(
    players: List<Player>,
    queues: List<QueueInfo>,
): Map<String, SongTiming?> =
    queues.associate { queue ->
        queue.id to players
            .filter { it.queueId == queue.id }
            .firstNotNullOfOrNull { player ->
                player.currentMedia?.takeIf { it.queueItemId == queue.currentItem?.id }?.songTiming
            }
    }

/**
 * Where each player is in the media of its external source, or null; see
 * [PlayerPositionTracker.setSource]. A queue has its own position.
 */
internal fun externalSourceTimings(players: List<Player>): Map<String, Pair<SongTiming, Boolean>?> =
    players.associate { player ->
        player.sourcePositionKey to player.currentMedia?.timing
            ?.takeIf { player.externalSource != null }
            ?.let { it to player.isPlaying }
    }

/** Preserve newer event/optimistic state when a delayed full snapshot arrives. */
internal fun mergeFullQueueSnapshot(
    retained: List<QueueInfo>,
    incoming: List<QueueInfo>,
): List<QueueInfo> {
    val retainedById = retained.associateBy { it.id }
    return incoming.map { candidate ->
        val current = retainedById[candidate.id]
        if (current != null && candidate.isBefore(current)) current else candidate
    }
}

/** The core controller whose config holds the player-wide settings, `volume_step` among them. */
private const val CORE_DOMAIN_PLAYERS = "players"

@OptIn(FlowPreview::class)
class MainDataSource(
    private val settings: SettingsRepository,
    val apiClient: ServiceClient,
    private val mediaSessionBridge: MediaSessionBridge,
    private val localPlayerController: LocalPlayerAdapter,
    private val playerRequestFactory: PlayerRequestFactory,
    /**
     * Single source of truth for live elapsed-time per queue. Server events
     * write anchors here, play/pause transitions snapshot the interpolated
     * position. All consumers (in-app slider, MediaSession writes for AA +
     * notification, iOS NowPlaying, audiobook chapter logic) read from this
     * tracker — synchronously via [PlayerPositionTracker.effectiveSec] or as
     * a smoothly-ticking flow via [PlayerPositionTracker.observe]. Shared with
     * [PlayerRequestFactory] (and [LocalPlayerAdapter] through it) via DI.
     */
    val positionTracker: PlayerPositionTracker,
    /** Server-synced user preferences, refreshed from `auth/me` and shared by all surfaces. */
    val userPreferences: UserPreferences,
    private val mediaItemRepository: MediaItemRepository,
    private val playerFactory: PlayerFactory,
    private val queueFactory: QueueFactory,
    private val playDispatcher: PlayDispatcher,
    providerRepository: ProviderRepository,
    awayPlayers: AwayPlayers,
) : ItemDetailsMainDataSource, RemoteVolumeTarget, CoroutineScope {
    private val log = Logger.withTag("MainDataSource")

    /** Combined inputs for a [MainDataSource] player-data rebuild. */
    private data class PlayerBuildInputs(
        val players: DataState<List<Player>>,
        val sortedIds: List<String>?,
        val queues: List<QueueInfo>,
        val localData: PlayerData?,
        val favoriteOverrides: Map<String, Boolean?>,
        val busyQueueIds: Set<String>,
        val queueItems: Map<String, QueueItems>,
    )

    /** Local (Sendspin) player lifecycle, state and commands live in the controller. */
    val sendspinState = localPlayerController.playerState

    /** Seconds of audio buffered ahead of the local playhead (buffered-progress indicator). */
    val localBufferedSeconds = localPlayerController.bufferedSeconds

    private val supervisorJob = SupervisorJob()
    override val coroutineContext: CoroutineContext = supervisorJob + Dispatchers.IO

    private val _serverPlayers = MutableStateFlow<DataState<List<Player>>>(DataState.Loading())
    private val _queueInfos = MutableStateFlow<List<QueueInfo>>(emptyList())

    /**
     * The origin of the cached data, or null while nothing is cached. Stale data is reused only
     * by a session of the same origin: a session of another server or user is not a re-connection.
     */
    private var cachedOrigin: SessionOrigin? = null

    /**
     * What the signed-in user may do, from `auth/scopes` and the user's role. Write actions
     * that the user cannot run stay hidden. Fails closed: [GrantedScopes.NONE] until the table
     * arrives, and after a failed fetch.
     */
    private val _grantedScopes = MutableStateFlow(GrantedScopes.NONE)
    override val grantedScopes: StateFlow<GrantedScopes> = _grantedScopes.asStateFlow()

    /**
     * The server's `volume_step` from the core player config (`0` = its adaptive default), read
     * once the scopes allow it. The hardware volume keys show the level a step goes to before the
     * player reports it, so they must step like the server or the shown level is wrong for a moment.
     */
    private val _volumeStep = MutableStateFlow(0)
    override val volumeStep: StateFlow<Int> = _volumeStep.asStateFlow()

    /**
     * Whether the optional `ai_radio` plugin is loaded and the server plays shows as Radio items
     * ([supportsAiRadio]). Follows the provider list, so enabling or removing the plugin shows at
     * once. Fails closed: false until the list arrives, and after a failed fetch.
     */
    private val aiRadioSupported: Flow<Boolean> =
        combine(providerRepository.providers, apiClient.sessionState) { providers, session ->
            providers.dataOrNull.orEmpty().any { it.domain == AI_RADIO_DOMAIN && it.available } &&
                    supportsAiRadio((session as? HasConnectionData)?.serverInfo?.schemaVersion)
        }

    /**
     * Whether the AI Radio stations may be offered: [aiRadioSupported] AND the role grants every
     * scope in [AI_RADIO_STATIONS_SCOPES]. Gating on the plugin alone would render a Library
     * section where every tap fails.
     */
    val aiRadioAvailable: StateFlow<Boolean> =
        combine(aiRadioSupported, _grantedScopes) { supported, scopes ->
            supported && scopes.hasAll(AI_RADIO_STATIONS_SCOPES)
        }.stateIn(this, SharingStarted.Eagerly, false)

    /**
     * Whether the queue DJ menu may be offered: [aiRadioSupported] AND the role grants every
     * scope in [AI_RADIO_QUEUE_DJ_SCOPES]. Independent of [aiRadioAvailable], which needs other
     * scopes.
     */
    val aiRadioQueueDjAvailable: StateFlow<Boolean> =
        combine(aiRadioSupported, _grantedScopes) { supported, scopes ->
            supported && scopes.hasAll(AI_RADIO_QUEUE_DJ_SCOPES)
        }.stateIn(this, SharingStarted.Eagerly, false)

    /** The `music/refresh_item` actions of the user ([refreshItemAccess]). Fails closed with [grantedScopes]. */
    override val refreshItemAccess: StateFlow<RefreshItemAccess> =
        combine(apiClient.sessionState, _grantedScopes) { session, scopes ->
            refreshItemAccess(scopes, (session as? HasConnectionData)?.serverInfo?.schemaVersion)
        }.stateIn(this, SharingStarted.Eagerly, RefreshItemAccess.NONE)

    /** Whether the server keeps a dislike ([supportsDislike]). False while no session is up. */
    val dislikeSupported: StateFlow<Boolean> =
        apiClient.sessionState
            .map { supportsDislike((it as? HasConnectionData)?.serverInfo?.schemaVersion) }
            .stateIn(this, SharingStarted.Eagerly, false)

    /** Whether a playlist carries its access record ([supportsPlaylistAccess]). False while no session is up. */
    override val playlistAccessSupported: StateFlow<Boolean> =
        apiClient.sessionState
            .map { supportsPlaylistAccess((it as? HasConnectionData)?.serverInfo?.schemaVersion) }
            .stateIn(this, SharingStarted.Eagerly, false)

    /** Whether the server looks up an external item ([supportsExternalItems]). False while no session is up. */
    override val externalItemsSupported: StateFlow<Boolean> =
        apiClient.sessionState
            .map { supportsExternalItems((it as? HasConnectionData)?.serverInfo?.schemaVersion) }
            .stateIn(this, SharingStarted.Eagerly, false)

    /** Whether `music/search` takes `providers` ([supportsSearchSources]). False while no session is up. */
    val searchSourcesSupported: StateFlow<Boolean> =
        apiClient.sessionState
            .map { supportsSearchSources((it as? HasConnectionData)?.serverInfo?.schemaVersion) }
            .stateIn(this, SharingStarted.Eagerly, false)

    /** The optional `play_media` flags of the server ([playMediaSupport]). None while no session is up. */
    override val playMediaSupport: StateFlow<PlayMediaSupport> =
        apiClient.sessionState
            .map { playMediaSupport((it as? HasConnectionData)?.serverInfo?.schemaVersion) }
            .stateIn(this, SharingStarted.Eagerly, PlayMediaSupport.NONE)

    /** The play actions of the server, read once per connection. */
    private val _playActions = MutableStateFlow(PlayActions())

    /** What a tap on a list item does: the user's click actions and the server's play actions. */
    val tapSettings: StateFlow<TapSettings> =
        combine(userPreferences.clickActions, _grantedScopes, _playActions, TapSettings::of)
            .stateIn(
                this,
                SharingStarted.Eagerly,
                TapSettings.of(userPreferences.clickActions.value, _grantedScopes.value, _playActions.value),
            )

    /**
     * Authoritative favorite state per track, keyed by [favKey]. The server's
     * queue payload reports a stale `favorite` for the now-playing track (it
     * lags behind, indefinitely, after a toggle), so it cannot be trusted.
     * This overlay is written optimistically on user toggle and reconciled by
     * the reliable server item changes ([MediaItemChange]), then re-applied on every rebuild in
     * [buildPlayerDataList] so queue updates can't clobber it. A key with a null value is an
     * override to "no choice".
     */
    private val _favoriteOverrides = MutableStateFlow<Map<String, Boolean?>>(emptyMap())

    private val _playersData = MutableStateFlow<DataState<List<PlayerData>>>(DataState.Loading())
    val playersData = _playersData.asStateFlow()

    /**
     * The loaded pages of every queue. The queue list names the rows it shows, and the system
     * media surfaces keep a window around the current item (see [QueueWindow.system]).
     */
    private val queueItemsStore = QueueItemsStore(this, ::fetchQueuePage)

    private suspend fun fetchQueuePage(queueId: String, offset: Int, limit: Int): List<QueueTrack>? =
        apiClient.sendRequest(Request.Queue.items(queueId, limit = limit, offset = offset))
            .resultAs<List<ServerQueueItem>>()
            ?.let(queueFactory::createTrackList)

    /** The owners of the standing windows of the system media surfaces in [queueItemsStore]. */
    private enum class SystemWindow { LOCAL_PLAYER, NOW_PLAYING }

    /** A queue list shows the rows of [window], or nothing when it is null. [owner] is the list. */
    fun setQueueWindow(owner: Any, window: QueueWindow?) = queueItemsStore.setWindow(owner, window)

    // Overlay the loaded queue items and the optimistic favorite override onto the local
    // player, exactly as [buildPlayerDataList] does for `_playersData`. Without this, the
    // Android-Auto host path (which sources `localPlayer`, not `_playersData`) never sees the
    // override and the heart only flips after a real server update.
    val localPlayer: StateFlow<PlayerData?> =
        combine(
            localPlayerController.localPlayerData,
            _favoriteOverrides,
            queueItemsStore.items,
        ) { data, overrides, queueItems ->
            data?.let { applyFavoriteOverride(it.withQueueItems(queueItems), overrides) }
        }.stateIn(this, SharingStarted.Eagerly, null)

    /** Local player paired with the chapter every system-media channel presents. */
    private val localPlayerPresentation =
        localPlayer.withPresentationChapter(userPreferences, positionTracker) { it }

    /**
     * Local system-media metadata; chapter presentation re-emits at boundaries
     * because no server event announces the duration/album change.
     */
    val nowPlayingTrack: StateFlow<NowPlayingTrack?> =
        localPlayerPresentation
            .map {
                buildNowPlayingTrack(
                    playerData = it.value,
                    currentChapter = it.chapter,
                    chapterNavigationEnabled = userPreferences.isChapterProgressEnabled,
                )
            }
            .distinctUntilChanged()
            .stateIn(this, SharingStarted.Eagerly, null)

    /**
     * Local transport anchors carry content identity for cross-channel correlation.
     * Track and transport have no ordering guarantee; no-track states remain null.
     */
    val nowPlayingTransport: StateFlow<NowPlayingTransport?> =
        localPlayerPresentation
            .withNowPlayingTransport(positionTracker)
            .stateIn(this, SharingStarted.Eagerly, null)

    /** Queue modes and their shared availability gate for system-media controls. */
    val nowPlayingModes: StateFlow<NowPlayingModes?> =
        localPlayer
            .map(::buildNowPlayingModes)
            .distinctUntilChanged()
            .stateIn(this, SharingStarted.Eagerly, null)

    /** The like button of the local current item for the system media UI (CarPlay). */
    val nowPlayingLike: StateFlow<NowPlayingLike> =
        combine(localPlayer, grantedScopes, ::nowPlayingLikeOf)
            .distinctUntilChanged()
            .stateIn(this, SharingStarted.Eagerly, NowPlayingLike.UNAVAILABLE)

    private fun nowPlayingLikeOf(data: PlayerData?, scopes: GrantedScopes): NowPlayingLike =
        buildNowPlayingLike(
            playerData = data,
            canEditLibrary = scopes.canEditLibrary,
            canFavoriteOnAir = data?.let(::canFavoriteCurrentlyPlaying) == true,
        )

    /**
     * A tap on the like button of [nowPlayingLike]. Reads the state again from the
     * current local player, so the action always matches the item that plays now.
     */
    fun toggleNowPlayingLike() {
        val data = localPlayer.value ?: return
        when (nowPlayingLikeOf(data, grantedScopes.value)) {
            NowPlayingLike.LIKED, NowPlayingLike.NOT_LIKED ->
                (data.queueInfo?.currentItem?.track as? AppMediaItem)?.let(::toggleFavorite)

            NowPlayingLike.ON_AIR -> launch {
                favoriteCurrentlyPlaying(data).onFailure { log.w(it) { "On-air favorite failed" } }
            }

            NowPlayingLike.UNAVAILABLE -> Unit
        }
    }

    /**
     * What the player lists leave out: the grouped players, unless the user lists them, and the
     * players outside the `player_filter` of the user, unless the user shows them. Away from home,
     * every player but the local one ([AwayPlayers]).
     */
    val playerListOptions: StateFlow<PlayerListOptions> =
        combine(
            userPreferences.showGroupedPlayers,
            userPreferences.playerFilter,
            settings.showFilteredPlayers,
            awayPlayers.mode,
        ) { showGrouped, filterIds, showFiltered, awayMode ->
            PlayerListOptions(
                showGrouped = showGrouped,
                filter = PlayerFilter(filterIds.takeUnless { showFiltered }.orEmpty()),
                localOnly = awayMode == AwayPlayersMode.LOCAL_ONLY,
            )
        }.stateIn(this, SharingStarted.Eagerly, PlayerListOptions())

    /**
     * The players the pager shows. An unreachable player is only listed dimmed: its stale queue
     * or "playing" state must not keep the media service, the notification or the Wi-Fi lock.
     * The exception is the local player away from home, so those consumers check that too.
     */
    val displayedPlayers: StateFlow<List<PlayerData>> =
        playersData
            .mapNotNull { it as? DataState.Data<List<PlayerData>> }
            .combine(playerListOptions) { state, options -> state.data.pageable(options) }
            .stateIn(this, SharingStarted.Eagerly, emptyList())

    /**
     * The players that a shortcut can name: [displayedPlayers] without the away filter. A shortcut
     * names its player on purpose, and the user can make it or run it away from home.
     */
    val shortcutPlayers: StateFlow<List<PlayerData>> =
        playersData
            .mapNotNull { it as? DataState.Data<List<PlayerData>> }
            .combine(playerListOptions) { state, options -> state.data.pageable(options.copy(localOnly = false)) }
            .stateIn(this, SharingStarted.Eagerly, emptyList())

    /**
     * Persisted user choice of the server of [cachedOrigin]. Loaded when a session gets
     * another origin and written only by [selectPlayer]; the persistence collector in [init]
     * mirrors non-null values into [SettingsRepository.setLastSelectedPlayerId] for the next
     * session on that server.
     */
    private val _userSelectedPlayerId = MutableStateFlow<String?>(null)

    /**
     * Effective selection consumed by the rest of the data source and UI.
     * Derived from the current player list and the user choice via
     * [resolveSelectedPlayerId] — pure function, re-evaluated on every
     * input change. No state machine pushes a fallback into the upstream
     * flow; the resolver computes it on the fly.
     */
    private val _selectedPlayerId: StateFlow<String?> =
        combine(
            _playersData,
            _userSelectedPlayerId,
            playerListOptions,
        ) { playersDataState, user, options ->
            val players = (playersDataState as? DataState.Data)?.data.orEmpty()
            resolveSelectedPlayerId(
                visiblePlayerIds = players.pageable(options).map { it.playerId },
                userChoice = user,
                userChoiceLeader = user?.let { players.byId(it) }?.player?.leaderId,
            )
        }.stateIn(this, SharingStarted.Eagerly, null)

    /**
     * Public view of the effective selection. Consumers that pair it with a player list
     * must resolve the index against that same list, not read [selectedPlayerIndex].
     */
    val selectedPlayerId: StateFlow<String?> = _selectedPlayerId

    val selectedPlayerIndex = combine(_playersData, _selectedPlayerId) { listState, selectedId ->
        selectedId?.let { id ->
            (listState as? DataState.Data)?.data?.indexOfFirst { it.playerId == id }
                ?.takeIf { it >= 0 }
        }
    }.stateIn(this, SharingStarted.Eagerly, null)

    override val selectedPlayer: PlayerData?
        get() = _selectedPlayerId.value?.let { id -> (_playersData.value as? DataState.Data)?.data?.byId(id) }

    override val selectedPlayerFlow: Flow<PlayerData?> =
        combine(playersData, selectedPlayerId) { listState, selectedId ->
            selectedId?.let { id -> (listState as? DataState.Data)?.data?.byId(id) }
        }

    override fun observePosition(queueId: String): Flow<Double> = positionTracker.observe(queueId)

    // --- Canonical media-session "now playing" source ---
    // Single source of truth for what the MediaSession / notification presents,
    // consumed by the Android SharedMediaSessionManager (the sole session writer)
    // and its transport callback. See [isSessionEligible] for who qualifies. Built from the
    // pager players, because [selectPlayer] resolves against them: a player without a page
    // (grouped, or outside the player filter) would send the switch back to the first page.
    private val sessionPlayers: StateFlow<List<PlayerData>> =
        displayedPlayers
            .map { list -> list.filter(::isSessionEligible) }
            .stateIn(this, SharingStarted.Eagerly, emptyList())

    val sessionMultiplePlayers: StateFlow<Boolean> =
        sessionPlayers.map { it.size > 1 }.stateIn(this, SharingStarted.Eagerly, false)

    /**
     * The player the media session currently presents: the user-selected one when
     * it is session-eligible, else the first playing player, else the first eligible.
     * Unifies notification + in-app selection on [selectedPlayer] — no separate index.
     */
    val nowPlayingPlayer: StateFlow<PlayerData?> =
        combine(sessionPlayers, _selectedPlayerId) { session, selectedId ->
            session.firstOrNull { it.playerId == selectedId }
                ?: session.firstOrNull { it.player.isPlaying }
                ?: session.firstOrNull()
        }.stateIn(this, SharingStarted.Eagerly, null)

    /** Cycle the session to the next eligible player (notification "switch player" action). */
    fun switchSessionPlayer() {
        val list = sessionPlayers.value
        if (list.size <= 1) return
        val currentId = nowPlayingPlayer.value?.playerId
        val idx = list.indexOfFirst { it.playerId == currentId }.takeIf { it >= 0 } ?: 0
        selectPlayer(list[(idx + 1) % list.size].player)
    }

    /** Point the session at the first playing eligible player. Returns false if none plays. */
    fun focusPlayingSessionPlayer(): Boolean {
        val playing = sessionPlayers.value.firstOrNull { it.player.isPlaying } ?: return false
        selectPlayer(playing.player)
        return true
    }

    private var watchJob: Job? = null
    private var updateJob: Job? = null

    init {
        mediaSessionBridge.setLongFormSeekIntervals(
            LongFormSeekDefaults.BACK_SECONDS,
            LongFormSeekDefaults.FORWARD_SECONDS,
        )

        // The server sends no event for a preference change, so a change from the web reaches
        // the app on the next foreground. A session that reconnects re-reads them on connect.
        // The volume step can change in the server settings the same way, and a stale step shows
        // a level that the server then corrects.
        launch {
            apiClient.foregroundEvents
                .filter { apiClient.isReadyForCommands.value }
                .collect {
                    updateUserPreferences()
                    updateVolumeStep(_grantedScopes.value)
                }
        }

        // Re-fetch server players/queues after Sendspin registers (state → Ready).
        launch {
            localPlayerController.needsServerRefresh.collect { updatePlayersAndQueues() }
        }

        // Mirror optimistic-bump stamps into `_queueInfos` so the gate sees them.
        launch {
            localPlayerController.optimisticQueueChanges.collect { queueInfo ->
                _queueInfos.update { value ->
                    if (value.any { it.id == queueInfo.id }) {
                        value.map { if (it.id == queueInfo.id) queueInfo else it }
                    } else {
                        value + queueInfo
                    }
                }
            }
        }

        // Mirror play state into the tracker. setPlaying snapshots the
        // interpolated position on transitions so pause/resume don't fold
        // pause-duration into the next forward step. Cheap dedup inside.
        launch {
            playersData
                .mapNotNull { (it as? DataState.Data)?.data }
                .collect { list ->
                    list.forEach { pd ->
                        pd.positionKey?.let { key ->
                            positionTracker.setPlaying(key, pd.positionAdvances)
                        }
                    }
                }
        }

        launch {
            combine(
                _serverPlayers,
                settings.playersSorting,
                _queueInfos,
                localPlayerController.localPlayerData,
                combine(_favoriteOverrides, playDispatcher.busyQueueIds, queueItemsStore.items, ::Triple),
            ) { players, sortedIds, queues, localData, (favOverrides, busyQueueIds, queueItems) ->
                PlayerBuildInputs(players, sortedIds, queues, localData, favOverrides, busyQueueIds, queueItems)
            }
                .debounce(Timings.EVENT_DEBOUNCE) // Small debounce to batch rapid updates, but don't delay initial load
                .collect { input ->
                    // Before the players publish, so every reader of a new song also reads its position.
                    input.players.dataOrNull?.let { radioSongTimings(it, input.queues) }
                        ?.forEach { (queueId, timing) -> positionTracker.setSong(queueId, timing) }
                    input.players.dataOrNull?.let(::externalSourceTimings)?.forEach { (key, report) ->
                        positionTracker.setSource(key, report?.first, isPlaying = report?.second == true)
                    }
                    _playersData.update { oldValues ->
                        fun build(serverPlayers: List<Player>) = DataState.Data(
                            buildPlayerDataList(
                                serverPlayers,
                                input.sortedIds,
                                input.queues,
                                input.localData,
                                input.favoriteOverrides,
                                input.busyQueueIds,
                                input.queueItems,
                                oldValues,
                            ),
                        )
                        when (val players = input.players) {
                            is DataState.Error -> DataState.Error()
                            is DataState.Loading -> DataState.Loading()
                            is DataState.NoData -> DataState.NoData()
                            is DataState.Data -> build(players.data)
                            // Stale server players stay as they were, but the list keeps tracking the
                            // local player: it works offline, and its optimistic changes must show.
                            is DataState.Stale -> build(players.data)
                        }
                    }
                }
        }
        launch {
            // A server info refresh (`core_state_updated`) makes a new state of the same session.
            // A re-subscribe would lose the events of the gap, so only a change of the connection,
            // the auth step or the token counts.
            apiClient.sessionState.distinctUntilChangedBy(::sessionKey).collect { sessionState ->
                log.i { "SessionState changed: ${sessionState::class.simpleName}" }

                when (sessionState) {
                    is SessionState.Connected -> {
                        // Start watching events (cancel old job if exists to avoid duplicates)
                        watchJob?.cancel()
                        watchJob = watchApiEvents()

                        if (sessionState.dataConnectionState is DataConnectionState.Authenticated) {
                            val origin = sessionState.origin()
                            if (cachedOrigin != null && origin != cachedOrigin) {
                                log.i { "Session origin changed - dropping the cached data" }
                                clearAllData()
                            }
                            if (origin != cachedOrigin) {
                                // The player choice belongs to the server, so the new one starts from its own.
                                _userSelectedPlayerId.value = origin?.let { settings.getLastSelectedPlayerId(it.serverId) }
                            }
                            cachedOrigin = origin
                            when (val currentState = _serverPlayers.value) {
                                is DataState.Stale -> {
                                    log.i { "Recovering from ${currentState.reason} stale state" }

                                    when (currentState.reason) {
                                        StaleReason.RECONNECTING -> {
                                            // Brief disconnection: show the cached data at once, so
                                            // the UI does not blink, and re-fetch it, because the
                                            // server does not replay the events of the gap (a track
                                            // change, for example). The merge keeps newer event data.
                                            // This branch only runs when dataConnectionState is
                                            // already Authenticated; if a reconnect requires re-auth,
                                            // the else branch below preserves Stale data until
                                            // AuthenticationManager finishes re-authorizing.
                                            log.i { "Seamless recovery - reusing cached data" }
                                            _serverPlayers.update {
                                                DataState.Data(currentState.data)
                                            }
                                            updatePlayersAndQueues()
                                            // The session also drops while the app is in the
                                            // background: the foreground event is filtered out then,
                                            // because the state is still Disconnected.Backgrounded when
                                            // it arrives and `resume` starts the reconnect afterwards.
                                            // The re-read of the preferences and the volume step has to
                                            // happen here instead. The scopes survive a seamless
                                            // reconnect, so the last known step is refreshed too.
                                            updateUserPreferences()
                                            // Not inline: this branch runs on a flaky link, and a
                                            // request that sits for its 10 s timeout would keep the
                                            // collector from handling the next state change.
                                            launch { updateVolumeStep(_grantedScopes.value) }

                                            // Sendspin reinit: WebRTC sendspin auth is inherited
                                            // from the data channel itself, not JSON-RPC auth state,
                                            // so it must be re-driven independently of the main
                                            // connection's auth lifecycle.

                                            // Drain any commands queued while disconnected
                                        }

                                        StaleReason.PERSISTENT_ERROR -> {
                                            // Long disconnection - fetch fresh data
                                            log.i { "Recovery from persistent error - fetching fresh data" }
                                            _serverPlayers.update {
                                                DataState.Data(currentState.data)
                                            }
                                            updateUserPreferences()
                                            updateAccess()
                                            updatePlayersAndQueues()
                                        }
                                    }
                                }

                                is DataState.Data -> {
                                    // Already have data (shouldn't happen, but handle gracefully)
                                    log.w { "Connected while already in Data state - refreshing anyway" }
                                    updateUserPreferences()
                                    updateAccess()
                                    updatePlayersAndQueues()
                                    // Safety net: reinit Sendspin if it's not already connected.
                                    // Factory detects channel freshness from the DataChannelWrapper
                                    // identity, so no manual reset needed here.
                                }

                                is DataState.Loading, is DataState.NoData, is DataState.Error -> {
                                    // Fresh connection or error recovery - show loading
                                    _serverPlayers.update { DataState.Loading() }
                                    updateUserPreferences()
                                    updateAccess()
                                    updatePlayersAndQueues()
                                }
                            }
                        } else {
                            // Not authenticated yet
                            val connState = sessionState.dataConnectionState
                            val isTerminalAuthFailure =
                                connState is DataConnectionState.AwaitingAuth &&
                                        (
                                                connState.authProcessState is AuthProcessState.LoggedOut ||
                                                        connState.authProcessState is AuthProcessState.Failed
                                                )

                            if (isTerminalAuthFailure) {
                                // Auth permanently failed — stop everything
                                clearAllData()
                            } else {
                                // Transient: AwaitingServerInfo or auth in progress.
                                // Keep sendspin alive — it will be reinitialized when auth completes.
                                // Preserve stale data so reconnection recovery works.
                                if (_serverPlayers.value !is DataState.Stale) {
                                    clearAllData()
                                }
                            }
                            updateJob?.cancel()
                            updateJob = null
                            watchJob?.cancel()
                            watchJob = null
                        }
                    }

                    is SessionState.Reconnecting -> {
                        when (val currentState = _serverPlayers.value) {
                            is DataState.Data -> {
                                // Transition to Stale(RECONNECTING) - preserve data
                                log.i { "Data → Stale(RECONNECTING): preserving ${(currentState.data as? List<*>)?.size ?: 0} players" }
                                _serverPlayers.update {
                                    DataState.Stale(
                                        data = currentState.data,
                                        disconnectedAt = currentTimeMillis(),
                                        reason = StaleReason.RECONNECTING,
                                    )
                                }
                            }

                            is DataState.Stale -> {
                                // Already stale - update reason if needed, preserve original disconnectedAt
                                if (currentState.reason != StaleReason.RECONNECTING) {
                                    log.i { "Stale(${currentState.reason}) → Stale(RECONNECTING)" }
                                    _serverPlayers.update {
                                        DataState.Stale(
                                            data = currentState.data,
                                            disconnectedAt = currentState.disconnectedAt,  // KEEP ORIGINAL
                                            reason = StaleReason.RECONNECTING,
                                        )
                                    }
                                }
                                // else: already Stale(RECONNECTING), do nothing
                            }

                            is DataState.Loading, is DataState.NoData, is DataState.Error -> {
                                // No data to preserve - stay in current state
                                log.i { "Reconnecting with no data to preserve (state: ${currentState::class.simpleName})" }
                            }
                        }

                        // KEEP: Sendspin alive, jobs running, position tracking active
                        // watchJob will be idle (no events from disconnected WebSocket)
                        // updateJob keeps running for position calculations
                    }

                    SessionState.Connecting -> {
                        log.i { "Connecting - stopping Sendspin" }
                        updateJob?.cancel()
                        updateJob = null
                        watchJob?.cancel()
                        watchJob = null
                        // Preserve stale data (e.g. reconnecting from backgrounded state)
                        // so the player list stays visible instead of showing "Loading players"
                        when (val current = _serverPlayers.value) {
                            is DataState.Data -> _serverPlayers.update {
                                DataState.Stale(
                                    current.data,
                                    currentTimeMillis(),
                                    StaleReason.RECONNECTING,
                                )
                            }

                            is DataState.Stale -> {} // Already stale, keep as is
                            else -> _serverPlayers.update { DataState.Loading() }
                        }
                    }

                    is SessionState.Disconnected -> {
                        when (sessionState) {
                            SessionState.Disconnected.ByUser -> {
                                // Intentional logout - clear everything
                                log.i { "Disconnected by user - clearing all data" }
                                clearAllData()
                                updateJob?.cancel()
                                updateJob = null
                                watchJob?.cancel()
                                watchJob = null
                            }

                            is SessionState.Disconnected.Error -> {
                                // Persistent error after max reconnect attempts
                                when (val currentState = _serverPlayers.value) {
                                    is DataState.Data, is DataState.Stale -> {
                                        // Preserve data as Stale(PERSISTENT_ERROR)
                                        val data = when (currentState) {
                                            is DataState.Data -> currentState.data
                                            is DataState.Stale -> currentState.data
                                        }
                                        val originalDisconnectedAt =
                                            (currentState as? DataState.Stale)?.disconnectedAt
                                                ?: currentTimeMillis()

                                        val staleCount = (data as? List<*>)?.size ?: 0
                                        log.w { "Persistent connection error - preserving $staleCount players as stale" }
                                        _serverPlayers.update {
                                            DataState.Stale(
                                                data = data,
                                                disconnectedAt = originalDisconnectedAt,  // Preserve original
                                                reason = StaleReason.PERSISTENT_ERROR,
                                            )
                                        }

                                        // Stop Sendspin (can't stream without connection)
                                    }

                                    is DataState.Loading, is DataState.NoData, is DataState.Error -> {
                                        // No data to preserve - transition to NoData
                                        log.w { "Persistent error with no data to preserve" }
                                        _serverPlayers.update { DataState.NoData() }
                                        _queueInfos.update { emptyList() }
                                    }
                                }

                                // Cancel jobs (no point running without connection)
                                updateJob?.cancel()
                                updateJob = null
                                watchJob?.cancel()
                                watchJob = null
                            }

                            SessionState.Disconnected.Backgrounded -> {
                                // App backgrounded — preserve data for instant foreground reconnect
                                when (val currentState = _serverPlayers.value) {
                                    is DataState.Data -> {
                                        log.i { "Backgrounded — preserving ${currentState.data.size} players as Stale(RECONNECTING)" }
                                        _serverPlayers.update {
                                            DataState.Stale(
                                                data = currentState.data,
                                                disconnectedAt = currentTimeMillis(),
                                                reason = StaleReason.RECONNECTING,
                                            )
                                        }
                                    }

                                    is DataState.Stale -> {
                                        log.i { "Backgrounded — already stale, keeping data" }
                                    }

                                    else -> {
                                        log.i { "Backgrounded with no data to preserve" }
                                    }
                                }

                                updateJob?.cancel()
                                updateJob = null
                                watchJob?.cancel()
                                watchJob = null
                            }

                            SessionState.Disconnected.Initial, SessionState.Disconnected.NoServerData -> {
                                // App startup or no server configured - clear all
                                log.i { "Disconnected (${sessionState::class.simpleName}) - clearing data" }
                                clearAllData()
                                updateJob?.cancel()
                                updateJob = null
                                watchJob?.cancel()
                                watchJob = null
                            }
                        }
                    }
                }
            }
        }
        launch {
            // Persist user-driven selection so it survives app restarts.
            // Only [selectPlayer] writes the upstream flow, so this captures
            // explicit picks. Nulls are filtered out because clearing the
            // persisted value isn't a product requirement and rarely the
            // user's intent.
            _userSelectedPlayerId
                .filterNotNull()
                .distinctUntilChanged()
                .collect { id -> cachedOrigin?.let { settings.setLastSelectedPlayerId(it.serverId, id) } }
        }
        // Away from home the local player is the user's choice, not a fallback, so it stays
        // selected when the user comes home. A deep link cannot leave another choice behind.
        launch {
            combine(_playersData, playerListOptions, _userSelectedPlayerId) { players, options, choice ->
                players.dataOrNull
                    ?.takeIf { options.localOnly }
                    ?.firstOrNull { it.isLocal }
                    ?.player
                    // The id is empty until the player connects for the first time.
                    ?.takeIf { it.id.isNotEmpty() && it.id != choice }
            }.filterNotNull().collect(::selectPlayer)
        }
        // The system media surfaces (the media session, Android Auto, CarPlay) show a window
        // around the current item of the local player and of the now-playing player. The
        // window follows the current item, so the next items are loaded before they play.
        launch {
            localPlayer.map { it?.queueInfo?.let(QueueWindow::system) }
                .distinctUntilChanged()
                .collect { queueItemsStore.setWindow(SystemWindow.LOCAL_PLAYER, it) }
        }
        launch {
            nowPlayingPlayer.map { it?.queueInfo?.let(QueueWindow::system) }
                .distinctUntilChanged()
                .collect { queueItemsStore.setWindow(SystemWindow.NOW_PLAYING, it) }
        }

        // Watch for Sendspin settings changes
        launch {
            settings.sendspinEnabled.collect { enabled ->
                if (apiClient.sessionState.value is SessionState.Connected) {
                    if (enabled) {
                        // Inject synthetic player immediately so UI reflects the change
                        // before Sendspin fully connects and server confirms the player
                        localPlayerController.onInitialPlayersReceived(hasLocalPlayer = false)
                    } else {
                        // User turned Sendspin off — the local player is gone for good.
                        // stop() no longer resets it (transient teardowns must preserve
                        // a queued resume), so clear it explicitly here.
                        localPlayerController.clearState()
                    }
                }
            }
        }

        // Arms `hasActivePlayback` so backgrounding doesn't tear down the session while the
        // local player plays, or while a local pause still waits for the server to confirm it
        // (goodbye=shutdown → audio stops, server cold-resumes). Driven off the adapter's logical
        // state, which survives the transient transport blip — unlike the Sendspin sync state.
        launch {
            localPlayerController.wantsSession
                .collect { if (it) apiClient.onPlaybackActive() else apiClient.onPlaybackInactive() }
        }
    }

    /** The local player is addressed by its player id or by its queue id; see [LocalPlayerAdapter.ownsQueue]. */
    private fun isLocalQueue(queueOrPlayerId: String): Boolean =
        localPlayerController.ownsQueue(queueOrPlayerId)

    /**
     * Build the merged player data list for [_playersData].
     * Local player uses repository state (single source of truth); others built from server data.
     */
    private fun buildPlayerDataList(
        serverPlayers: List<Player>,
        sortedIds: List<String>?,
        queues: List<QueueInfo>,
        localData: PlayerData?,
        favoriteOverrides: Map<String, Boolean?>,
        busyQueueIds: Set<String>,
        queueItems: Map<String, QueueItems>,
        oldValues: DataState<List<PlayerData>>,
    ): List<PlayerData> {
        val merged = mergePlayerDataList(
            localPlayerId = settings.sendspinEffectivePlayerId.value,
            serverPlayers = serverPlayers,
            sortedIds = sortedIds,
            queues = queues,
            localData = localData,
            oldPlayers = (oldValues as? DataState.Data)?.data.orEmpty(),
            queueItems = queueItems,
        )
        // Fill any null now-playing artwork from the queue track, then re-apply favorite
        // overrides last so the stale queue payload can't win. The two patches are
        // independent (currentMedia vs queue.currentItem.track.favorite), so order is free.
        return merged
            .map { applyNowPlayingArtwork(it) }
            .withPlayRequestsPending(busyQueueIds, queues)
            .let { list ->
                if (favoriteOverrides.isEmpty()) {
                    list
                } else {
                    list.map { applyFavoriteOverride(it, favoriteOverrides) }
                }
            }
    }

    /**
     * Fill a null now-playing [PlayerMedia.imageUrl] from the queue's current-item track
     * artwork. The server sometimes omits the image on the player media payload while the
     * track still carries metadata images; without this the player cover, compact bar and
     * media notification go blank even though the queue row shows art. No-op for the local
     * player (its imageUrl is already set from the track in `LocalPlayerAdapter`).
     */
    private fun applyNowPlayingArtwork(playerData: PlayerData): PlayerData {
        val media = playerData.player.currentMedia ?: return playerData
        if (media.imageUrl != null) return playerData
        val currentItem = (playerData.queue as? DataState.Data)?.data?.info?.currentItem
            ?: return playerData
        if (currentItem.id != media.queueItemId) return playerData // guard track transitions
        val url = currentItem.track.image(ImageType.THUMB)?.url ?: return playerData
        return playerData.copy(
            player = playerData.player.copy(currentMedia = media.copy(imageUrl = url)),
        )
    }

    /** Stable per-track key for [_favoriteOverrides]. */
    private fun favKey(item: AppMediaItem): String =
        item.uri ?: "${item.provider}:${item.itemId}"

    /**
     * Optimistically set the favorite flag for [item] in [_favoriteOverrides]. Null is
     * "no choice". Triggers a [_playersData] rebuild via the combine so the now-playing
     * heart updates immediately.
     */
    fun setFavoriteOverride(item: AppMediaItem, favorite: Boolean?) {
        _favoriteOverrides.update { it + (favKey(item) to favorite) }
    }

    /**
     * Canonical favorite write for [item]: true is a like, false is a dislike ([dislikeSupported]
     * only), null clears the choice. Optimistically sets the override (the server's queue
     * payload reports a stale `favorite`), fires the request, and rolls the override back if
     * the server rejects it. Reconciled later by the server item changes ([MediaItemChange]).
     */
    fun setFavorite(item: AppMediaItem, favorite: Boolean?) {
        launch {
            val request = when (favorite) {
                true -> Request.Library.addFavorite(item.mediaUri ?: return@launch)
                false -> Request.Library.setFavorite(item.mediaUri ?: return@launch, false)
                null -> when (val clear = favoriteClear(item, dislikeSupported.value) { apiClient.sendRequest(it) }) {
                    is FavoriteClear.Send -> clear.request
                    FavoriteClear.NothingStored -> null
                    FavoriteClear.Unavailable -> return@launch
                }
            }
            setFavoriteOverride(item, favorite)
            val answer = apiClient.sendRequest(request ?: return@launch).getOrNull()
            if (answer == null || answer.isError) setFavoriteOverride(item, item.favorite)
        }
    }

    /**
     * Like toggle for [item], for the surfaces with one heart button (the media-session
     * favorite action and the player on servers without dislike). A dislike toggles to a like.
     */
    fun toggleFavorite(item: AppMediaItem) =
        setFavorite(item, if (item.favorite == true) null else true)

    /**
     * True when [playerData] has a real on-air stream song the connected server can
     * resolve to a favouritable item. Gates the stream-favourite heart on both the
     * media session and the in-app player, and guards [favoriteCurrentlyPlaying].
     */
    fun canFavoriteCurrentlyPlaying(playerData: PlayerData): Boolean =
        playerData.canFavoriteCurrentlyPlaying(
            (apiClient.sessionState.value as? HasConnectionData)?.serverInfo?.schemaVersion,
        )

    /**
     * Favourites the song currently on air on [playerData]'s radio stream. Unlike
     * [toggleFavorite], this always adds: the queue payload's `favorite` flag belongs
     * to the station, not the on-air song, so there is no truthful "already
     * favourited" state to toggle from. No optimistic override — the server resolves
     * the favourited item from the stream title, not from the queue item, so there is
     * nothing local to flip ahead of the round trip. An unsupported server or an
     * unresolvable title is an expected refusal; callers report the result to the user.
     */
    suspend fun favoriteCurrentlyPlaying(playerData: PlayerData): Result<Answer> {
        if (!canFavoriteCurrentlyPlaying(playerData)) {
            return Result.failure(IllegalStateException("No supported on-air song to favorite"))
        }
        return apiClient.sendRequest(
            Request.Player.addCurrentlyPlayingToFavorites(playerData.player.id),
        ).mapCatching { answer ->
            // A received RPC error is still a successful transport response.
            check(!answer.json.containsKey("error_code")) { "The server rejected the stream favorite" }
            answer
        }
    }

    /** Overrides the now-playing track's favorite flag from [overrides]. */
    private fun applyFavoriteOverride(
        playerData: PlayerData,
        overrides: Map<String, Boolean?>,
    ): PlayerData {
        val queueData = playerData.queue as? DataState.Data ?: return playerData
        val currentItem = queueData.data.info.currentItem ?: return playerData
        val track = currentItem.track
        val item = track as? AppMediaItem ?: return playerData
        val key = favKey(item)
        if (key !in overrides) return playerData
        val override = overrides[key]
        if (track.favorite == override) return playerData
        return playerData.copy(
            queue = DataState.Data(
                queueData.data.copy(
                    info = queueData.data.info.copy(
                        currentItem = currentItem.copy(track = track.withFavorite(override)),
                    ),
                ),
            ),
        )
    }

    /**
     * Clear all cached data.
     */
    private fun clearAllData() {
        log.i { "Clearing all cached data" }
        cachedOrigin = null
        // Server-scoped: a uri or a provider item id can repeat on another server, so an
        // old override must not set the heart of the new now-playing track.
        _favoriteOverrides.value = emptyMap()
        _serverPlayers.update { DataState.NoData() }
        _queueInfos.update { emptyList() }
        queueItemsStore.clear()
        positionTracker.clear()
        // Server-scoped: another server must not inherit this one's preferences.
        userPreferences.clear()
        localPlayerController.clearState()
        // Server-scoped: the user's role belongs to the old connection, so another server
        // must not inherit this one's gates. The provider list resets with the session.
        _grantedScopes.value = GrantedScopes.NONE
        // Server-scoped too: another server has its own volume step.
        _volumeStep.value = 0
        _playActions.value = PlayActions()
        // Note: _providersIcons deliberately NOT cleared (static data)
    }

    suspend fun getDspConfig(playerId: String): DspConfig? =
        apiClient.sendRequest(Request.Dsp.getPlayerConfig(playerId))
            .getOrNull()?.resultAs<DspConfig>()

    suspend fun saveDspConfig(playerId: String, config: DspConfig): DspConfig? {
        return apiClient.sendRequest(Request.Dsp.savePlayerConfig(playerId, config))
            .getOrNull()?.resultAs<DspConfig>()
    }

    suspend fun applyDspPreset(playerId: String, presetId: String): DspConfig? =
        apiClient.sendRequest(Request.Dsp.applyPreset(playerId, presetId))
            .getOrNull()?.resultAs<DspConfig>()

    suspend fun getDspPresets(): List<DspConfigPreset> =
        apiClient.sendRequest(Request.Dsp.getPresets())
            .getOrNull()?.resultAs<List<DspConfigPreset>>() ?: emptyList()

    fun selectPlayer(player: Player) {
        // User-driven selection (UI player picker). Writes through
        // [_userSelectedPlayerId] so the choice persists; the persistence
        // launch in [init] mirrors it into [SettingsRepository] for the next
        // app launch.
        _userSelectedPlayerId.update { player.id }
    }

    /** Re-read authoritative player and queue state without issuing playback commands. */
    fun refreshPlayersAndQueues() {
        log.i { "Refreshing authoritative player and queue state" }
        updatePlayersAndQueues()
    }

    /** `null` if this event is older than what `_queueInfos` already holds for the same id. */
    private fun QueueInfo.takeIfNotStale(label: String): QueueInfo? {
        val existing = _queueInfos.value.find { it.id == id } ?: return this
        if (isBefore(existing)) {
            log.d {
                "Dropping stale $label for $id: $elapsedTimeLastUpdated < ${existing.elapsedTimeLastUpdated}"
            }
            return null
        }
        return this
    }

    fun playerAction(playerId: String, action: PlayerAction) {
        // Delegate to data-based overload for local player (handles optimistic + routing)
        if (playerId == settings.sendspinEffectivePlayerId.value) {
            localPlayerController.localPlayerData.value?.let { localData ->
                playerAction(localData, action)
                return
            }
        }
        launch {
            when (action) {
                PlayerAction.TogglePlayPause -> {
                    apiClient.sendRequest(
                        Request.Player.simpleCommand(
                            playerId = playerId,
                            command = "play_pause",
                        ),
                    )
                }

                PlayerAction.Play -> {
                    apiClient.sendRequest(
                        Request.Player.simpleCommand(
                            playerId = playerId,
                            command = "play",
                        ),
                    )
                }

                PlayerAction.Pause -> {
                    apiClient.sendRequest(
                        Request.Player.simpleCommand(
                            playerId = playerId,
                            command = "pause",
                        ),
                    )
                }

                PlayerAction.Stop -> {
                    apiClient.sendRequest(
                        Request.Player.simpleCommand(
                            playerId = playerId,
                            command = "stop",
                        ),
                    )
                }

                PlayerAction.Next -> {
                    apiClient.sendRequest(
                        Request.Player.simpleCommand(playerId = playerId, command = "next"),
                    )
                }

                PlayerAction.Previous -> {
                    apiClient.sendRequest(
                        Request.Player.simpleCommand(
                            playerId = playerId,
                            command = "previous",
                        ),
                    )
                }

                is PlayerAction.SeekTo -> {
                    apiClient.sendRequest(
                        Request.Player.seek(
                            queueId = playerId,
                            position = action.position,
                        ),
                    )
                }

                PlayerAction.VolumeDown -> apiClient.sendRequest(
                    Request.Player.simpleCommand(
                        playerId = playerId,
                        command = "volume_down",
                    ),
                )

                PlayerAction.VolumeUp -> apiClient.sendRequest(
                    Request.Player.simpleCommand(
                        playerId = playerId,
                        command = "volume_up",
                    ),
                )

                is PlayerAction.ToggleMute -> apiClient.sendRequest(
                    Request.Player.setMute(playerId = playerId, !action.isMutedNow),
                )

                is PlayerAction.VolumeSet -> apiClient.sendRequest(
                    Request.Player.setVolume(
                        playerId = playerId,
                        volumeLevel = action.level,
                    ),
                )

                PlayerAction.GroupVolumeDown -> apiClient.sendRequest(
                    Request.Player.simpleCommand(
                        playerId = playerId,
                        command = "group_volume_down",
                    ),
                )

                PlayerAction.GroupVolumeUp -> apiClient.sendRequest(
                    Request.Player.simpleCommand(
                        playerId = playerId,
                        command = "group_volume_up",
                    ),
                )

                is PlayerAction.GroupToggleMute -> apiClient.sendRequest(
                    Request.Player.setGroupMute(playerId = playerId, !action.isMutedNow),
                )

                is PlayerAction.GroupVolumeSet -> apiClient.sendRequest(
                    Request.Player.setGroupVolume(
                        playerId = playerId,
                        volumeLevel = action.level,
                    ),
                )

                is PlayerAction.GroupManage -> apiClient.sendRequest(
                    Request.Player.setGroupMembers(
                        playerId = playerId,
                        playersToAdd = action.toAdd,
                        playersToRemove = action.toRemove,
                    ),
                )

                PlayerAction.LeaveGroup -> apiClient.sendRequest(
                    Request.Player.ungroup(playerId = playerId),
                )

                else -> Unit
            }
        }
    }

    fun playerAction(data: PlayerData, action: PlayerAction) {
        // The local player owns its optimistic update + offline-queue + send path.
        if (data.isLocal) {
            localPlayerController.handleLocalCommand(data, action)
            return
        }
        val resolved = playerRequestFactory.resolve(data, action)
        launch { sendResolved(data, resolved) }
    }

    /**
     * A tap on a queue row of a car surface: a queue item plays, a chapter row seeks
     * within the current book, like the in-app queue.
     */
    fun selectQueueRow(data: PlayerData, row: QueueDisplayRow) {
        when (row) {
            is QueueDisplayRow.QueueItem -> queueAction(
                QueueAction.PlayQueueItem(data.queueInfo?.id ?: data.player.id, row.item.id),
            )

            is QueueDisplayRow.ChapterItem ->
                playerAction(data, PlayerAction.SeekTo(chapterSeekSeconds(row.chapter.start)))
        }
    }

    override val isReadyForCommands: StateFlow<Boolean>
        get() = apiClient.isReadyForCommands

    override suspend fun sendRemotePlayerAction(data: PlayerData, action: PlayerAction): Boolean =
        sendResolved(data, playerRequestFactory.resolve(data, action))

    /** True if the server took the request: it answered, and not with an error. */
    private suspend fun sendResolved(data: PlayerData, action: PlayerAction): Boolean {
        val request = playerRequestFactory.buildRequest(data, action) ?: return false
        val result = apiClient.sendRequest(request)
        if (result.isFailure) {
            log.e(
                result.exceptionOrNull(),
            ) { "Failed to send player action request for ${data.player.name}: $action" }
        }
        // A received RPC error is still a successful transport response.
        val taken = result.getOrNull()?.json?.containsKey("error_code") == false
        if (result.isSuccess && !taken) log.w { "The server rejected $action for ${data.player.name}" }
        return taken
    }

    /**
     * Starts a server-side sleep timer of [seconds] on [playerId].
     *
     * Deliberately not a [PlayerAction]: the timer lives on the server for every player,
     * the local (Sendspin) one included — the server stops it over the normal protocol —
     * so this must never take the local branch of [playerAction]. No optimistic state:
     * the server calls `update_state()`, so the confirming `PlayerUpdatedEvent` carries
     * the new expiry back within the same round trip.
     */
    fun setSleepTimer(playerId: String, seconds: Int) {
        launch {
            apiClient.sendRequest(Request.Player.setSleepTimer(playerId, seconds))
                .onFailure { log.e(it) { "Failed to set sleep timer for $playerId" } }
        }
    }

    /** Stops [playerId] at the end of the item or chapter that plays now. See [setSleepTimer]. */
    fun setSleepTimer(playerId: String, mode: SleepTimerMode) {
        launch {
            apiClient.sendRequest(Request.Player.setSleepTimer(playerId, mode))
                .onFailure { log.e(it) { "Failed to set sleep timer $mode for $playerId" } }
        }
    }

    /** Clears the server-side sleep timer on [playerId]. See [setSleepTimer]. */
    fun clearSleepTimer(playerId: String) {
        launch {
            apiClient.sendRequest(Request.Player.clearSleepTimer(playerId))
                .onFailure { log.e(it) { "Failed to clear sleep timer for $playerId" } }
        }
    }

    fun queueAction(action: QueueAction) {
        launch {
            when (action) {
                is QueueAction.PlayQueueItem -> {
                    localPlayerController.prepareQueue(action.queueId)
                    apiClient.sendRequest(
                        Request.Queue.playIndex(
                            queueId = action.queueId,
                            queueItemId = action.queueItemId,
                        ),
                    )
                }

                is QueueAction.ClearQueue -> {
                    apiClient.sendRequest(
                        Request.Queue.clear(
                            queueId = action.queueId,
                        ),
                    )
                }

                is QueueAction.RemoveItems -> {
                    action.items.forEach {
                        apiClient.sendRequest(
                            Request.Queue.removeItem(
                                queueId = action.queueId,
                                queueItemId = it,
                            ),
                        )
                    }
                }

                is QueueAction.MoveItem -> {
                    (action.to - action.from)
                        .takeIf { it != 0 }
                        ?.let {
                            apiClient.sendRequest(
                                Request.Queue.moveItem(
                                    queueId = action.queueId,
                                    queueItemId = action.queueItemId,
                                    positionShift = action.to - action.from,
                                ),
                            )
                        }
                }

                is QueueAction.MoveToEnd -> {
                    apiClient.sendRequest(
                        Request.Queue.moveItemEnd(
                            queueId = action.queueId,
                            queueItemId = action.queueItemId,
                        ),
                    )
                }

                is QueueAction.Transfer -> {
                    apiClient.sendRequest(
                        Request.Queue.transfer(
                            sourceId = action.sourceId,
                            targetId = action.targetId,
                            autoplay = action.autoplay,
                        ),
                    )
                }
            }
        }
    }

    fun onPlayersSortChanged(newSort: List<String>) = settings.updatePlayersSorting(newSort)

    private fun watchApiEvents() =
        launch {
            launch { watchTrackChanges() }
            apiClient.events
                .collect { event ->
                    when (event) {
                        is PlayerAddedEvent -> {
                            playerFactory.create(event.data)
                                .takeIf { it.isEnabled }
                                ?.let { newPlayer ->
                                    _serverPlayers.update { oldState ->
                                        when (oldState) {
                                            is DataState.Data -> {
                                                val players = oldState.data
                                                DataState.Data(
                                                    if (players.none { it.id == newPlayer.id }) {
                                                        players + newPlayer
                                                    } else {
                                                        // Player already exists, just update it
                                                        players.map { if (it.id == newPlayer.id) newPlayer else it }
                                                    },
                                                )
                                            }

                                            else -> oldState
                                        }
                                    }
                                }
                        }

                        is PlayerRemovedEvent -> {
                            val playerId =
                                event.objectId ?: event.data.takeIf { it.isNotEmpty() }
                            if (playerId != null) {
                                _serverPlayers.update { oldState ->
                                    when (oldState) {
                                        is DataState.Data -> {
                                            DataState.Data(
                                                oldState.data.filter { it.id != playerId },
                                            )
                                        }

                                        else -> oldState
                                    }
                                }
                            }
                        }

                        is PlayerUpdatedEvent -> {
                            val data = playerFactory.create(event.data)
                            // Forward to local player repository if this is the local player
                            if (data.id == settings.sendspinEffectivePlayerId.value) {
                                forwardLocalPlayer(
                                data,
                            )
                            }
                            _serverPlayers.update { oldState ->
                                when (oldState) {
                                    is DataState.Data -> {
                                        val players = oldState.data
                                        DataState.Data(
                                            if (data.isEnabled) {
                                                if (players.any { it.id == data.id }) {
                                                    players.map { if (it.id == data.id) data else it }
                                                } else {
                                                    players + data // Player just became known
                                                }
                                            } else {
                                                players.filter { it.id != data.id }
                                            },
                                        )
                                    }

                                    else -> oldState
                                }
                            }
                        }

                        is QueueAddedEvent -> {
                            // Server announces a queue (typically when a new
                            // player connects and MA registers its queue).
                            val data = queueFactory.create(event.data).takeIfNotStale("QueueAdded")
                                ?: return@collect

                            if (isLocalQueue(data.id)) {
                                localPlayerController.onServerQueueUpdate(
                                data,
                            )
                            }

                            // Upsert: replace if present, append if new.
                            _queueInfos.update { value ->
                                if (value.any { it.id == data.id }) {
                                    value.map { if (it.id == data.id) data else it }
                                } else {
                                    value + data
                                }
                            }
                            queueItemsStore.invalidate(data.id, data.itemCount ?: 0)
                            data.elapsedTime?.let { elapsed ->
                                val player = (_serverPlayers.value as? DataState.Data)
                                    ?.data?.find { it.queueId == data.id }
                                positionTracker.setAnchor(
                                    queueId = data.id,
                                    elapsedSec = elapsed,
                                    isPlaying = player?.let(data::advancesOn),
                                    durationSec = data.currentItem?.track?.duration,
                                    speed = data.playbackSpeed,
                                )
                            }
                        }

                        is QueueUpdatedEvent -> {
                            val data =
                                queueFactory.create(event.data).takeIfNotStale("QueueUpdated")
                                    ?: return@collect

                            // Forward to local player repository if this is the local player's queue
                            if (isLocalQueue(data.id)) {
                                localPlayerController.onServerQueueUpdate(
                                data,
                            )
                            }

                            _queueInfos.update { value ->
                                value.map {
                                    if (it.id == data.id) data else it
                                }
                            }
                            queueItemsStore.setItemCount(data.id, data.itemCount ?: 0)
                            data.elapsedTime?.let { elapsed ->
                                val player = (_serverPlayers.value as? DataState.Data)
                                    ?.data?.find { it.queueId == data.id }
                                positionTracker.setAnchor(
                                    queueId = data.id,
                                    elapsedSec = elapsed,
                                    isPlaying = player?.let(data::advancesOn),
                                    durationSec = data.currentItem?.track?.duration,
                                    speed = data.playbackSpeed,
                                )
                            }
                        }

                        is QueueItemsUpdatedEvent -> {
                            val data = queueFactory.create(event.data)

                            // The items list changed — always refetch it. The
                            // staleness gate guards the playhead anchor only;
                            // shuffle/reorder don't advance elapsed time (and the
                            // optimistic bump raises the bar further), so gating
                            // the refetch on it silently drops legitimate reorders
                            // like shuffle. The refetch pulls authoritative items
                            // from the server, so it can't snap the list backward
                            // even on a replayed event.
                            queueItemsStore.invalidate(data.id, data.itemCount ?: 0)
                            data.takeIfNotStale("QueueItemsUpdated")?.let { freshData ->
                                _queueInfos.update { value ->
                                    value.map {
                                        if (it.id == freshData.id) freshData else it
                                    }
                                }
                                freshData.elapsedTime?.let { elapsed ->
                                    val player = (_serverPlayers.value as? DataState.Data)
                                        ?.data?.find { it.queueId == freshData.id }
                                    positionTracker.setAnchor(
                                        queueId = freshData.id,
                                        elapsedSec = elapsed,
                                        isPlaying = player?.let(freshData::advancesOn),
                                        durationSec = freshData.currentItem?.track?.duration,
                                        speed = freshData.playbackSpeed,
                                    )
                                }
                            }
                        }

                        is QueueTimeUpdatedEvent -> {
                            // Not staleness-gated: payload has no server-side
                            // `last_updated` to compare against. Relies on
                            // in-order WebSocket delivery instead.
                            _queueInfos.update { value ->
                                value.map {
                                    if (it.id == event.objectId) it.copy(elapsedTime = event.data) else it
                                }
                            }
                            event.objectId?.let { queueId ->
                                positionTracker.setAnchor(
                                    queueId = queueId,
                                    elapsedSec = event.data,
                                )
                            }
                        }

                        is MediaItemPlayedEvent -> {
                            // Position-tracking removed; the slider interpolates locally
                            // from `(queueInfo.elapsedTime, isPlaying, duration)`. Server
                            // anchors flow via `QueueTimeUpdatedEvent` above.
                        }

                        // A queue keeps a deleted library item and plays it, and the server
                        // sends `queue_items_updated` when the list changes. The rows are
                        // addressed by index, so the client must not drop one on its own.
                        is MediaItemDeletedEvent -> Unit

                        else -> log.i { "Unhandled event: $event" }
                    }
                }
        }

    /**
     * Added and updated tracks come from [MediaItemRepository.itemChanges], which knows if a change
     * carries the favorite of the user. [watchApiEvents] handles the deletions, because the raw
     * event keeps the library identity.
     */
    private suspend fun watchTrackChanges() {
        mediaItemRepository.itemChanges.collect { change ->
            val track = change.item as? Track ?: return@collect
            when (change) {
                // Reliable server truth — reconcile the optimistic overlay so it survives
                // the stale queue payload.
                is MediaItemChange.FavoriteUpdated -> setFavoriteOverride(track, track.favorite)
                is MediaItemChange.Updated ->
                    track.favorite?.takeIf { change.carriesFavorite }
                        ?.let { setFavoriteOverride(track, it) }

                is MediaItemChange.Added -> Unit
                is MediaItemChange.Deleted -> return@collect
            }
            updateMediaTrackInfo(track, change)
        }
    }

    private fun updateMediaTrackInfo(newTrack: Track, change: MediaItemChange) {
        // The new version of a queue row keeps the favorite of the row if the change has none.
        val replacing =
            { current: PlayableItem -> newTrack.withFavorite(change.favoriteAfter(current.favorite)) }
        fun QueueTrack.updated(): QueueTrack =
            if ((track as? AppMediaItem)?.hasAnyMappingFrom(newTrack) == true) copy(track = replacing(track)) else this
        queueItemsStore.updateTracks { it.updated() }
        _playersData.update { currentState ->
            when (currentState) {
                is DataState.Error,
                is DataState.Loading,
                is DataState.NoData,
                is DataState.Stale,
                    -> currentState

                is DataState.Data -> DataState.Data(
                    currentState.data.map { playerData ->
                        (playerData.queue as? DataState.Data)?.let { queueData ->
                            val info = queueData.data.info
                            playerData.copy(
                                queue = DataState.Data(
                                    queueData.data.copy(info = info.copy(currentItem = info.currentItem?.updated())),
                                ),
                            )
                        } ?: playerData
                    },
                )
            }
        }
    }

    /**
     * The server state of the local player, listed or hidden, goes to the adapter. Its queue
     * follows at once when it changed: a member plays the queue of its leader, and that queue
     * may already be known while its next event is far away.
     */
    private fun forwardLocalPlayer(player: Player) {
        val previousQueueId = localPlayerController.localPlayerData.value?.queueId
        localPlayerController.onServerPlayerUpdate(player)
        if (player.queueId == previousQueueId) return
        _queueInfos.value.find { it.id == player.queueId }
            ?.let { localPlayerController.onServerQueueUpdate(it) }
    }

    private fun updatePlayersAndQueues() {
        log.i { "Updating players and queues" }
        launch {
            apiClient.sendRequest(Request.Player.all())
                .resultAsEach<ServerPlayer>()?.let { playerFactory.createList(it) }
                ?.let { list ->
                    // A hidden player stays: it is in no list, but a group shows it as a member.
                    val enabledPlayers = list.filter { it.isEnabled }
                    _serverPlayers.update {
                        DataState.Data(enabledPlayers)
                    }
                    // Forward to repository: real player if found, synthetic if not. The local
                    // player is looked up in the full list: the server hides it by default, and
                    // the adapter is its source of truth whether or not the server lists it.
                    val localPlayerId = settings.sendspinEffectivePlayerId.value
                    // An unreachable Sendspin player still counts as absent: the synthetic
                    // local player must take over, or Android Auto is left without one.
                    val localServerPlayer =
                        list.find { it.id == localPlayerId && it.isAvailable }
                    localPlayerController.onInitialPlayersReceived(
                        hasLocalPlayer = localServerPlayer != null,
                    )
                    localServerPlayer?.let { forwardLocalPlayer(it) }
                }
        }
        launch {
            apiClient.sendRequest(Request.Queue.all())
                .resultAsEach<ServerQueue>()?.let { queueFactory.createList(it) }?.let { list ->
                    var mergedSnapshot = list
                    _queueInfos.update { retained ->
                        mergeFullQueueSnapshot(retained, list).also { mergedSnapshot = it }
                    }
                    mergedSnapshot.forEach { queueInfo ->
                        queueInfo.elapsedTime?.let { elapsed ->
                            val player = (_serverPlayers.value as? DataState.Data)
                                ?.data?.find { it.queueId == queueInfo.id }
                            positionTracker.setAnchor(
                                queueId = queueInfo.id,
                                elapsedSec = elapsed,
                                isPlaying = player?.let(queueInfo::advancesOn),
                                durationSec = queueInfo.currentItem?.track?.duration,
                                speed = queueInfo.playbackSpeed,
                            )
                        }
                    }

                    // Forward local player's queue to repository
                    mergedSnapshot.find { isLocalQueue(it.id) }
                        ?.let { localPlayerController.onServerQueueUpdate(it) }
                    // A reconnect can have missed the events of a queue, so every list is stale.
                    list.forEach { queueItemsStore.invalidate(it.id, it.itemCount ?: 0) }
                }
        }
    }

    /** Refreshes preferences from `auth/me`; a failed fetch keeps the current values. */
    private fun updateUserPreferences() {
        launch { userPreferences.refresh() }
    }

    /**
     * Resolves [grantedScopes], then the play actions of [tapSettings], which need a scope. Fails
     * closed: an unknown role or a failed fetch grants nothing, which also hides the AI Radio gates.
     */
    private fun updateAccess() {
        launch {
            val scopes = GrantedScopes.of(
                roleScopes = apiClient.sendRequest(Request(APICommands.AUTH_SCOPES))
                    .resultAs<Map<String, List<String>>>()
                    .orEmpty(),
                role = (apiClient.sessionState.value as? HasConnectionData)?.user?.role,
            )
            _grantedScopes.value = scopes
            _playActions.value = apiClient.fetchPlayActions(scopes)
            updateVolumeStep(scopes)
        }
    }

    /**
     * Reads the server's `volume_step`, which the hardware volume keys use to show the level a step
     * goes to. A guest may not read core config; the keys then fall back to the server's adaptive
     * default ladder, and the shown level can be off until the player reports its own.
     */
    private suspend fun updateVolumeStep(scopes: GrantedScopes) {
        if (!scopes.has(Scope.CONFIG_CORE_READ)) {
            _volumeStep.value = 0
            return
        }
        // A failed read keeps the last known step: the foreground refresh can run while the session
        // is still reconnecting, and falling back to 0 would show the default ladder again, which is
        // the same wrong level this read exists to avoid. A fresh session starts from 0 anyway
        // (clearAllCachedData), so only a refresh can see a failure here with a step in place.
        val config = apiClient.sendRequest(Request.Config.coreGet(CORE_DOMAIN_PLAYERS))
            .resultAs<ServerCoreConfig>() ?: return
        _volumeStep.value = config.volumeStep
    }

    fun close() {
        supervisorJob.cancel()
    }

    internal companion object {
        /**
         * Resolves the effective selected player from the current state.
         * Pure function; re-evaluates on every input change.
         *
         * Invariant: the result is always either `null` or a member of
         * [visiblePlayerIds]. Returning a value not in the list would let a
         * downstream consumer attempt to act on an unreachable player; the
         * persisted choice is held in `SettingsRepository.lastSelectedPlayerId`
         * across loading gaps, not here.
         *
         * Resolution order:
         *  1. [userChoice] if it appears in [visiblePlayerIds] — persisted
         *     explicit pick.
         *  2. [userChoiceLeader] if it appears in [visiblePlayerIds] — the
         *     user's choice plays in a group and only its leader is visible.
         *  3. First visible player — fallback when no user choice or when
         *     the user's choice is offline.
         *  4. `null` when [visiblePlayerIds] is empty.
         */
        /**
         * True when the player may back the media session / notification.
         *
         * A player the server cannot reach is excluded even though it stays listed in the
         * app: it accepts no commands, so a notification pointing at it would only offer
         * dead transport buttons.
         */
        internal fun isSessionEligible(data: PlayerData): Boolean =
            data.player.isAvailable &&
                    data.player.canPlay &&
                    data.queueInfo?.currentItem != null

        internal fun resolveSelectedPlayerId(
            visiblePlayerIds: List<String>,
            userChoice: String?,
            userChoiceLeader: String? = null,
        ): String? {
            if (userChoice != null && userChoice in visiblePlayerIds) return userChoice
            return userChoiceLeader?.takeIf { it in visiblePlayerIds } ?: visiblePlayerIds.firstOrNull()
        }

        /**
         * The player list: the local player first, from the adapter ([localData]), then the
         * server players in the saved order. The server copy of the local player is left out:
         * the adapter is its source of truth, and the server hides the phone by default. The
         * local player gets its sync parent from its own server state, so the "playing with"
         * overlay is as stable as the state. Only a listed player is a child candidate or offers
         * children. A hidden player is in no list: a leader shows it only while it is a member,
         * so that it can leave the group. A player that does not play audio is in no list
         * either, and it is a child candidate like any other player.
         */
        internal fun mergePlayerDataList(
            localPlayerId: String,
            serverPlayers: List<Player>,
            sortedIds: List<String>?,
            queues: List<QueueInfo>,
            localData: PlayerData?,
            oldPlayers: List<PlayerData>,
            queueItems: Map<String, QueueItems> = emptyMap(),
        ): List<PlayerData> {
            // User's saved order (unknown players last, in server order); name order until one is saved.
            val others = sortedIds?.let { ids ->
                serverPlayers.sortedBy { player ->
                    ids.indexOf(player.id).takeIf { it >= 0 } ?: Int.MAX_VALUE
                }
            } ?: serverPlayers.sortedBy { it.name }
            val listed = others.filter { it.isListed }
            val remotePlayers = listed.filter { it.id != localPlayerId && it.playsAudio }
            // Grouping is a command, so an unreachable player is no candidate:
            // the server would drop the set_members call for it.
            val candidates = others.filter { it.isAvailable }
            val localListed = listed.any { it.id == localPlayerId }
            fun parentOf(player: Player): PlayerData.ParentBind? =
                (player.activeGroup ?: player.syncedTo)
                    ?.let { parentId -> remotePlayers.firstOrNull { it.id == parentId } }
                    ?.asParentBind()

            // No children for a player that is itself a member.
            fun childrenOf(
                player: Player,
                parent: PlayerData.ParentBind?,
            ): List<PlayerData.ChildBind> =
                if (parent != null) {
                    emptyList()
                } else {
                    candidates.mapNotNull { candidate ->
                        candidate.asChildBindFor(player)?.takeIf { candidate.isListed || it.isBound }
                    }
                }

            val local = localData?.let { data ->
                // Surface the latest server-anchored `elapsedTime` from `_queueInfos` so the
                // slider re-anchors on `QueueTimeUpdatedEvent` (which writes only to
                // `_queueInfos`, not the adapter). The slider does its own sub-second
                // interpolation locally — see `rememberInterpolatedPosition`.
                val trackedElapsed =
                    queues.find { it.id == data.player.queueId || it.id == localPlayerId }?.elapsedTime
                val queue = (data.queue as? DataState.Data)
                    ?.takeIf { trackedElapsed != null }
                    ?.let { qd ->
                        DataState.Data(qd.data.copy(info = qd.data.info.copy(elapsedTime = trackedElapsed)))
                    }
                    ?: data.queue
                val parent = parentOf(data.player)
                data.copy(
                    queue = queue.withQueueItems(queueItems),
                    parentBind = parent,
                    childrenBinds = if (localListed) {
                        childrenOf(
                        data.player,
                        parent,
                    )
                    } else {
                        emptyList()
                    },
                )
            }
            val remote = remotePlayers.map { player ->
                val parent = parentOf(player)
                PlayerData(
                    player = player,
                    queue = queues.find { it.id == player.queueId }
                        ?.let { queueInfo -> DataState.Data(Queue(queueInfo, queueItems.itemsOf(queueInfo))) }
                        ?: DataState.NoData(),
                    parentBind = parent,
                    childrenBinds = childrenOf(player, parent),
                )
            }
            // Keep the queue of a player whose fresh data has none.
            return (listOfNotNull(local) + remote).map { fresh ->
                // An external source replaces the queue: do not keep the queue of before it.
                oldPlayers.firstOrNull { it.player.id == fresh.player.id }
                    ?.takeIf { fresh.player.externalSource == null }
                    ?.updateFrom(fresh)
                    ?: fresh
            }
        }
    }
}

/** The loaded items of [queue] from the store, or an unloaded list of its length. */
private fun Map<String, QueueItems>.itemsOf(queue: QueueInfo): QueueItems =
    this[queue.id] ?: QueueItems.none(queue.itemCount)

private fun DataState<Queue>.withQueueItems(loaded: Map<String, QueueItems>): DataState<Queue> =
    (this as? DataState.Data)?.let { DataState.Data(it.data.copy(items = loaded.itemsOf(it.data.info))) } ?: this

private fun PlayerData.withQueueItems(loaded: Map<String, QueueItems>): PlayerData =
    copy(queue = queue.withQueueItems(loaded))

private fun sessionKey(state: SessionState): Any = (state as? SessionState.Connected)?.let {
    when (val dcs = it.dataConnectionState) {
        is DataConnectionState.Authenticated -> it::class to dcs.token
        is DataConnectionState.AwaitingAuth -> it::class to dcs.authProcessState
        DataConnectionState.AwaitingServerInfo -> it::class to dcs
    }
} ?: state
