package io.music_assistant.client.widget

import android.content.Intent
import android.support.v4.media.session.MediaControllerCompat
import co.touchlab.kermit.Logger
import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.discovery.HomeDetector
import io.music_assistant.client.discovery.HomePresence
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.utils.HasConnectionData
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

internal enum class WidgetCommand {
    PLAY_PAUSE,
    PREVIOUS,
    NEXT,
    SEEK_BACK,
    SEEK_FORWARD,
    SWITCH_PLAYER,
    ;

    val action: String get() = ACTION_PREFIX + name

    companion object {
        private const val ACTION_PREFIX = "io.music_assistant.client.widget."

        fun from(intent: Intent?): WidgetCommand? = entries.firstOrNull { it.action == intent?.action }
    }
}

/** Forwards a widget button to the media session, the same path as the notification buttons. */
internal class WidgetPress(
    private val dataSource: MainDataSource,
    private val homeDetector: HomeDetector,
    private val settings: SettingsRepository,
    private val updater: NowPlayingWidgetUpdater,
) {
    private val logger = Logger.withTag("NowPlayingWidget")

    suspend fun run(command: WidgetCommand, controls: MediaControllerCompat.TransportControls) {
        // With no screen, nothing else tells the home detection to look.
        val offScreen = !AppPresence.onScreen.value
        if (offScreen) homeDetector.setForeground(true)
        try {
            val warm = dataSource.apiClient.isReadyForCommands.value && dataSource.nowPlayingPlayer.value != null
            if (!warm) updater.setConnecting(true)
            if (withTimeoutOrNull(TIMEOUT_MS) { awaitPlayer(warm) } == null) {
                logger.w { "Gave up on $command: no player in ${TIMEOUT_MS}ms" }
                return
            }
            send(command, controls)
        } finally {
            updater.setConnecting(false)
            if (offScreen && !AppPresence.onScreen.value) homeDetector.setForeground(false)
        }
    }

    @OptIn(FlowPreview::class)
    private suspend fun awaitPlayer(warm: Boolean) {
        dataSource.apiClient.isReadyForCommands.first { it }
        val serverId = (dataSource.apiClient.sessionState.value as? HasConnectionData)?.serverInfo?.serverId
        if (serverId in settings.localOnlyAwayServers.value && settings.sendspinEnabled.value) {
            homeDetector.presence.first { it != HomePresence.UNKNOWN }
        }
        // The default player changes while the list loads, so wait for it to stop changing.
        val settle = if (warm) 0L else SETTLE_MS
        dataSource.nowPlayingPlayer.map { it?.playerId }.debounce(settle).filterNotNull().first()
    }

    private fun send(command: WidgetCommand, controls: MediaControllerCompat.TransportControls) {
        when (command) {
            WidgetCommand.PLAY_PAUSE ->
                if (dataSource.nowPlayingPlayer.value?.player?.isPlaying == true) controls.pause() else controls.play()

            WidgetCommand.PREVIOUS -> controls.skipToPrevious()
            WidgetCommand.NEXT -> controls.skipToNext()
            WidgetCommand.SEEK_BACK -> controls.sendCustomAction("ACTION_SEEK_BACK", null)
            WidgetCommand.SEEK_FORWARD -> controls.sendCustomAction("ACTION_SEEK_FORWARD", null)
            WidgetCommand.SWITCH_PLAYER -> dataSource.switchSessionPlayer()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 12_000L
        const val SETTLE_MS = 1_500L
    }
}
