package io.music_assistant.client.widget

import io.music_assistant.client.data.AwayPlayers
import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.discovery.HomeDetector
import io.music_assistant.client.services.SharedMediaSessionManager
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.utils.HasConnectionData
import io.music_assistant.client.utils.NetworkMonitor
import io.music_assistant.client.utils.mapState
import kotlinx.coroutines.flow.StateFlow

/** The app behind a widget press. The player is the one that the media session controls. */
internal class AppPressEnvironment(
    private val dataSource: MainDataSource,
    private val session: SharedMediaSessionManager,
    private val homeDetector: HomeDetector,
    private val awayPlayers: AwayPlayers,
    private val settings: SettingsRepository,
    private val networkMonitor: NetworkMonitor,
    private val updater: NowPlayingWidgetUpdater,
) : PressEnvironment {
    private val awayCheck = AwayCheck(homeDetector)
    override val ready: StateFlow<Boolean> get() = dataSource.apiClient.isReadyForCommands
    override val playerId: StateFlow<String?> = session.sessionPlayer.mapState { it?.playerId }
    override val playerPlaying: Boolean get() = session.sessionPlayer.value?.player?.isPlaying == true

    override fun requestRecovery() = dataSource.apiClient.requestCommandRecovery()

    override suspend fun awaitAwayCheck() {
        val serverId = (dataSource.apiClient.sessionState.value as? HasConnectionData)?.serverInfo?.serverId
        awayCheck.await(
            serverId,
            settings.localOnlyAwayServers.value,
            settings.sendspinEnabled.value,
            networkMonitor.link.value,
            session.autoHostActive.value,
        )
        awaitAwayPlayer(awayPlayers.mode, session.sessionPlayer) { it.isLocal }
    }

    override fun setSearching(searching: Boolean) = homeDetector.setForeground(searching)

    override fun setConnecting(connecting: Boolean) = updater.setConnecting(connecting)

    // The car shows one player, and the session offers no switch there.
    override fun switchPlayer() {
        if (!session.autoHostActive.value) dataSource.switchSessionPlayer()
    }
}
