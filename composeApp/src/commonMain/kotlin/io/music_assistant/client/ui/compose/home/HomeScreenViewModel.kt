package io.music_assistant.client.ui.compose.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.DeepLinkBus
import io.music_assistant.client.api.DeepLinkDestination
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.data.model.client.Bookmark
import io.music_assistant.client.data.model.client.BookmarkTarget
import io.music_assistant.client.data.model.client.Lyrics
import io.music_assistant.client.data.model.client.Player
import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.client.PlayerDelay
import io.music_assistant.client.data.model.client.PlayerListOptions
import io.music_assistant.client.data.model.client.QueueWindow
import io.music_assistant.client.data.model.client.RowsConfig
import io.music_assistant.client.data.model.client.Shortcut
import io.music_assistant.client.data.model.client.WaveformKey
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Genre
import io.music_assistant.client.data.model.client.items.PodcastEpisode
import io.music_assistant.client.data.model.client.items.RecommendationFolder
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.data.model.client.listable
import io.music_assistant.client.data.model.client.pageable
import io.music_assistant.client.data.model.client.withRowsEdit
import io.music_assistant.client.data.model.server.ServerUser
import io.music_assistant.client.data.model.server.SleepTimerMode
import io.music_assistant.client.data.model.server.events.PlaylogUpdatedEvent
import io.music_assistant.client.data.model.server.supportsAutoplayRepeatLock
import io.music_assistant.client.data.model.server.supportsLeaderLeave
import io.music_assistant.client.data.model.server.supportsSleepTimer
import io.music_assistant.client.data.model.server.supportsSleepTimerModes
import io.music_assistant.client.data.model.server.supportsWaveform
import io.music_assistant.client.data.play.PlayDispatcher
import io.music_assistant.client.data.play.PlayMode
import io.music_assistant.client.data.play.PlayRequest
import io.music_assistant.client.data.repository.BookmarkRepository
import io.music_assistant.client.data.repository.LyricsRepository
import io.music_assistant.client.data.repository.MediaItemChange
import io.music_assistant.client.data.repository.MediaItemRepository
import io.music_assistant.client.data.repository.SendspinDelayRepository
import io.music_assistant.client.data.repository.WaveformRepository
import io.music_assistant.client.data.repository.favoriteAfter
import io.music_assistant.client.data.repository.fetchRecommendationRowItems
import io.music_assistant.client.data.repository.fetchRecommendationRows
import io.music_assistant.client.input.PendingVolume
import io.music_assistant.client.input.VolumeButtonService
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.settings.TimelineEndLabel
import io.music_assistant.client.ui.compose.common.DataState
import io.music_assistant.client.ui.compose.common.action.PlayerAction
import io.music_assistant.client.ui.compose.common.action.QueueAction
import io.music_assistant.client.ui.compose.home.players.PlayerDialogRequest
import io.music_assistant.client.ui.compose.home.players.sheetPlayerOrder
import io.music_assistant.client.utils.AuthProcessState
import io.music_assistant.client.utils.DataConnectionState
import io.music_assistant.client.utils.HasConnectionData
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.resultAs
import io.music_assistant.sendspin.api.PlayerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.math.floor
import kotlin.time.Duration.Companion.seconds

val HomeScreenViewModel.PlayersState.Data.selectedPlayer: PlayerData?
    get() = selectedPlayerIndex?.let(playerData::getOrNull)

// Resolved against the same list it indexes: an index taken from a separately scheduled
// flow can belong to the previous list, and the pager would then land on (and persist)
// whichever player shifted into that slot.
internal fun List<PlayerData>.indexOfPlayer(id: String?): Int? =
    id?.let { indexOfFirst { it.playerId == id }.takeIf { it >= 0 } }

// Deep-link player lookup, as the web frontend does it: selectable players only, case-insensitive.
// An id match wins over a name match because names are not unique.
internal fun List<Player>.findByIdOrName(query: String): Player? =
    filter { it.isSelectable }.let { candidates ->
        candidates.find { it.id.equals(query, ignoreCase = true) }
            ?: candidates.find { it.name.equals(query, ignoreCase = true) }
    }

