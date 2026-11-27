package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.api.APICommands
import io.music_assistant.client.data.model.server.EventType
import io.music_assistant.client.data.model.server.events.RoomCorrectionProfilesUpdatedEvent
import io.music_assistant.client.data.model.server.events.RoomCorrectionSettingUpdatedEvent
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionProfile
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSetting
import io.music_assistant.client.data.roomcorrection.CommandError
import io.music_assistant.client.data.roomcorrection.FakeRoomCorrectionClient
import io.music_assistant.client.data.roomcorrection.RoomCorrectionPlayer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RoomCorrectionProfilesViewModelTest {
    private val client = FakeRoomCorrectionClient(
        mutableMapOf(
            APICommands.ROOM_CORRECTION_PROFILES_LIST to PROFILES,
            APICommands.ROOM_CORRECTION_GET to """{"player_id": "owner", "enabled": true, "profile_id": "p2"}""",
            APICommands.ROOM_CORRECTION_SET to null,
            APICommands.ROOM_CORRECTION_PROFILES_RENAME to """{"profile_id": "p1", "name": "Desk"}""",
            APICommands.ROOM_CORRECTION_PROFILES_DELETE to null,
        ),
    )

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(
        main: TestDispatcher = UnconfinedTestDispatcher(testScheduler),
    ): RoomCorrectionProfilesViewModel {
        Dispatchers.setMain(main)
        return RoomCorrectionProfilesViewModel(
            "player",
            client,
            MutableStateFlow<List<RoomCorrectionPlayer>?>(null),
        )
    }

    /** Shows the state like a screen does, until the returned job is cancelled. */
    private fun TestScope.show(viewModel: RoomCorrectionProfilesViewModel): Job =
        backgroundScope.launch { viewModel.state.collect {} }.also { runCurrent() }

    private fun sent(command: String) = client.sent.filter { it.command == command }

    @Test
    fun `the profiles and the one that plays load once the state is shown`() = runTest {
        val viewModel = viewModel()
        assertTrue(client.sent.isEmpty())

        show(viewModel)

        val state = viewModel.state.value
        assertEquals(listOf("p1", "p2"), state.profiles?.map { it.profileId })
        assertEquals("p2", state.active?.profileId)
        assertEquals("owner", state.ownerId)
    }

    @Test
    fun `a server without room correction is told apart from a failed load`() = runTest {
        val viewModel = viewModel()
        client.unknown += listOf(APICommands.ROOM_CORRECTION_PROFILES_LIST, APICommands.ROOM_CORRECTION_GET)

        show(viewModel)

        assertNull(viewModel.state.value.profiles)
        assertEquals(CommandError.UNSUPPORTED, viewModel.state.value.loadError?.code)
    }

    @Test
    fun `a failed load goes away once the profiles load`() = runTest {
        val viewModel = viewModel()
        client.failures += APICommands.ROOM_CORRECTION_PROFILES_LIST
        show(viewModel)
        assertEquals(CommandError.CONNECTION, viewModel.state.value.loadError?.code)

        client.failures.clear()
        viewModel.retry()
        runCurrent()

        assertNull(viewModel.state.value.loadError)
        assertEquals(2, viewModel.state.value.profiles?.size)
    }

    @Test
    fun `a setting that does not load is not shown as off until a retry loads it`() = runTest {
        val viewModel = viewModel()
        client.failures += APICommands.ROOM_CORRECTION_GET
        show(viewModel)
        assertFalse(viewModel.state.value.loaded)
        assertEquals(CommandError.CONNECTION, viewModel.state.value.settingError?.code)

        client.failures.clear()
        viewModel.retry()
        runCurrent()

        assertTrue(viewModel.state.value.loaded)
        assertNull(viewModel.state.value.settingError)
        assertEquals("p2", viewModel.state.value.active?.profileId)
    }

    @Test
    fun `only deleting the last correction of a measurement deletes its kept recordings`() {
        val sofa = RoomCorrectionProfile("p1", "Sofa", sessionId = "s1", recordingsKept = true)
        val desk = sofa.copy(profileId = "p2")
        val bed = RoomCorrectionProfile("p3", "Bed", sessionId = "s2")

        assertFalse(RoomCorrectionProfilesViewModel.State(listOf(sofa, desk, bed)).deletesRecordings(sofa))
        val state = RoomCorrectionProfilesViewModel.State(listOf(sofa, bed))
        assertTrue(state.deletesRecordings(sofa))
        assertFalse(state.deletesRecordings(bed))
    }

    @Test
    fun `a profile the app cannot read leaves the others`() = runTest {
        val viewModel = viewModel()
        client.results[APICommands.ROOM_CORRECTION_PROFILES_LIST] = """[{"profile_id": "p1"}, $BED]"""

        show(viewModel)

        assertEquals(listOf("p2"), viewModel.state.value.profiles?.map { it.profileId })
    }

    @Test
    fun `nothing is loaded again once the state is no longer shown`() = runTest {
        val viewModel = viewModel()
        show(viewModel).cancel()
        runCurrent()
        client.sent.clear()

        client.ready.value = false
        client.ready.value = true
        runCurrent()

        assertTrue(client.sent.isEmpty())
    }

    @Test
    fun `a profiles event of any player loads the profiles again`() = runTest {
        val viewModel = viewModel()
        show(viewModel)
        client.results[APICommands.ROOM_CORRECTION_PROFILES_LIST] = "[]"

        client.eventFlow.emit(
            RoomCorrectionProfilesUpdatedEvent(EventType.ROOM_CORRECTION_PROFILES_UPDATED, "owner", emptyList()),
        )
        runCurrent()

        assertEquals(emptyList(), viewModel.state.value.profiles)
    }

    @Test
    fun `a setting event counts for this player and the owner of its profiles only`() = runTest {
        val viewModel = viewModel()
        show(viewModel)
        val off = RoomCorrectionSetting("owner", enabled = false, profileId = "p2")

        client.eventFlow.emit(
            RoomCorrectionSettingUpdatedEvent(EventType.ROOM_CORRECTION_SETTING_UPDATED, "other", off),
        )
        runCurrent()
        assertTrue(viewModel.state.value.enabled)
        client.eventFlow.emit(
            RoomCorrectionSettingUpdatedEvent(EventType.ROOM_CORRECTION_SETTING_UPDATED, "owner", off),
        )
        runCurrent()

        assertFalse(viewModel.state.value.enabled)
        assertNull(viewModel.state.value.active)
    }

    @Test
    fun `a stalled screen never holds up the events`() = runTest {
        val viewModel = viewModel(StandardTestDispatcher(testScheduler))
        show(viewModel)
        val settings = List(30) { RoomCorrectionSetting("owner", enabled = true, profileId = "p${it % 2 + 1}") } +
            RoomCorrectionSetting("owner", enabled = false, profileId = "p1")

        // The screen's thread gets no turn until all events are sent.
        assertTrue(
            settings.all {
                client.eventFlow.tryEmit(
                    RoomCorrectionProfilesUpdatedEvent(EventType.ROOM_CORRECTION_PROFILES_UPDATED, "owner", emptyList()),
                ) && client.eventFlow.tryEmit(
                    RoomCorrectionSettingUpdatedEvent(EventType.ROOM_CORRECTION_SETTING_UPDATED, "owner", it),
                )
            },
        )
        runCurrent()

        assertFalse(viewModel.state.value.enabled)
    }

    @Test
    fun `turning room correction off names no profile`() = runTest {
        val viewModel = viewModel()
        show(viewModel)

        viewModel.select(null)
        runCurrent()

        val args = sent(APICommands.ROOM_CORRECTION_SET).single().args!!
        assertEquals("false", args.getValue("enabled").jsonPrimitive.content)
        assertFalse("profile_id" in args)
    }

    @Test
    fun `a setting event that arrives before the answer of a change is kept`() = runTest {
        val viewModel = viewModel()
        show(viewModel)
        val answered = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SET] = answered
        client.results[APICommands.ROOM_CORRECTION_SET] = """{"player_id": "owner", "enabled": true, "profile_id": "p1"}"""

        viewModel.select("p1")
        runCurrent()
        client.eventFlow.emit(
            RoomCorrectionSettingUpdatedEvent(
                EventType.ROOM_CORRECTION_SETTING_UPDATED,
                "owner",
                RoomCorrectionSetting("owner", enabled = false, profileId = "p1"),
            ),
        )
        answered.complete(Unit)
        runCurrent()

        assertFalse(viewModel.state.value.enabled)
    }

    @Test
    fun `a refused change shows its error and what the server kept`() = runTest {
        val viewModel = viewModel()
        show(viewModel)
        client.errors[APICommands.ROOM_CORRECTION_SET] = "unknown_profile"

        viewModel.select("p1")
        runCurrent()

        assertEquals("unknown_profile", viewModel.state.value.error?.code)
        assertEquals("p2", viewModel.state.value.active?.profileId)
    }

    @Test
    fun `a rename shows the name the server gave`() = runTest {
        val viewModel = viewModel()
        show(viewModel)

        viewModel.rename("p1", "desk")
        runCurrent()

        assertEquals(listOf("Desk", "Bed"), viewModel.state.value.profiles?.map { it.name })
    }

    @Test
    fun `deleting the profile that plays reads the setting again`() = runTest {
        val viewModel = viewModel()
        show(viewModel)
        client.results[APICommands.ROOM_CORRECTION_GET] = """{"player_id": "owner", "enabled": false}"""

        viewModel.delete("p2")
        runCurrent()

        assertEquals(listOf("p1"), viewModel.state.value.profiles?.map { it.profileId })
        assertFalse(viewModel.state.value.enabled)
    }

    private companion object {
        const val BED = """{"profile_id": "p2", "name": "Bed"}"""
        const val PROFILES = """[{"profile_id": "p1", "name": "Sofa"}, $BED]"""
    }
}
