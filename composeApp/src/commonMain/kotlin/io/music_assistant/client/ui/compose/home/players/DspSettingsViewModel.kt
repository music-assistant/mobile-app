package io.music_assistant.client.ui.compose.home.players

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.api.followEvents
import io.music_assistant.client.data.model.server.DspConfig
import io.music_assistant.client.data.model.server.DspConfigPreset
import io.music_assistant.client.data.model.server.events.PlayerDspAppliedEvent
import io.music_assistant.client.data.model.server.events.PlayerDspConfigUpdatedEvent
import io.music_assistant.client.data.model.server.supportsDspAppliedEvent
import io.music_assistant.client.data.model.server.supportsDspApplyPreset
import io.music_assistant.client.data.model.server.supportsDspToggleKeepsPreset
import io.music_assistant.client.utils.HasConnectionData
import io.music_assistant.client.utils.resultAs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Resolves the server-reported active preset id to the (id, name) key shown as a checkmark. */
internal fun appliedDspPresetKey(
    config: DspConfig,
    presets: List<DspConfigPreset>,
): Pair<String?, String>? = config.presetId?.let { presetId ->
    presets.firstOrNull { it.presetId == presetId }?.let { it.presetId to it.name }
}

class DspSettingsViewModel(
    private val apiClient: ServiceClient,
) : ViewModel() {
    sealed class DspDialogState {
        open val saveFailed: Boolean get() = false

        data object Loading : DspDialogState()
        data class Content(
            val config: DspConfig,
            val presets: List<DspConfigPreset>,
            val appliedPresetKey: Pair<String?, String>? = null,
            val saving: Boolean = false,
            /** False from a lost connection until the config is read again, because a save replaces all of it. */
            val upToDate: Boolean = true,
            override val saveFailed: Boolean = false,
        ) : DspDialogState() {
            val editable get() = upToDate && !saving
        }

        data class Error(override val saveFailed: Boolean = false) : DspDialogState()
    }

    private val log = Logger.withTag("DspSettingsViewModel")
    private val _state = MutableStateFlow<DspDialogState>(DspDialogState.Loading)
    val state = _state.asStateFlow()
    private val applying = DspApplying(viewModelScope)

    /** Whether a change of the shown player is still on its way to the listener. */
    val applyingShown = applying.shown
    private var following: Job? = null
    private var shownPlayerId: String? = null
    private var eventConfig: DspConfig? = null

    fun load(playerId: String) {
        shownPlayerId = playerId
        following?.cancel()
        applying.follow(playerId)
        _state.value = DspDialogState.Loading
        following = viewModelScope.launch {
            // Other clients change the config too. Followed before the config is read below.
            followEvents(
                apiClient.events
                    .filter { it is PlayerDspConfigUpdatedEvent || it is PlayerDspAppliedEvent }
                    .filter { it.objectId == playerId },
            ) { event ->
                when (event) {
                    is PlayerDspConfigUpdatedEvent -> {
                        if (toldWhenHeard()) applying.changed()
                        eventConfig = event.data
                        _state.update { state ->
                            (state as? DspDialogState.Content)?.copy(
                                config = event.data,
                                appliedPresetKey = appliedDspPresetKey(event.data, state.presets),
                            ) ?: state
                        }
                    }

                    is PlayerDspAppliedEvent -> event.data?.let(applying::heard)
                }
            }
            // Events sent while the connection was down are lost, so every reconnect reads the config again.
            apiClient.isReadyForCommands.collectLatest { ready ->
                if (ready) {
                    read(playerId)
                } else {
                    _state.update { (it as? DspDialogState.Content)?.copy(upToDate = false) ?: it }
                }
            }
        }
    }

    fun close() {
        following?.cancel()
        applying.stop()
        shownPlayerId = null
    }

    fun toggleEnabled(playerId: String) {
        // A save sends the whole config, so one that starts before the last answer could drop that change.
        val current = (_state.value as? DspDialogState.Content)?.takeIf { it.editable } ?: return
        // Newer servers keep the active preset across an on/off toggle; older ones clear it on any save.
        val keepPreset = supportsDspToggleKeepsPreset(schemaVersion())
        val newConfig = current.config.copy(
            enabled = !current.config.enabled,
            presetId = current.config.presetId.takeIf { keepPreset },
        )
        _state.update {
            current.copy(
                config = newConfig,
                appliedPresetKey = current.appliedPresetKey.takeIf { keepPreset },
                saving = true,
                saveFailed = false,
            )
        }
        viewModelScope.launch {
            val saved = applying.whileSaving(toldWhenHeard()) {
                save(Request.Dsp.savePlayerConfig(playerId, newConfig))
            }
            when {
                saved == null -> reloadConfig(playerId)
                playerId == shownPlayerId -> _state.update { state ->
                    when {
                        // The server decides whether the preset survives. Keep a newer config that an event brought.
                        state is DspDialogState.Content && state.config == newConfig -> state.copy(
                            config = saved,
                            appliedPresetKey = appliedDspPresetKey(saved, state.presets),
                            saving = false,
                        )
                        state is DspDialogState.Content -> state.copy(saving = false)
                        else -> state
                    }
                }
            }
        }
    }

    fun applyPreset(playerId: String, preset: DspConfigPreset) {
        val current = (_state.value as? DspDialogState.Content)?.takeIf { it.editable } ?: return
        val presetId = preset.presetId
        val useApplyPreset = presetId != null && supportsDspApplyPreset(schemaVersion())
        eventConfig = null
        _state.value = current.copy(saving = true, saveFailed = false)
        viewModelScope.launch {
            val saved = applying.whileSaving(toldWhenHeard()) {
                if (useApplyPreset) {
                    save(Request.Dsp.applyPreset(playerId, presetId))
                } else {
                    save(Request.Dsp.savePlayerConfig(playerId, preset.config.copy(enabled = true)))
                }
            }
            when {
                saved == null -> reloadConfig(playerId)
                playerId != shownPlayerId -> Unit
                // A change from another client that arrived before this answer is the newer config.
                eventConfig?.let { it != saved } == true ->
                    _state.update { state -> (state as? DspDialogState.Content)?.copy(saving = false) ?: state }
                else -> {
                    _state.value = current.copy(
                        config = saved,
                        appliedPresetKey = if (useApplyPreset) {
                            appliedDspPresetKey(saved, current.presets)
                        } else {
                            presetId to preset.name
                        },
                        saveFailed = false,
                    )
                    if (!useApplyPreset) {
                        // Legacy servers can't report the active preset; show a transient checkmark.
                        delay(1000)
                        _state.update { state ->
                            (state as? DspDialogState.Content)?.copy(appliedPresetKey = null) ?: state
                        }
                    }
                }
            }
        }
    }

    private suspend fun read(playerId: String) {
        eventConfig = null
        try {
            val (stored, presets) = coroutineScope {
                val configDeferred = async { getConfig(playerId) }
                val presetsDeferred = async {
                    apiClient.sendRequest(Request.Dsp.getPresets()).getOrNull()?.resultAs<List<DspConfigPreset>>()
                        .orEmpty()
                }
                configDeferred.await() to presetsDeferred.await()
            }
            // An event that arrived while the config was read is at least as new as the answer.
            val config = eventConfig ?: stored
            if (config != null) {
                val uniquePresets = presets.distinctBy { it.presetId to it.name }
                val shown = _state.value
                _state.value = DspDialogState.Content(
                    config = config,
                    presets = uniquePresets,
                    // Servers with apply_preset support report the active preset id in the
                    // config. Older servers never set it, so this is simply null there.
                    appliedPresetKey = appliedDspPresetKey(config, uniquePresets),
                    saving = (shown as? DspDialogState.Content)?.saving == true,
                    saveFailed = shown.saveFailed,
                )
            } else {
                _state.update { DspDialogState.Error(it.saveFailed) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _state.update { DspDialogState.Error(it.saveFailed) }
        }
    }

    /** Shows the config the server stores, which a failed save may still have changed. */
    private suspend fun reloadConfig(playerId: String) {
        val config = getConfig(playerId)
        if (playerId != shownPlayerId) return
        _state.update { state ->
            when {
                state is DspDialogState.Loading -> state
                state is DspDialogState.Content && config != null -> state.copy(
                    config = config,
                    appliedPresetKey = appliedDspPresetKey(config, state.presets),
                    saving = false,
                    saveFailed = true,
                )
                else -> DspDialogState.Error(saveFailed = true)
            }
        }
    }

    private fun toldWhenHeard(): Boolean = supportsDspAppliedEvent(schemaVersion())

    private fun schemaVersion(): Int? =
        (apiClient.sessionState.value as? HasConnectionData)?.serverInfo?.schemaVersion

    private suspend fun getConfig(playerId: String): DspConfig? =
        apiClient.sendRequest(Request.Dsp.getPlayerConfig(playerId)).getOrNull()?.resultAs<DspConfig>()

    private suspend fun save(request: Request): DspConfig? = apiClient.sendRequest(request)
        .onFailure { log.w(it) { "Could not save the DSP config" } }
        .getOrNull()?.resultAs<DspConfig>()
}