// Deep-link target (play and players links): null = the selected player, `local` = this device's built-in player.
internal fun List<PlayerData>.findPlayTarget(query: String?, selectedId: String?): PlayerData? = when {
    query == null -> selectedId?.let { id -> find { it.playerId == id } }
    query.equals(DeepLinkBus.LOCAL_PLAYER, ignoreCase = true) -> find { it.isLocal }
    else -> map { it.player }.findByIdOrName(query)?.let { match -> find { it.playerId == match.id } }
}

@OptIn(FlowPreview::class)
class HomeScreenViewModel(
    private val apiClient: ServiceClient,
    private val dataSource: MainDataSource,
    private val settings: SettingsRepository,
    private val mediaItemRepository: MediaItemRepository,
    private val playDispatcher: PlayDispatcher,
    private val lyricsRepository: LyricsRepository,
    private val sendspinDelays: SendspinDelayRepository,
    private val waveformRepository: WaveformRepository,
    private val volumeButtonService: VolumeButtonService,
    private val bookmarkRepository: BookmarkRepository,
) : ViewModel() {
    private val jobs = mutableListOf<Job>()
    private var loadDataJob: Job? = null
    private var localHomeRowsMigration: Job? = null
    private var deepLinkPlayerJob: Job? = null
    private val _deepLinkPlayFailures = Channel<DeepLinkDestination.Play>(Channel.BUFFERED)

    /** A play deep link whose player did not show up in time; nothing was played. */
    val deepLinkPlayFailures: Flow<DeepLinkDestination.Play> = _deepLinkPlayFailures.receiveAsFlow()

    // Local (Sendspin) player identity — the group sheet shows it with the phone icon.
    val localPlayerId: String
        get() = settings.sendspinEffectivePlayerId.value

    /** The delay of each player that has one, for the group sheet. See [SendspinDelayRepository]. */
    val playerDelays: StateFlow<Map<String, PlayerDelay>> get() = sendspinDelays.delays

    fun loadPlayerDelays(playerIds: Collection<String>) = sendspinDelays.load(playerIds)

    fun adjustPlayerDelay(playerId: String, deltaMs: Int) = sendspinDelays.adjust(playerId, deltaMs)

    /** Live elapsed-time flow for the slider. Ticks at 500 ms only while playing + subscribed. */
    fun observePosition(queueId: String) = dataSource.positionTracker.observe(queueId)

    /** The user can add a bookmark to the item that plays. See [BookmarkRepository]. */
    val canAddBookmark: StateFlow<Boolean> =
        bookmarkRepository.canAdd.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    fun bookmarks(target: BookmarkTarget): Flow<List<Bookmark>> = bookmarkRepository.observe(target)

    /** The position under [positionKey] in whole seconds, like the web; null while unknown. */
    fun bookmarkStart(positionKey: String): Double? =
        dataSource.positionTracker.effectiveSec(positionKey)?.let(::floor)

    fun addBookmark(request: PlayerDialogRequest.AddBookmark, name: String) {
        viewModelScope.launch {
            bookmarkRepository.set(request.mediaType, request.providerInstance, request.itemId, request.start, name)
        }
    }

    fun renameBookmark(bookmark: Bookmark, name: String) {
        viewModelScope.launch {
            bookmarkRepository.set(bookmark.mediaType, bookmark.providerInstance, bookmark.itemId, bookmark.start, name)
        }
    }

    fun deleteBookmark(bookmark: Bookmark) {
        viewModelScope.launch { bookmarkRepository.remove(bookmark) }
    }

    /** Loads the transcript of [episode] once, for the lyrics sheet. See [LyricsRepository]. */
    fun loadTranscript(episode: PodcastEpisode) = lyricsRepository.load(episode)

    /** The transcript of [episode], as [loadTranscript] loads it. */
    fun transcript(episode: PodcastEpisode): StateFlow<DataState<Lyrics>> = lyricsRepository.transcript(episode)

    /** Loads missing lyrics once per track, independently of player updates and recomposition. */
    fun loadTrackLyrics(track: Track) = lyricsRepository.load(track)

    /** Embedded lyrics, or the server result shared by the player button and lyrics panel. */
    fun trackLyrics(track: Track): StateFlow<DataState<Lyrics>> = lyricsRepository.lyrics(track)

    /**
     * Server-synced `audiobook_chapter_progress` gate for the chapter-relative timeline.
     * The web frontend shares it; this client reads it on connect and on each foreground.
     */
    val chapterProgressEnabled: StateFlow<Boolean> =
        dataSource.userPreferences.chapterProgressEnabled
            .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setChapterProgress(enabled: Boolean) {
        viewModelScope.launch { dataSource.userPreferences.setChapterProgress(enabled) }
    }

    /**
     * Server-synced `playerSelect.showGroupedPlayers`: whether a player that is grouped with another
     * player has a page and a row in the player list. The web frontend shares it.
     */
    val showGroupedPlayers: StateFlow<Boolean> get() = dataSource.userPreferences.showGroupedPlayers

    fun setShowGroupedPlayers(show: Boolean) {
        viewModelScope.launch { dataSource.userPreferences.setShowGroupedPlayers(show) }
    }

    /**
     * The player list offers to show the players outside the `player_filter` of the user: the user
     * has a filter and full access. The server leaves those players out for any other user.
     */
    val canShowFilteredPlayers: StateFlow<Boolean> =
        combine(dataSource.userPreferences.playerFilter, dataSource.grantedScopes) { filter, scopes ->
            filter.isNotEmpty() && scopes.hasFullAccess
        }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Local toggle: list the players outside the `player_filter` of the user. */
    val showFilteredPlayers: StateFlow<Boolean> get() = settings.showFilteredPlayers

    fun setShowFilteredPlayers(show: Boolean) = settings.setShowFilteredPlayers(show)

    /**
     * Seconds of audio buffered ahead of the local playhead, sampled to ~2 Hz so the buffered
     * segment on the slider tracks the position tick without spamming recomposition.
     */
    fun observeLocalBufferedSeconds() = dataSource.localBufferedSeconds.sample(BUFFER_REAL_INTERVAL)

    /** User toggle: whether the expanded player draws the track waveform on the seek bar. */
    val showWaveform = settings.showWaveform

    /** User toggle: whether the timeline end label shows the duration or the time left. */
    val timelineEndLabel = settings.timelineEndLabel

    fun setTimelineEndLabel(label: TimelineEndLabel) = settings.setTimelineEndLabel(label)

    /** Whether the server has `audio_analysis/wave_form`; the toggle stays hidden without it. */
    val waveformSupported: StateFlow<Boolean> =
        apiClient.sessionState
            .map { supportsWaveform((it as? HasConnectionData)?.serverInfo?.schemaVersion) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), false)

    /** Loads the waveform of [key], the current track of [queueId], for the seek bar. See [WaveformRepository]. */
    fun loadWaveform(queueId: String, key: WaveformKey) = waveformRepository.load(queueId, key)

    /** The waveform of [key] on [queueId], as [loadWaveform] loads it. */
    fun waveform(queueId: String, key: WaveformKey): StateFlow<DataState<List<Float>>> =
        waveformRepository.waveform(queueId, key)

    /** User toggle: whether the now-playing slider draws the buffered-ahead segment. */
    val showBufferVisualization = settings.showBufferVisualization

    /** One-time hint that the expanded player swipes between players. */
    val playerSwipeHintShown = settings.playerSwipeHintShown

    fun onPlayerSwipeHintShown() = settings.setPlayerSwipeHintShown()

    /** Server-side sleep timers exist from schema 35 on; hide the whole feature below that. */
    val sleepTimerSupported: StateFlow<Boolean> =
        apiClient.sessionState
            .map { supportsSleepTimer((it as? HasConnectionData)?.serverInfo?.schemaVersion) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), false)

    /** The end-of-item and end-of-chapter sleep timers exist from schema 105 on. */
    val sleepTimerModesSupported: StateFlow<Boolean> =
        apiClient.sessionState
            .map { supportsSleepTimerModes((it as? HasConnectionData)?.serverInfo?.schemaVersion) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), false)

    /** Repeat ONE or ALL locks autoplay off from server 2.11 on. */
    val repeatLocksAutoplay: StateFlow<Boolean> =
        apiClient.sessionState
            .map { supportsAutoplayRepeatLock((it as? HasConnectionData)?.serverInfo?.schemaVersion) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), false)

    /**
     * Older servers dissolve the group and stop playback when the leader leaves, so the
     * leave gesture is hidden below the handoff floor.
     */
    val leaderLeaveSupported: StateFlow<Boolean> =
        apiClient.sessionState
            .map { supportsLeaderLeave((it as? HasConnectionData)?.serverInfo?.schemaVersion) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), false)

    private val dismissedUnsupportedInstall = MutableStateFlow<String?>(null)

    /**
     * Id of the connected server while it reports `unsupported_install` and the user has not
     * dismissed the warning for it. The dismissal lasts as long as this ViewModel.
     */
    val unsupportedInstallServerId: StateFlow<String?> =
        combine(apiClient.sessionState, dismissedUnsupportedInstall) { state, dismissed ->
            (state as? HasConnectionData)?.serverInfo
                ?.takeIf { it.unsupportedInstall && it.serverId != dismissed }
                ?.serverId
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    fun dismissUnsupportedInstall(serverId: String) {
        dismissedUnsupportedInstall.value = serverId
    }

    private val _connectionState = MutableStateFlow<SessionState>(SessionState.Disconnected.Initial)
    val connectionState = _connectionState.asStateFlow()

    private val _state = MutableStateFlow(
        State(
            shortcuts = DataState.Loading(),
            recommendations = DataState.Loading(),
            discoverRows = dataSource.userPreferences.discoverRows.value,
        ),
    )
    val state = _state.asStateFlow()

    private val _playersState =
        MutableStateFlow<PlayersState>(PlayersState.Loading)
    val playersState = _playersState.asStateFlow()

    init {
        viewModelScope.launch {
            apiClient.sessionState.collect { connection ->
                _connectionState.value = connection
                when (connection) {
                    is SessionState.Reconnecting -> {
                        // Preserve UI state during reconnection - don't stop jobs or reload data
                        // UI stays in current state (e.g., showing players, recommendations)
                    }

                    is SessionState.Connected -> {
                        when (val connState = connection.dataConnectionState) {
                            is DataConnectionState.Authenticated -> {
                                if (_state.value.recommendations !is DataState.Data) {
                                    loadData()
                                }
                                // Only show loading if we don't have cached data (e.g. fresh connect).
                                // During reconnection the existing player list stays visible.
                                if (_playersState.value !is PlayersState.Data) {
                                    _playersState.update { PlayersState.Loading }
                                }
                                stopJobs()
                                jobs.add(watchPlayersData())
                            }

                            is DataConnectionState.AwaitingAuth -> {
                                when (connState.authProcessState) {
                                    AuthProcessState.NotStarted,
                                    AuthProcessState.InProgress,
                                        -> {
                                        if (_playersState.value !is PlayersState.Data) {
                                            _playersState.update { PlayersState.Loading }
                                        }
                                        stopJobs()
                                    }

                                    AuthProcessState.LoggedOut,
                                    is AuthProcessState.Failed,
                                        -> {
                                        _playersState.update { PlayersState.NoAuth }
                                        stopJobs()
                                    }
                                }
                            }

                            DataConnectionState.AwaitingServerInfo -> {
                                if (_playersState.value !is PlayersState.Data) {
                                    _playersState.update { PlayersState.Loading }
                                }
                                stopJobs()
                            }
                        }
                    }

                    SessionState.Connecting -> {
                        if (_playersState.value !is PlayersState.Data) {
                            _playersState.update { PlayersState.Loading }
                        }
                        loadDataJob?.cancel()
                        stopJobs()
                    }

                    is SessionState.Disconnected -> {
                        loadDataJob?.cancel()
                        when (connection) {
                            is SessionState.Disconnected.Error,
                            SessionState.Disconnected.Initial,
                            SessionState.Disconnected.ByUser,
                                -> {
                                _playersState.update { PlayersState.Disconnected }
                                stopJobs()
                            }

                            SessionState.Disconnected.NoServerData -> {
                                _playersState.update { PlayersState.NoServer }
                                stopJobs()
                            }

                            SessionState.Disconnected.Backgrounded -> {
                                // Preserve current state for instant foreground reconnect
                            }
                        }
                    }
                }
            }
        }

        viewModelScope.launch {
            dataSource.userPreferences.discoverRows.collect { layout ->
                _state.update { it.copy(discoverRows = layout) }
            }
        }

        // Listen to real-time library changes to refresh tracks already shown
        // in the recommendations grid.
        viewModelScope.launch {
            mediaItemRepository.itemChanges.collect { change ->
                (change.item as? Track)?.let { updateRecommendationsIfNeeded(it, change) }
            }
        }

        // A played state change moves an item into or out of the play-history rows. The wait
        // joins the burst of one finished track: the track, then each of its artists. The filter
        // runs off the main thread, so the other server events never wait for it.
        viewModelScope.launch {
            apiClient.events
                .filterIsInstance<PlaylogUpdatedEvent>()
                .filter { event -> event.data.userId?.let { it == currentUserId() } ?: true }
                .flowOn(Dispatchers.Default)
                .debounce(PLAYLOG_REFRESH_DELAY)
                .collect { refreshRecommendations() }
        }
    }

    fun loadData() {
        loadDataJob?.cancel()

        _state.update {
            it.copy(
                recommendations = DataState.Loading(),
                shortcuts = DataState.Loading(),
            )
        }

        loadDataJob = viewModelScope.launch {
            launch { loadShortcuts() }
            loadRecommendations()
        }
    }

    private suspend fun loadRecommendations() {
        val folders = mediaItemRepository.fetchRecommendationRows().getOrElse { error ->
            if (error is CancellationException) throw error
            Logger.e("Error fetching recommendations: $error")
            _state.update { it.copy(recommendations = DataState.Error()) }
            return
        }

        migrateLocalHomeRows(folders)
        // Show every row as a loading placeholder, then fetch each row's items
        // as its own job.
        setRecommendationRows(folders.map { RecommendationRowState(it, DataState.Loading()) })
        coroutineScope {
            folders.forEach { folder ->
                launch {
                    setRowItems(
                        folder,
                        mediaItemRepository.fetchRecommendationRowItems(folder).orEmpty(),
                    )
                }
            }
        }
    }

    /**
     * Fetches the rows again and shows them in one update, so the rows on screen stay until the
     * answer arrives. A row whose items fail keeps its old items. A running [loadData] wins.
     */
    private fun refreshRecommendations() {
        if (loadDataJob?.isActive == true) return
        loadDataJob = viewModelScope.launch {
            val folders = mediaItemRepository.fetchRecommendationRows().getOrElse { error ->
                if (error is CancellationException) throw error
                Logger.w("Error refreshing recommendations: $error")
                return@launch
            }
            val rows = coroutineScope {
                folders.map { folder ->
                    async {
                        val items = mediaItemRepository.fetchRecommendationRowItems(folder)
                            ?: shownRow(folder)?.resolvedItems.orEmpty()
                        RecommendationRowState(folder, DataState.Data(items))
                    }
                }.awaitAll()
            }
            setRecommendationRows(rows)
        }
    }

    private fun shownRow(folder: RecommendationFolder): RecommendationRowState? =
        _state.value.recommendations.dataOrNull?.firstOrNull { it.folder.isSameRow(folder) }

    private fun currentUserId(): String? =
        (apiClient.sessionState.value as? HasConnectionData)?.user?.userId

    private fun setRecommendationRows(rows: List<RecommendationRowState>) {
        _state.update { it.copy(recommendations = DataState.Data(rows)) }
    }

    private fun setRowItems(folder: RecommendationFolder, items: List<AppMediaItem>) {
        _state.update { state ->
            val rows = (state.recommendations as? DataState.Data)?.data
                ?: return@update state
            val updated = rows.map { row ->
                if (row.folder.isSameRow(folder)) {
                    row.copy(items = DataState.Data(items))
                } else {
                    row
                }
            }
            state.copy(recommendations = DataState.Data(updated))
        }
    }

    private suspend fun loadShortcuts() {
        val shortcutUris = apiClient.sendRequest(Request(APICommands.AUTH_ME))
            .resultAs<ServerUser>()?.preferences?.shortcuts
        val shortcuts = shortcutUris?.mapNotNull {
            mediaItemRepository.fetchMediaItem(
                Request(
                    command = APICommands.MUSIC_ITEM_BY_URI,
                    args = buildJsonObject {
                        put("uri", JsonPrimitive(it))
                    },
                ),
            ).getOrNull()
        }?.map { Shortcut(it) }
        _state.update {
            it.copy(
                shortcuts = if (shortcuts != null) DataState.Data(shortcuts) else DataState.NoData(),
            )
        }
    }

    fun onPlayClick(item: AppMediaItem, mode: PlayMode) {
        dataSource.selectedPlayer?.queueOrPlayerId?.let { playOnQueue(it, item, mode) }
    }

    /** Plays [item] on the queue that the caller names, for a surface that shows several players. */
    fun playOnQueue(queueOrPlayerId: String, item: AppMediaItem, mode: PlayMode) {
        val mediaUri = item.mediaUri ?: return
        Logger.withTag("Session.PlayDispatch")
            .i { "HomeScreenViewModel: uri=$mediaUri mode=$mode queue=$queueOrPlayerId" }
        playDispatcher.play(
            PlayRequest(
                queueOrPlayerId = queueOrPlayerId,
                media = listOf(mediaUri),
                option = mode.option,
                endlessMixMode = mode.endlessMix && item !is Genre,
                shuffle = mode.shuffle,
                startFromBeginning = mode.startFromBeginning,
            ),
        )
    }

    private fun updateRecommendationsIfNeeded(changed: Track, change: MediaItemChange) {
        // Read-and-map inside the update lambda so a concurrent recommendations
        // write can never be clobbered with rows derived from a stale read.
        _state.update { state ->
            val rows = (state.recommendations as? DataState.Data)?.data
                ?: return@update state
            val updated = rows.map { row ->
                val items = (row.items as? DataState.Data)?.data ?: return@map row
                val updatedItems = items.map { item ->
                    if (item is Track && item.hasAnyMappingFrom(changed)) {
                        changed.withFavorite(change.favoriteAfter(item.favorite))
                    } else {
                        item
                    }
                }
                row.copy(items = DataState.Data(updatedItems))
            }
            state.copy(recommendations = DataState.Data(updated))
        }
    }

    private fun stopJobs() {
        jobs.forEach { job -> job.cancel() }
        jobs.clear()
    }

    private fun watchPlayersData(): Job = viewModelScope.launch {
        combine(
            dataSource.playersData,
            dataSource.selectedPlayerId,
            dataSource.sendspinState,
            volumeButtonService.pendingVolumes,
            dataSource.playerListOptions,
        ) { playerData, selectedId, sendspinState, pendingVolumes, options ->
            PlayersInputs(playerData.withPendingVolumes(pendingVolumes), selectedId, sendspinState, options)
        }.collect { input ->
            // Update when in Loading or Data state
            // This allows transitioning from Loading to Data and updating existing Data
            // Don't update terminal states (Disconnected, NoAuth, NoServer)
            val currentState = _playersState.value
            if (currentState is PlayersState.Loading || currentState is PlayersState.Data) {
                // The pager shows only players the app can act on; the player list shows all.
                fun dataOf(all: List<PlayerData>): PlayersState.Data {
                    val pageable = all.pageable(input.listOptions)
                    return PlayersState.Data(
                        playerData = pageable,
                        selectedPlayerIndex = pageable.indexOfPlayer(input.selectedId),
                        localPlayerId = dataSource.localPlayer.value?.playerId,
                        sendspinState = input.sendspinState,
                        allPlayerData = all,
                        playerListData = all.listable(input.listOptions),
                        playerOrder = sheetPlayerOrder(all, settings.playersSorting.value),
                    )
                }
                _playersState.update {
                    when (val playerData = input.players) {
                        is DataState.Data -> dataOf(playerData.data)
                        // Show stale data as normal data
                        is DataState.Stale -> dataOf(playerData.data)

                        is DataState.Error -> PlayersState.Error
                        is DataState.Loading -> PlayersState.Loading
                        is DataState.NoData -> PlayersState.Data(emptyList())
                    }
                }
            }
        }
    }

    fun selectPlayer(player: Player) = dataSource.selectPlayer(player)

    /**
     * Selects the player that a deep link names by id or name. Waits for the player list
     * (cold launch) for a bounded time; no match in that time keeps the current selection.
     */
    fun selectPlayerByIdOrName(query: String) {
        deepLinkPlayerJob?.cancel()
        deepLinkPlayerJob = viewModelScope.launch {
            withTimeoutOrNull(DEEP_LINK_PLAYER_TIMEOUT) {
                dataSource.playersData
                    .mapNotNull { state -> state.dataOrNull?.findPlayTarget(query, selectedId = null)?.player }
                    .first()
            }?.let(dataSource::selectPlayer)
                ?: Logger.withTag("HomeScreenVM").w { "Deep link: no selectable player '$query'" }
        }
    }

    /**
     * Plays a deep-linked media uri on the player it names, and selects that player. Waits for the
     * player list (cold launch) like [selectPlayerByIdOrName]; no match in that time plays nothing.
     */
    fun playDeepLink(link: DeepLinkDestination.Play) {
        deepLinkPlayerJob?.cancel()
        deepLinkPlayerJob = viewModelScope.launch {
            val target = withTimeoutOrNull(DEEP_LINK_PLAYER_TIMEOUT) {
                combine(dataSource.playersData, dataSource.selectedPlayerId) { state, selectedId ->
                    state.dataOrNull?.findPlayTarget(link.playerIdOrName, selectedId)
                }.mapNotNull { it }.first()
            } ?: run {
                Logger.withTag("HomeScreenVM").w { "Deep link: no player for $link" }
                _deepLinkPlayFailures.trySend(link)
                return@launch
            }
            dataSource.selectPlayer(target.player)
            Logger.withTag("Session.PlayDispatch")
                .i { "Deep link: uri=${link.uri} option=${link.option} queue=${target.queueOrPlayerId}" }
            playDispatcher.play(
                PlayRequest(queueOrPlayerId = target.queueOrPlayerId, media = listOf(link.uri), option = link.option),
            )
        }
    }
    fun playerAction(playerId: String, action: PlayerAction) =
        dataSource.playerAction(playerId, action)

    fun playerAction(data: PlayerData, action: PlayerAction) = dataSource.playerAction(data, action)
    fun queueAction(action: QueueAction) = dataSource.queueAction(action)

    /** The queue list [owner] shows the rows of [window]; null when it shows nothing. */
    fun onQueueViewport(owner: Any, window: QueueWindow?) = dataSource.setQueueWindow(owner, window)
    fun setSleepTimer(playerId: String, seconds: Int) =
        dataSource.setSleepTimer(playerId, seconds)

    fun setSleepTimer(playerId: String, mode: SleepTimerMode) =
        dataSource.setSleepTimer(playerId, mode)

    fun clearSleepTimer(playerId: String) = dataSource.clearSleepTimer(playerId)

    fun onPlayersSortChanged(newSort: List<String>) = dataSource.onPlayersSortChanged(newSort)

    /**
     * Saves the edit of the home page to `discover.rows`: [edited] holds the row ids in the
     * edited order with their visibility. The page shows the result at once; a failed save puts
     * the server layout back, because a failed read or write can leave the preferences as they
     * were and then `UserPreferences.discoverRows` emits nothing. See [withRowsEdit].
     */
    fun saveHomeRows(edited: List<Pair<String, Boolean>>) {
        val rows = _state.value.let { homeRowCandidates(it.recommendations, it.shortcuts) }
        _state.update { it.copy(discoverRows = it.discoverRows.withRowsEdit(rows, edited)) }
        viewModelScope.launch {
            val saved = dataSource.userPreferences.editRowsConfig(RowsConfig.DISCOVER_KEY) { current ->
                (current ?: RowsConfig()).withRowsEdit(rows, edited)
            }
            if (!saved) _state.update { it.copy(discoverRows = dataSource.userPreferences.discoverRows.value) }
        }
    }

    /**
     * Moves the home layout of an older app version to `discover.rows`, once, if the server has
     * none. A layout on the server wins. The local layout goes when the server holds one.
     */
    private fun migrateLocalHomeRows(folders: List<RecommendationFolder>) {
        val local = settings.localHomeRows().takeIf { it.isNotEmpty() } ?: return
        if (localHomeRowsMigration?.isActive == true) return
        localHomeRowsMigration = viewModelScope.launch {
            val settled = dataSource.userPreferences.editRowsConfig(RowsConfig.DISCOVER_KEY) { current ->
                migratedDiscoverRows(local, folders).takeIf { current == null }
            }
            if (settled) settings.clearLocalHomeRows()
        }
    }

    data class State(
        val shortcuts: DataState<List<Shortcut>>,
        val recommendations: DataState<List<RecommendationRowState>>,
        val discoverRows: RowsConfig = RowsConfig(),
    )

    sealed class PlayersState {
        data object Loading : PlayersState()
        data object Disconnected : PlayersState()
        data object NoServer : PlayersState()
        data object NoAuth : PlayersState()
        data object Error : PlayersState()
        data class Data(
            val playerData: List<PlayerData>,
            val selectedPlayerIndex: Int? = null,
            val localPlayerId: String? = null,
            val sendspinState: PlayerState? = null,
            /** Every listed player, including those left out of [playerData]. */
            val allPlayerData: List<PlayerData> = playerData,
            /** The rows of the player list: [playerData] and the players that the app cannot act on. */
            val playerListData: List<PlayerData> = playerData,
            /** Every player id in the saved order (name order until saved), before availability grouping. */
            val playerOrder: List<String> = allPlayerData.map { it.playerId },
        ) : PlayersState()
    }

    /** Combined inputs of a [PlayersState] rebuild. */
    private data class PlayersInputs(
        val players: DataState<List<PlayerData>>,
        val selectedId: String?,
        val sendspinState: PlayerState?,
        val listOptions: PlayerListOptions,
    )

    private companion object {
        private const val BUFFER_REAL_INTERVAL = 500L
        private val DEEP_LINK_PLAYER_TIMEOUT = 10.seconds
        private val PLAYLOG_REFRESH_DELAY = 1.5.seconds
    }
}

