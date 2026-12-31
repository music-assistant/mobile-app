package io.music_assistant.client.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.scale
import co.touchlab.kermit.Logger
import coil3.SingletonImageLoader
import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.data.model.client.PlayerData
import io.music_assistant.client.data.model.client.items.isLongFormSpokenContent
import io.music_assistant.client.services.SharedMediaSessionManager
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
    sessionProvider: () -> SharedMediaSessionManager,
) {
    private data class Inputs(
        val link: WidgetLink,
        val serverId: String?,
        val track: WidgetTrack?,
        val canSwitch: Boolean,
        val connecting: Boolean,
    )

    private data class CoverRequest(val generation: Int, val state: WidgetState, val imageUrl: String?)

    private val dataSource by lazy(dataSourceProvider)
    private val session by lazy(sessionProvider)
    private val connecting = MutableStateFlow(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store = WidgetStore(context)
    private val renderer = NowPlayingWidgetRenderer(context)
    private val renderLock = Mutex()
    private val logger = Logger.withTag("NowPlayingWidget")
    private var observer: Job? = null
    private var drawnPlayer: String? = null
    private var drawn: WidgetState? = null
    private var generation = 0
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
        combine(dataSource.apiClient.sessionState, appOpen, session.autoHostActive, ::Triple),
        session.sessionPlayer,
        dataSource.displayedPlayers,
        dataSource.sessionMultiplePlayers,
        connecting,
    ) { (sessionState, open, car), nowPlaying, players, multiplePlayers, isConnecting ->
        val link = widgetLink(sessionState, playersLoaded = players.isNotEmpty())
        Inputs(
            link = if (link == WidgetLink.UP && !open) WidgetLink.DOWN else link,
            serverId = (sessionState as? HasConnectionData)?.serverInfo?.serverId,
            track = nowPlaying?.toWidgetTrack(),
            // The car shows one player, and the session offers no switch there.
            canSwitch = multiplePlayers && !car,
            connecting = isConnecting,
        )
    }

    // The lock is not held while a cover loads, so that the closing draw never has to wait for one.
    private suspend fun apply(inputs: Inputs) {
        val request = renderLock.withLock { drawNow(inputs) } ?: return
        val cover = request.imageUrl
            ?.let { loadCoilBitmap(context, SingletonImageLoader.get(context), it) }
            ?.fitWithin(MAX_COVER_PX)
        renderLock.withLock {
            // A newer draw, such as the closing one, supersedes this load.
            if (request.generation != generation) return@withLock
            store.writeCover(cover, request.imageUrl)
            draw(request.state, cover)
        }
    }

    /** Draws with what is at hand, and returns the cover that still has to load. */
    private suspend fun drawNow(inputs: Inputs): CoverRequest? {
        generation++
        var saved = store.read()
        if (mustClearSaved(inputs.link, inputs.serverId, saved?.serverId)) {
            store.clear()
            saved = null
        }
        val state = widgetState(inputs.link, inputs.track, saved?.track, inputs.canSwitch, inputs.connecting)
        val connected = (state as? WidgetState.Connected)?.track
        val previousPlayer = drawnPlayer ?: saved?.track?.playerName
        drawnPlayer = connected?.playerName
        when (connected?.playerName) {
            null -> {
                flashJob?.cancel()
                flashing = false
            }

            previousPlayer -> Unit
            else -> previousPlayer?.let { flashPlayer() }
        }
        val serverId = inputs.serverId
        if (connected == null || serverId == null) {
            // The last cover only goes with the last track if it was loaded for it.
            draw(state, store.cover().takeIf { store.coverUrl() == saved?.track?.imageUrl })
            return null
        }
        store.writeTrack(serverId, connected)
        draw(state, store.cover())
        return CoverRequest(generation, state, connected.imageUrl)
            .takeUnless { store.coverUrl() == connected.imageUrl }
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
