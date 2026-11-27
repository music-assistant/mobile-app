package io.music_assistant.client.ui.compose.roomcorrection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.server.events.RoomCorrectionProfilesUpdatedEvent
import io.music_assistant.client.data.model.server.events.RoomCorrectionSettingUpdatedEvent
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionProfile
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSetting
import io.music_assistant.client.data.roomcorrection.CommandError
import io.music_assistant.client.data.roomcorrection.RoomCorrectionPlayer
import io.music_assistant.client.data.roomcorrection.commandError
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The saved room corrections of [playerId] and which one it plays. */
internal class RoomCorrectionProfilesViewModel(
    private val playerId: String,
    private val apiClient: ServiceClient,
    private val players: StateFlow<List<RoomCorrectionPlayer>?>,
) : ViewModel() {
    /**
     * [profileId] is kept while room correction is off, and [ownerId] is the player that owns the profiles.
     * [loadError] tells why there are no [profiles].
     */
    data class State(
        val profiles: List<RoomCorrectionProfile>? = null,
        val loadError: CommandError? = null,
        val enabled: Boolean = false,
        val profileId: String? = null,
        val ownerId: String? = null,
        val pausedInGroup: Boolean = false,
        val error: CommandError? = null,
    ) {
        /** Null while room correction is off. */
        val active: RoomCorrectionProfile?
            get() = profiles?.firstOrNull { it.profileId == profileId }?.takeIf { enabled }

        /** The profile the switch in the player menu turns on. */
        val chosen: RoomCorrectionProfile?
            get() = profiles?.firstOrNull { it.profileId == profileId } ?: profiles?.firstOrNull()
    }

    private val _state = MutableStateFlow(State())
    private var settingEvents = 0

    // Loads and follows the server only while something shows the state.
    val state: StateFlow<State> = channelFlow {
        launch {
            // Events sent while the connection was down are lost, so every reconnect loads again.
            apiClient.isReadyForCommands.filter { it }.collect { load() }
        }
        launch {
            // The event names the player that owns the profiles, which can differ from this one.
            apiClient.events.filterIsInstance<RoomCorrectionProfilesUpdatedEvent>().collect { loadProfiles() }
        }
        launch {
            apiClient.events
                .filterIsInstance<RoomCorrectionSettingUpdatedEvent>()
                .filter { it.objectId == playerId || it.objectId == _state.value.ownerId }
                .collect {
                    settingEvents++
                    showSetting(it.data)
                }
        }
        launch {
            players.collect { players ->
                val paused = players.orEmpty().any { it.id == playerId && it.pausedInGroup }
                _state.update { it.copy(pausedInGroup = paused) }
            }
        }
        _state.collect { send(it) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), State())

    fun retry() {
        _state.update { it.copy(loadError = null) }
        viewModelScope.launch { load() }
    }

    /** Plays [profileId], or turns room correction off for null. */
    fun select(profileId: String?) {
        val enabled = profileId != null
        _state.update { it.copy(enabled = enabled, profileId = profileId ?: it.profileId, error = null) }
        set(enabled, profileId)
    }

    /** Turns room correction on with the profile chosen last, or off. */
    fun setEnabled(enabled: Boolean) {
        val profileId = _state.value.chosen?.profileId ?: return
        _state.update { it.copy(enabled = enabled, profileId = profileId, error = null) }
        set(enabled, profileId.takeIf { enabled })
    }

    fun rename(profileId: String, name: String) {
        _state.update { it.copy(error = null) }
        viewModelScope.launch {
            val answer = apiClient.sendRequest(Request.RoomCorrection.renameProfile(profileId, name)).getOrNull()
            val error = commandError(answer)
            val renamed = answer?.takeIf { error == null }?.resultAs<RoomCorrectionProfile>()
            _state.update { current ->
                current.copy(
                    profiles = current.profiles?.map { if (it.profileId == profileId && renamed != null) renamed else it },
                    error = error,
                )
            }
        }
    }

    fun delete(profileId: String) {
        _state.update { it.copy(error = null) }
        viewModelScope.launch {
            val error = commandError(apiClient.sendRequest(Request.RoomCorrection.deleteProfile(profileId)).getOrNull())
            if (error == null) {
                _state.update { current ->
                    current.copy(profiles = current.profiles?.filter { it.profileId != profileId }, error = null)
                }
                // Deleting the profile that plays turns room correction off.
                loadSetting()
            } else {
                _state.update { it.copy(error = error) }
            }
        }
    }

    private fun set(enabled: Boolean, profileId: String?) {
        viewModelScope.launch {
            val events = settingEvents
            val answer = apiClient.sendRequest(Request.RoomCorrection.set(playerId, enabled, profileId)).getOrNull()
            val error = commandError(answer)
            val setting = answer?.takeIf { error == null }?.resultAs<RoomCorrectionSetting>()
            // The answer holds the setting stored before the server waited for playback, so an event meanwhile is newer.
            if (settingEvents == events) setting?.let(::showSetting) ?: loadSetting()
            error?.let { failed -> _state.update { it.copy(error = failed) } }
        }
    }

    private suspend fun load() = coroutineScope {
        _state.update { it.copy(error = null) }
        launch { loadSetting() }
        launch { loadProfiles() }
    }

    private suspend fun loadProfiles() {
        val answer = apiClient.sendRequest(Request.RoomCorrection.profiles(playerId)).getOrNull()
        val error = commandError(answer)
        val profiles = answer?.takeIf { error == null }?.resultAsEach<RoomCorrectionProfile>()
        _state.update {
            when (profiles) {
                null -> it.copy(loadError = error ?: CommandError(""))
                else -> it.copy(profiles = profiles, loadError = null)
            }
        }
    }

    private suspend fun loadSetting() {
        val answer = apiClient.sendRequest(Request.RoomCorrection.setting(playerId)).getOrNull()
        answer?.takeIf { commandError(it) == null }?.resultAs<RoomCorrectionSetting>()?.let(::showSetting)
    }

    private fun showSetting(setting: RoomCorrectionSetting) {
        _state.update {
            it.copy(enabled = setting.enabled, profileId = setting.profileId, ownerId = setting.playerId)
        }
    }
}
