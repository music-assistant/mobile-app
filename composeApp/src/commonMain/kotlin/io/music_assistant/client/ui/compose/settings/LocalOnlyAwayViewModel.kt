package io.music_assistant.client.ui.compose.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.discovery.HomeDetector
import io.music_assistant.client.discovery.HomePresence
import io.music_assistant.client.settings.SettingsRepository
import io.music_assistant.client.utils.HasConnectionData
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * The "only this device when away" setting of the connected server. It can be turned on anywhere.
 * A server that no network shows leaves the user away everywhere, so the screen warns with [presence].
 */
class LocalOnlyAwayViewModel(
    apiClient: ServiceClient,
    private val settings: SettingsRepository,
    homeDetector: HomeDetector,
) : ViewModel() {
    private val serverId: StateFlow<String?> = apiClient.sessionState
        .map { (it as? HasConnectionData)?.serverInfo?.serverId }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val enabled: StateFlow<Boolean> = combine(serverId, settings.localOnlyAwayServers) { id, servers -> id in servers }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** The setting belongs to a server, so there is nothing to change without one. */
    val hasServer: StateFlow<Boolean> = serverId.map { it != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Whether this network shows the server, while the screen collects. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val presence: StateFlow<HomePresence> = serverId
        .flatMapLatest { id -> id?.let(homeDetector::lookFor) ?: flowOf(HomePresence.UNKNOWN) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), HomePresence.UNKNOWN)

    fun setEnabled(enabled: Boolean) {
        serverId.value?.let { settings.setLocalOnlyAway(it, enabled) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
