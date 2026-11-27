package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.api.APICommands
import io.music_assistant.client.data.roomcorrection.CommandError
import io.music_assistant.client.data.roomcorrection.FakeRoomCorrectionClient
import io.music_assistant.client.ui.utils.PickedTextFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RoomCorrectionCalibrationViewModelTest {
    private val client = FakeRoomCorrectionClient(
        mutableMapOf(
            APICommands.ROOM_CORRECTION_CALIBRATION_LIST to """[{"calibration_id": "c1", "name": "UMIK-1"}]""",
            APICommands.ROOM_CORRECTION_CALIBRATION_ADD to """{"calibration_id": "c2", "name": "ECM8000"}""",
            APICommands.ROOM_CORRECTION_CALIBRATION_REMOVE to null,
            APICommands.ROOM_CORRECTION_SESSION_SET_CALIBRATION to null,
        ),
    )

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): RoomCorrectionCalibrationViewModel {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        return RoomCorrectionCalibrationViewModel("s1", client)
    }

    @Test
    fun `a server without calibration files says it needs an update`() = runTest {
        client.unknown += APICommands.ROOM_CORRECTION_CALIBRATION_LIST
        val viewModel = viewModel()
        runCurrent()

        assertNull(viewModel.state.value.calibrations)
        assertEquals(CommandError.UNSUPPORTED, viewModel.state.value.loadError?.code)
    }

    @Test
    fun `a file too large for the server is refused before it is sent`() = runTest {
        val viewModel = viewModel()
        runCurrent()

        viewModel.add(PickedTextFile.TooLarge)

        assertEquals(RoomCorrectionCalibrationViewModel.TOO_LARGE_FILE_ERROR, viewModel.state.value.error?.code)
    }

    @Test
    fun `an added file is stored and the measurement uses it`() = runTest {
        val viewModel = viewModel()
        runCurrent()

        viewModel.add(PickedTextFile.Read("ecm8000.txt", "20 0.5\n"))
        runCurrent()

        assertEquals(listOf("c2", "c1"), viewModel.state.value.calibrations?.map { it.id })
        val set = client.sent.last()
        assertEquals(APICommands.ROOM_CORRECTION_SESSION_SET_CALIBRATION, set.command)
        assertEquals(JsonPrimitive("c2"), set.args?.get("calibration_id"))
    }

    @Test
    fun `a refused file is not used and tells why`() = runTest {
        client.errors[APICommands.ROOM_CORRECTION_CALIBRATION_ADD] = "invalid_calibration"
        val viewModel = viewModel()
        runCurrent()

        viewModel.add(PickedTextFile.Read("notes.txt", "hello"))
        runCurrent()

        assertEquals("invalid_calibration", viewModel.state.value.error?.code)
        assertTrue(client.sent.none { it.command == APICommands.ROOM_CORRECTION_SESSION_SET_CALIBRATION })
    }

    @Test
    fun `a picked file that is gone tells so and leaves the list`() = runTest {
        val viewModel = viewModel()
        runCurrent()
        client.results[APICommands.ROOM_CORRECTION_CALIBRATION_LIST] = "[]"
        client.errors[APICommands.ROOM_CORRECTION_SESSION_SET_CALIBRATION] = "invalid_calibration"

        viewModel.pick("c1")
        runCurrent()

        assertEquals(RoomCorrectionCalibrationViewModel.REMOVED_FILE_ERROR, viewModel.state.value.error?.code)
        assertEquals(emptyList(), viewModel.state.value.calibrations)
    }

    @Test
    fun `removing the file in use leaves the measurement without one`() = runTest {
        val viewModel = viewModel()
        runCurrent()

        viewModel.remove("c1", inUse = true)
        runCurrent()

        assertEquals(emptyList(), viewModel.state.value.calibrations)
        val set = client.sent.last()
        assertEquals(APICommands.ROOM_CORRECTION_SESSION_SET_CALIBRATION, set.command)
        assertEquals(JsonNull, set.args?.get("calibration_id"))
    }

    @Test
    fun `a file the server did not remove stays in the list and in use`() = runTest {
        client.errors[APICommands.ROOM_CORRECTION_CALIBRATION_REMOVE] = "invalid_calibration"
        val viewModel = viewModel()
        runCurrent()

        viewModel.remove("c1", inUse = true)
        runCurrent()

        assertEquals(listOf("c1"), viewModel.state.value.calibrations?.map { it.id })
        assertTrue(client.sent.none { it.command == APICommands.ROOM_CORRECTION_SESSION_SET_CALIBRATION })
    }
}