/**
 * One home-page recommendation row: the folder identity plus its items as an
 * independently loading [DataState], so each row can render a placeholder
 * while its contents are fetched.
 */
data class RecommendationRowState(
    val folder: RecommendationFolder,
    val items: DataState<List<AppMediaItem>>,
) {
    /** The row's items when resolved, or null while still loading (or on error). */
    val resolvedItems: List<AppMediaItem>? get() = (items as? DataState.Data)?.data
}

private fun RecommendationFolder.isSameRow(other: RecommendationFolder): Boolean =
    itemId == other.itemId && provider == other.provider

/** The players with the level that the volume keys are stepping each one to, while it shows. */
internal fun DataState<List<PlayerData>>.withPendingVolumes(
    pending: Map<String, PendingVolume>,
): DataState<List<PlayerData>> {
    if (pending.isEmpty()) return this
    fun List<PlayerData>.applied() = map { data ->
        val level = pending[data.playerId]?.level ?: return@map data
        val player = data.player
        val stepped = if (player.groupMembers?.isNotEmpty() == true) {
            player.copy(groupVolume = level)
        } else {
            player.copy(volumeLevel = level)
        }
        data.copy(player = stepped)
    }
    return when (this) {
        is DataState.Data -> DataState.Data(data.applied())
        is DataState.Stale -> copy(data = data.applied())
        else -> this
    }
}
