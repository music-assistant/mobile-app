package io.music_assistant.client.ui.compose.home.players

import io.music_assistant.client.api.APICommands
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.model.server.DSP_APPLIED_EVENT_MIN_SCHEMA
import io.music_assistant.client.data.model.server.DspConfig
import io.music_assistant.client.data.model.server.DspConfigPreset
import io.music_assistant.client.data.model.server.EventType
import io.music_assistant.client.data.model.server.events.PlayerDspAppliedEvent
import io.music_assistant.client.data.model.server.events.PlayerDspConfigUpdatedEvent
import io.music_assistant.client.data.model.server.supportsDspApplyPreset
import io.music_assistant.client.data.model.server.supportsDspToggleKeepsPreset
import io.music_assistant.client.data.repository.FakeAiRadioClient
import io.music_assistant.client.ui.compose.home.players.DspSettingsViewModel.DspDialogState
import io.music_assistant.client.utils.myJson
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DspSettingsViewModelTest {
    private var client = client()

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun aChangeIsIgnoredUntilTheFirstIsAnswered() = runTest {
        val viewModel = opened()
        client.holds[APICommands.CONFIG_PLAYERS_DSP_SAVE] = CompletableDeferred()

        viewModel.toggleEnabled(PLAYER)
        viewModel.toggleEnabled(PLAYER)
        viewModel.applyPreset(PLAYER, preset("room", "Room"))
        runCurrent()

        assertEquals(1, client.sent.count { it.command == APICommands.CONFIG_PLAYERS_DSP_SAVE })
    }

    @Test
    fun aFailedSaveShowsTheConfigTheServerKeeps() = runTest {
        val viewModel = opened()
        val kept = STORED.copy(outputGain = -3.0)
        client.failures += APICommands.CONFIG_PLAYERS_DSP_SAVE
        client.results[APICommands.CONFIG_PLAYERS_DSP_GET] = json(kept)

        viewModel.toggleEnabled(PLAYER)
        runCurrent()

        assertEquals(DspDialogState.Content(kept, emptyList(), saveFailed = true), viewModel.state.value)
    }

    @Test
    fun aFailedSaveStaysNamedWhenTheConfigCannotBeReadEither() = runTest {
        val viewModel = opened()
        client.failures += listOf(APICommands.CONFIG_PLAYERS_DSP_SAVE, APICommands.CONFIG_PLAYERS_DSP_GET)

        viewModel.toggleEnabled(PLAYER)
        runCurrent()
        assertEquals(DspDialogState.Error(saveFailed = true), viewModel.state.value)

        client.failures.clear()
        client.ready.value = false
        runCurrent()
        client.ready.value = true
        runCurrent()
        assertEquals(DspDialogState.Content(STORED, emptyList(), saveFailed = true), viewModel.state.value)
    }

    @Test
    fun theNextChangeClearsTheFailedOne() = runTest {
        val viewModel = opened()
        client.failures += APICommands.CONFIG_PLAYERS_DSP_SAVE
        viewModel.toggleEnabled(PLAYER)
        runCurrent()
        client.failures.clear()

        viewModel.toggleEnabled(PLAYER)
        runCurrent()

        assertFalse((viewModel.state.value as DspDialogState.Content).saveFailed)
    }

    @Test
    fun anAppliedPresetClearsTheFailedChange() = runTest {
        val viewModel = opened()
        client.failures += APICommands.CONFIG_PLAYERS_DSP_SAVE
        viewModel.toggleEnabled(PLAYER)
        runCurrent()
        client.failures.clear()

        viewModel.applyPreset(PLAYER, preset("room", "Room"))
        runCurrent()

        assertFalse((viewModel.state.value as DspDialogState.Content).saveFailed)
    }

    @Test
    fun nothingIsSavedFromALostConnectionUntilTheConfigIsReadAgain() = runTest {
        val viewModel = opened()
        val changed = STORED.copy(outputGain = -6.0)
        val answered = CompletableDeferred<Unit>()
        client.results[APICommands.CONFIG_PLAYERS_DSP_GET] = json(changed)
        client.holds[APICommands.CONFIG_PLAYERS_DSP_GET] = answered

        client.ready.value = false
        runCurrent()
        viewModel.toggleEnabled(PLAYER)
        client.ready.value = true
        runCurrent()
        viewModel.applyPreset(PLAYER, preset("room", "Room"))
        runCurrent()
        assertEquals(0, client.sent.count { it.command == APICommands.CONFIG_PLAYERS_DSP_SAVE })

        answered.complete(Unit)
        runCurrent()
        viewModel.toggleEnabled(PLAYER)
        runCurrent()

        assertEquals(
            Request.Dsp.savePlayerConfig(PLAYER, changed.copy(enabled = false)).args,
            client.sent.single { it.command == APICommands.CONFIG_PLAYERS_DSP_SAVE }.args,
        )
    }

    @Test
    fun aChangeOnAnotherClientShowsForItsPlayerOnly() = runTest {
        val viewModel = opened()
        val changed = STORED.copy(outputGain = -6.0)

        client.eventFlow.emit(PlayerDspConfigUpdatedEvent(EventType.PLAYER_DSP_CONFIG_UPDATED, "other", changed))
        runCurrent()
        assertEquals(STORED, shown(viewModel))

        client.eventFlow.emit(PlayerDspConfigUpdatedEvent(EventType.PLAYER_DSP_CONFIG_UPDATED, PLAYER, changed))
        runCurrent()
        assertEquals(changed, shown(viewModel))
    }

    @Test
    fun aStalledScreenNeverHoldsUpTheEvents() = runTest {
        val viewModel = opened(StandardTestDispatcher(testScheduler))
        val configs = List(30) { STORED.copy(outputGain = -it.toDouble()) }

        // The screen's thread gets no turn until all events are sent.
        assertTrue(
            configs.all {
                client.eventFlow.tryEmit(PlayerDspConfigUpdatedEvent(EventType.PLAYER_DSP_CONFIG_UPDATED, PLAYER, it))
            },
        )
        runCurrent()

        assertEquals(configs.last(), shown(viewModel))
    }

    @Test
    fun theConfigIsReadAgainAfterAReconnect() = runTest {
        val viewModel = opened()
        val changed = STORED.copy(outputGain = -6.0)
        client.ready.value = false
        client.results[APICommands.CONFIG_PLAYERS_DSP_GET] = json(changed)

        client.ready.value = true
        runCurrent()

        assertEquals(changed, shown(viewModel))
    }

    @Test
    fun aReconnectWhileASaveWaitsKeepsTheSaveRunning() = runTest {
        val viewModel = opened()
        client.holds[APICommands.CONFIG_PLAYERS_DSP_SAVE] = CompletableDeferred()
        viewModel.toggleEnabled(PLAYER)
        runCurrent()

        client.ready.value = false
        client.ready.value = true
        runCurrent()

        assertTrue((viewModel.state.value as DspDialogState.Content).saving)
    }

    @Test
    fun aChangeOnAnotherClientWhileTheDialogLoadsIsKept() = runTest {
        val viewModel = viewModel()
        val loaded = CompletableDeferred<Unit>()
        client.holds[APICommands.CONFIG_PLAYERS_DSP_GET] = loaded
        val changed = STORED.copy(outputGain = -6.0)

        viewModel.load(PLAYER)
        runCurrent()
        client.eventFlow.emit(PlayerDspConfigUpdatedEvent(EventType.PLAYER_DSP_CONFIG_UPDATED, PLAYER, changed))
        loaded.complete(Unit)
        runCurrent()

        assertEquals(changed, shown(viewModel))
    }

    @Test
    fun aPresetAnswerKeepsANewerChangeFromAnotherClient() = runTest {
        val viewModel = opened()
        val answered = CompletableDeferred<Unit>()
        client.holds[APICommands.CONFIG_PLAYERS_DSP_SAVE] = answered
        val newer = STORED.copy(outputGain = -6.0)

        viewModel.applyPreset(PLAYER, preset("room", "Room"))
        runCurrent()
        client.eventFlow.emit(PlayerDspConfigUpdatedEvent(EventType.PLAYER_DSP_CONFIG_UPDATED, PLAYER, newer))
        answered.complete(Unit)
        runCurrent()

        assertEquals(newer, shown(viewModel))
    }

    @Test
    fun onlyTheAppliedEventOfTheShownPlayerEndsAChange() = runTest {
        client = client(DSP_APPLIED_EVENT_MIN_SCHEMA)
        val viewModel = opened()
        viewModel.toggleEnabled(PLAYER)
        runCurrent()

        client.eventFlow.emit(PlayerDspAppliedEvent(EventType.PLAYER_DSP_APPLIED, "other", 0.0))
        runCurrent()
        assertTrue(viewModel.applyingShown.value)

        client.eventFlow.emit(PlayerDspAppliedEvent(EventType.PLAYER_DSP_APPLIED, PLAYER, 0.0))
        runCurrent()
        assertFalse(viewModel.applyingShown.value)
    }

    @Test
    fun aChangeOnAnotherClientShowsAsApplyingUntilItIsHeard() = runTest {
        client = client(DSP_APPLIED_EVENT_MIN_SCHEMA)
        val viewModel = opened()
        assertFalse(viewModel.applyingShown.value)

        client.eventFlow.emit(PlayerDspConfigUpdatedEvent(EventType.PLAYER_DSP_CONFIG_UPDATED, PLAYER, STORED))
        runCurrent()
        assertTrue(viewModel.applyingShown.value)

        client.eventFlow.emit(PlayerDspAppliedEvent(EventType.PLAYER_DSP_APPLIED, PLAYER, 0.0))
        runCurrent()
        assertFalse(viewModel.applyingShown.value)
    }

    @Test
    fun anOlderServerShowsAChangeAsApplyingOnlyWhileItIsSaved() = runTest {
        client = client(DSP_APPLIED_EVENT_MIN_SCHEMA - 1)
        val viewModel = opened()
        val answered = CompletableDeferred<Unit>()
        client.holds[APICommands.CONFIG_PLAYERS_DSP_SAVE] = answered

        viewModel.toggleEnabled(PLAYER)
        runCurrent()
        assertTrue(viewModel.applyingShown.value)

        answered.complete(Unit)
        runCurrent()
        client.eventFlow.emit(PlayerDspConfigUpdatedEvent(EventType.PLAYER_DSP_CONFIG_UPDATED, PLAYER, STORED))
        runCurrent()
        assertFalse(viewModel.applyingShown.value)
    }

    @Test
    fun applyPresetSupportStartsAtSchema38() {
        assertFalse(supportsDspApplyPreset(null))
        assertFalse(supportsDspApplyPreset(37))
        assertTrue(supportsDspApplyPreset(38))
        assertTrue(supportsDspApplyPreset(53))
    }

    @Test
    fun toggleKeepsPresetSupportStartsAtSchema85() {
        assertFalse(supportsDspToggleKeepsPreset(null))
        assertFalse(supportsDspToggleKeepsPreset(84))
        assertTrue(supportsDspToggleKeepsPreset(85))
        assertTrue(supportsDspToggleKeepsPreset(91))
    }

    @Test
    fun dspConfigDecodingSupportsAbsentNullAndPresentPresetId() {
        val base = buildJsonObject {
            put("enabled", true)
            put("input_gain", 0.0)
            put("output_gain", 0.0)
            put("filters", JsonArray(emptyList()))
        }

        assertNull(myJson.decodeFromJsonElement<DspConfig>(base).presetId)
        assertNull(
            myJson.decodeFromJsonElement<DspConfig>(
                JsonObject(base + ("preset_id" to JsonNull)),
            ).presetId,
        )
        assertEquals(
            "modern",
            myJson.decodeFromJsonElement<DspConfig>(
                JsonObject(base + ("preset_id" to JsonPrimitive("modern"))),
            ).presetId,
        )
    }

    @Test
    fun serverPresetIdResolvesToDisplayedPresetKey() {
        val matchingPreset = preset("room", "Room")
        val otherPreset = preset("studio", "Studio")

        assertEquals(
            "room" to "Room",
            appliedDspPresetKey(
                DspConfig(presetId = "room"),
                listOf(matchingPreset, otherPreset),
            ),
        )
        assertNull(appliedDspPresetKey(DspConfig(presetId = "missing"), listOf(matchingPreset)))
        assertNull(appliedDspPresetKey(DspConfig(), listOf(matchingPreset)))
    }

    private fun preset(id: String?, name: String) = DspConfigPreset(
        name = name,
        config = DspConfig(filters = JsonArray(emptyList())),
        presetId = id,
    )

    @Test
    fun aPresetAnswerReplacesAChangeSeenBeforeThePresetWasPicked() = runTest {
        val viewModel = opened()
        client.eventFlow.emit(
            PlayerDspConfigUpdatedEvent(EventType.PLAYER_DSP_CONFIG_UPDATED, PLAYER, STORED.copy(outputGain = -6.0)),
        )
        runCurrent()

        viewModel.applyPreset(PLAYER, preset("room", "Room"))
        runCurrent()

        assertEquals(STORED.copy(enabled = false), shown(viewModel))
    }

    private fun client(schemaVersion: Int? = null) = FakeAiRadioClient(
        mutableMapOf(
            APICommands.CONFIG_PLAYERS_DSP_GET to json(STORED),
            APICommands.CONFIG_PLAYERS_DSP_SAVE to json(STORED.copy(enabled = false)),
            APICommands.CONFIG_DSP_PRESETS_GET to "[]",
        ),
        schemaVersion,
    )

    private fun TestScope.viewModel(
        main: TestDispatcher = UnconfinedTestDispatcher(testScheduler),
    ): DspSettingsViewModel {
        Dispatchers.setMain(main)
        return DspSettingsViewModel(client)
    }

    private fun TestScope.opened(
        main: TestDispatcher = UnconfinedTestDispatcher(testScheduler),
    ): DspSettingsViewModel = viewModel(main).apply {
        load(PLAYER)
        runCurrent()
    }

    private fun shown(viewModel: DspSettingsViewModel) = (viewModel.state.value as DspDialogState.Content).config

    private fun json(config: DspConfig) = myJson.encodeToString(DspConfig.serializer(), config)

    private companion object {
        const val PLAYER = "kitchen"
        val STORED = DspConfig(enabled = true, filters = JsonArray(emptyList()))
    }
}
