package io.music_assistant.client.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.scale
import co.touchlab.kermit.Logger
import coil3.SingletonImageLoader
import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.client.items.isLongFormSpokenContent
import io.music_assistant.client.services.loadCoilBitmap
import io.music_assistant.client.utils.HasConnectionData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** Draws the app's now-playing state on the home screen widgets. Idle while there are none. */
internal class NowPlayingWidgetUpdater(
    private val context: Context,
    dataSourceProvider: () -> MainDataSource,
) {
    private data class Inputs(
        val link: WidgetLink,
        val serverId: String?,
        val track: WidgetTrack?,
        val canSwitch: Boolean,
        val connecting: Boolean,
    )

    private val dataSource by lazy(dataSourceProvider)
    private val connecting = MutableStateFlow(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store = WidgetStore(context)
    private val renderer = NowPlayingWidgetRenderer(context)
    private val renderLock = Mutex()
    private val logger = Logger.withTag("NowPlayingWidget")
    private var observer: Job? = null
    private var drawnPlayer: String? = null
    private var drawn: WidgetState? = null
    private var flashing = false
    private var flashJob: Job? = null

    @OptIn(FlowPreview::class)
    @Synchronized
    fun start() {
        if (observer != null || !renderer.hasWidgets()) return
        observer = scope.launch {
            inputs().distinctUntilChanged()
                // A player switch is drawn at once; other changes settle first.
                .debounce { if (isPlayerSwitch(it)) 0L else SETTLE_MS }
                // A newer state abandons a cover that is still loading.
                .collectLatest { apply(it) }
        }
    }

    private fun isPlayerSwitch(inputs: Inputs): Boolean =
        inputs.link == WidgetLink.UP && drawnPlayer != null &&
            inputs.track != null && inputs.track.playerName != drawnPlayer

    fun setConnecting(value: Boolean) {
        connecting.value = value
    }

    /** Draws disconnected before returning: the process can be killed right after. */
    fun drawClosed() {
        if (!renderer.hasWidgets()) return
        runBlocking {
            withTimeoutOrNull(CLOSE_DRAW_MS) {
                apply(Inputs(WidgetLink.DOWN, serverId = null, track = null, canSwitch = false, connecting = false))
            }
        }
    }

    fun redraw(onDone: () -> Unit) {
        start()
        scope.launch {
            try {
                apply(inputs().first())
            } finally {
                onDone()
            }
        }
    }

    private val appOpen = combine(AppPresence.hasTask, AppPresence.mediaServiceRunning) { task, service ->
        task || service
    }

    private fun inputs(): Flow<Inputs> = combine(
        combine(dataSource.apiClient.sessionState, appOpen, ::Pair),
        dataSource.nowPlayingPlayer,
        dataSource.displayedPlayers,
        dataSource.sessionMultiplePlayers,
        connecting,
    ) { (session, open), nowPlaying, players, multiplePlayers, isConnecting ->
        val link = widgetLink(session, playersLoaded = players.isNotEmpty())
        Inputs(
            link = if (link == WidgetLink.UP && !open) WidgetLink.DOWN else link,
            serverId = (session as? HasConnectionData)?.serverInfo?.serverId,
            track = nowPlaying?.toWidgetTrack(),
            canSwitch = multiplePlayers,
            connecting = isConnecting,
        )
    }

    private suspend fun apply(inputs: Inputs) = renderLock.withLock {
        var saved = store.read()
        val otherServer = inputs.serverId != null && saved != null && saved.serverId != inputs.serverId
        if (inputs.link == WidgetLink.SIGNED_OUT || otherServer) {
            store.clear()
            saved = null
        }
        val state = widgetState(inputs.link, inputs.track, saved?.track, inputs.canSwitch, inputs.connecting)
        val connected = (state as? WidgetState.Connected)?.track
        val previousPlayer = drawnPlayer ?: saved?.track?.playerName
        drawnPlayer = connected?.playerName
        if (connected == null) {
            flashJob?.cancel()
            flashing = false
        } else if (previousPlayer != null && previousPlayer != connected.playerName) {
            flashPlayer()
        }
        if (connected == null || inputs.serverId == null) {
            draw(state, store.cover())
            return@withLock
        }
        // Buttons and text do not wait for a new cover.
        if (saved?.track?.imageUrl != connected.imageUrl) draw(state, store.cover())
        draw(state, remember(inputs.serverId, connected, saved?.track))
    }

    private suspend fun draw(state: WidgetState, cover: Bitmap?) {
        drawn = state
        logger.d {
            "Drawing ${state::class.simpleName} " +
                "playing=${(state as? WidgetState.Connected)?.track?.isPlaying} flash=$flashing"
        }
        renderer.update(state, cover, flashing)
    }

    private fun flashPlayer() {
        flashing = true
        flashJob?.cancel()
        flashJob = scope.launch {
            delay(FLASH_MS)
            renderLock.withLock {
                flashing = false
                drawn?.let { draw(it, store.cover()) }
            }
        }
    }

    private suspend fun remember(serverId: String, track: WidgetTrack, previous: WidgetTrack?): Bitmap? {
        val kept = store.cover().takeIf { previous?.imageUrl == track.imageUrl }
        val cover = kept ?: track.imageUrl
            ?.let { loadCoilBitmap(context, SingletonImageLoader.get(context), it) }
            ?.fitWithin(MAX_COVER_PX)
        if (kept == null) store.writeCover(cover)
        store.writeTrack(serverId, track)
        return cover
    }

    private fun PlayerData.toWidgetTrack() = WidgetTrack(
        playerName = player.nameAndSuffix,
        title = player.currentMedia?.title.orEmpty(),
        artist = player.currentMedia?.artist.orEmpty(),
        imageUrl = player.currentMedia?.imageUrl,
        isPlaying = player.isPlaying,
        isLongForm = queueInfo?.currentItem?.track.isLongFormSpokenContent,
    )

    // A widget update travels over binder, which rejects large bitmaps.
    private fun Bitmap.fitWithin(maxPx: Int): Bitmap {
        val largest = maxOf(width, height)
        if (largest <= maxPx) return this
        return scale(width * maxPx / largest, height * maxPx / largest)
    }

    private companion object {
        const val SETTLE_MS = 500L
        const val FLASH_MS = 2_000L
        const val CLOSE_DRAW_MS = 2_000L
        const val MAX_COVER_PX = 800
    }
}
