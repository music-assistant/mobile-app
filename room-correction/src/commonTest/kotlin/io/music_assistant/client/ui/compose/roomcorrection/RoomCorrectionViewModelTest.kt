package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.api.APICommands
import io.music_assistant.client.data.model.server.EventType
import io.music_assistant.client.data.model.server.KEEP_RECORDINGS_MIN_SCHEMA
import io.music_assistant.client.data.model.server.ROOM_CORRECTION_MIN_SCHEMA
import io.music_assistant.client.data.model.server.events.RoomCorrectionSessionUpdatedEvent
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionState
import io.music_assistant.client.data.model.server.roomcorrection.SOUND_NEUTRAL
import io.music_assistant.client.data.model.server.roomcorrection.SOUND_WARM
import io.music_assistant.client.data.model.server.roomcorrection.Sound
import io.music_assistant.client.data.roomcorrection.BUILT_IN_MIC_FAILURE
import io.music_assistant.client.data.roomcorrection.CaptureInbound
import io.music_assistant.client.data.roomcorrection.CaptureInput
import io.music_assistant.client.data.roomcorrection.FakeCaptureLink
import io.music_assistant.client.data.roomcorrection.FakeMicrophone
import io.music_assistant.client.data.roomcorrection.FakeRoomCorrectionClient
import io.music_assistant.client.data.roomcorrection.MIC_ROUTE_CHANGED_FAILURE
import io.music_assistant.client.data.roomcorrection.RoomCorrectionCapture
import io.music_assistant.client.data.roomcorrection.RoomCorrectionLink
import io.music_assistant.client.data.roomcorrection.directSession
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.utils.myJson
import io.music_assistant.client.webrtc.model.RemoteId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RoomCorrectionViewModelTest {
    private val client = FakeRoomCorrectionClient(
        mutableMapOf(
            APICommands.ROOM_CORRECTION_SESSION_START to WAITING,
            APICommands.ROOM_CORRECTION_SESSION_GET to WAITING,
            APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME to null,
            APICommands.ROOM_CORRECTION_SESSION_LEVEL_START to null,
            APICommands.ROOM_CORRECTION_SESSION_LEVEL_STOP to null,
            APICommands.ROOM_CORRECTION_SESSION_CANCEL to null,
            APICommands.ROOM_CORRECTION_SESSION_PREVIEW to null,
            APICommands.ROOM_CORRECTION_SESSION_MEASURE to null,
            APICommands.ROOM_CORRECTION_SESSION_LIST to "[]",
            APICommands.ROOM_CORRECTION_SESSION_DISCARD to null,
            APICommands.ROOM_CORRECTION_PROFILES_SAVE to null,
            APICommands.ROOM_CORRECTION_SESSION_PREVIEW to null,
            APICommands.ROOM_CORRECTION_SESSION_DESIGN to null,
            APICommands.ROOM_CORRECTION_CALIBRATION_LIST to "[]",
            APICommands.ROOM_CORRECTION_PROFILES_EDIT to null,
            APICommands.ROOM_CORRECTION_SESSION_SET_CALIBRATION to null,
        ),
    )
    private val microphone = FakeMicrophone()
    private val links = mutableListOf<FakeCaptureLink>()

    init {
        client.sessionState.value = directSession(ROOM_CORRECTION_MIN_SCHEMA)
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(
        opening: RoomCorrectionLink? = null,
        main: TestDispatcher = UnconfinedTestDispatcher(testScheduler),
    ): RoomCorrectionViewModel {
        Dispatchers.setMain(main)
        return RoomCorrectionViewModel("player", client, opening) { scope ->
            RoomCorrectionCapture(scope, client, microphone) { FakeCaptureLink().also { links += it } }
        }.also { runCurrent() }
    }

    private fun TestScope.started(): RoomCorrectionViewModel = viewModel().also {
        it.start()
        runCurrent()
        it.chooseMicrophone(RoomCorrectionViewModel.Microphone.PHONE_ELSEWHERE)
    }

    private fun TestScope.turnPhone(viewModel: RoomCorrectionViewModel, turned: Boolean, forMs: Long) {
        viewModel.phoneTurned(turned)
        advanceTimeBy(forMs)
        runCurrent()
    }

    private fun TestScope.remoteViewModel(): RoomCorrectionViewModel {
        val direct = client.sessionState.value as SessionState.Connected.Direct
        client.sessionState.value = SessionState.Connected.WebRTC(REMOTE, direct.connectionData)
        return viewModel()
    }

    private fun sent(command: String) = client.sent.filter { it.command == command }

    private fun sentArgs(command: String, name: String) =
        sent(command).map { it.args!!.getValue(name).jsonPrimitive.content }

    private fun sentVariants() =
        sent(
            APICommands.ROOM_CORRECTION_SESSION_PREVIEW,
        ).map { it.args!!.getValue("variant").jsonPrimitive.contentOrNull }

    private suspend fun emitSession(session: String) = client.eventFlow.emit(sessionEvent(session))

    private fun sessionEvent(session: String) = RoomCorrectionSessionUpdatedEvent(
        EventType.ROOM_CORRECTION_SESSION_UPDATED,
        "s1",
        myJson.decodeFromString(session),
    )

    @Test
    fun `a stalled screen never holds up the events of an open measurement`() = runTest {
        val viewModel = viewModel(main = StandardTestDispatcher(testScheduler))
        val session = """{"session_id": "s1", "player_id": "player", "state": "result"}"""

        // The screen's thread gets no turn until all events are sent.
        assertTrue(List(30) { sessionEvent(session) }.all { client.eventFlow.tryEmit(it) })
        runCurrent()

        assertEquals("s1", viewModel.state.value.open?.sessionId)
    }

    @Test
    fun `a stalled screen never holds up the events of its measurement`() = runTest {
        val viewModel = viewModel(main = StandardTestDispatcher(testScheduler))
        viewModel.start()
        runCurrent()
        val states = List(30) { "waiting_for_mic" } + "level"

        // The screen's thread gets no turn until all events are sent.
        assertTrue(states.all { client.eventFlow.tryEmit(sessionEvent("""{"session_id": "s1", "state": "$it"}""")) })
        runCurrent()

        assertEquals(RoomCorrectionState.LEVEL, viewModel.state.value.session?.state)
    }

    @Test
    fun `an update that arrives before the answer of the start is handled is shown`() = runTest {
        val viewModel = viewModel()
        val answered = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_START] = answered
        viewModel.start()
        runCurrent()

        emitSession("""{"session_id": "s1", "state": "ready"}""")
        answered.complete(Unit)
        runCurrent()

        assertEquals(RoomCorrectionState.READY, viewModel.state.value.session?.state)
    }

    @Test
    fun `an update of another measurement during the start is not shown`() = runTest {
        val viewModel = viewModel()
        val answered = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_START] = answered
        viewModel.start()
        runCurrent()

        client.eventFlow.emit(
            RoomCorrectionSessionUpdatedEvent(
                EventType.ROOM_CORRECTION_SESSION_UPDATED,
                "s2",
                myJson.decodeFromString("""{"session_id": "s2", "state": "ready"}"""),
            ),
        )
        answered.complete(Unit)
        runCurrent()

        assertEquals("s1", viewModel.state.value.session?.sessionId)
        assertEquals(RoomCorrectionState.WAITING_FOR_MIC, viewModel.state.value.session?.state)
    }

    @Test
    fun `the microphone opens on the volume step once the phone was turned over for a moment`() = runTest {
        val viewModel = viewModel()
        viewModel.openSetup()
        viewModel.start()
        runCurrent()
        assertEquals(Page.PREPARE, viewModel.state.value.page)

        turnPhone(viewModel, turned = true, forMs = 799)
        assertEquals(Page.PREPARE, viewModel.state.value.page)
        assertEquals(0, microphone.open)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(Page.LEVEL, viewModel.state.value.page)
        assertEquals(1, microphone.open)
    }

    @Test
    fun `a phone turned back before the moment ends stays on the turn step`() = runTest {
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()

        turnPhone(viewModel, turned = true, forMs = 400)
        turnPhone(viewModel, turned = false, forMs = 1000)

        assertEquals(Page.PREPARE, viewModel.state.value.page)
    }

    @Test
    fun `a phone at the turn step leaves the microphone to another phone that goes on`() = runTest {
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()

        emitSession("""{"session_id": "s1", "state": "level", "capture": {"connected": true}}""")
        runCurrent()
        assertEquals(Page.LEVEL, viewModel.state.value.page)
        assertTrue(viewModel.state.value.yielded)
        assertEquals(0, microphone.open)

        viewModel.reconnectMicrophone()
        runCurrent()
        assertEquals(1, microphone.open)
    }

    @Test
    fun `turning the phone over takes no microphone from another phone`() = runTest {
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()
        emitSession("""{"session_id": "s1", "state": "ready", "capture": {"connected": true}}""")

        turnPhone(viewModel, turned = true, forMs = 800)

        assertTrue(viewModel.state.value.yielded)
        assertEquals(0, microphone.open)
    }

    @Test
    fun `skipping the turn step takes no microphone from another phone`() = runTest {
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()
        emitSession("""{"session_id": "s1", "state": "ready", "capture": {"connected": true}}""")
        runCurrent()

        viewModel.chooseMicrophone(RoomCorrectionViewModel.Microphone.PHONE_ELSEWHERE)
        runCurrent()

        assertEquals(Page.LEVEL, viewModel.state.value.page)
        assertTrue(viewModel.state.value.yielded)
        assertEquals(0, microphone.open)
    }

    @Test
    fun `a phone turned while another microphone is chosen does not skip its setup`() = runTest {
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()

        turnPhone(viewModel, turned = true, forMs = 400)
        viewModel.chooseMicrophone(RoomCorrectionViewModel.Microphone.CALIBRATED)
        advanceTimeBy(1000)
        runCurrent()
        assertEquals(Page.CALIBRATION, viewModel.state.value.page)

        turnPhone(viewModel, turned = true, forMs = 1000)
        assertEquals(Page.CALIBRATION, viewModel.state.value.page)
    }

    @Test
    fun `a measurement that is underway does not ask to turn the phone over`() = runTest {
        val underway = """{"session_id": "s1", "player_id": "player", "state": "level"}"""
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[$underway]"
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] = underway
        val viewModel = viewModel()
        viewModel.continueOpen()
        runCurrent()

        emitSession("""{"session_id": "s1", "state": "ready"}""")
        runCurrent()

        assertEquals(Page.LEVEL, viewModel.state.value.page)
    }

    @Test
    fun `a session that arrives after the intro closed is cancelled`() = runTest {
        val viewModel = viewModel()
        val answer = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_START] = answer
        viewModel.openSetup()
        viewModel.showIntro(true)
        viewModel.start()
        runCurrent()

        viewModel.showIntro(false)
        answer.complete(Unit)
        runCurrent()

        assertEquals(listOf("s1"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_CANCEL, "session_id"))
        assertEquals(Page.SETUP, viewModel.state.value.page)
    }

    @Test
    fun `another microphone skips the turn step and a new measurement asks for it again`() = runTest {
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()

        viewModel.chooseMicrophone(RoomCorrectionViewModel.Microphone.PHONE_ELSEWHERE)
        assertEquals(Page.LEVEL, viewModel.state.value.page)

        viewModel.restart()
        viewModel.start()
        runCurrent()
        assertEquals(Page.PREPARE, viewModel.state.value.page)
    }

    @Test
    fun `a calibrated microphone records from what is connected already on the calibration step`() = runTest {
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()

        viewModel.chooseMicrophone(RoomCorrectionViewModel.Microphone.CALIBRATED)
        runCurrent()

        assertEquals(Page.CALIBRATION, viewModel.state.value.page)
        assertEquals(1, microphone.open)
        assertEquals(true, microphone.external)
        assertEquals(CaptureInput("Phone", builtIn = true), viewModel.state.value.microphone.input)
    }

    @Test
    fun `plugging in a microphone on the calibration step records from it without an error`() = runTest {
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()
        viewModel.chooseMicrophone(RoomCorrectionViewModel.Microphone.CALIBRATED)
        runCurrent()

        microphone.reroute(UMIK)
        runCurrent()

        assertFalse(viewModel.state.value.microphone.failed)
        assertEquals(UMIK, viewModel.state.value.microphone.input)
        assertEquals(1, microphone.open)
    }

    @Test
    fun `the phone's own microphone reaches no server on the calibration step`() = runTest {
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()

        viewModel.chooseMicrophone(RoomCorrectionViewModel.Microphone.CALIBRATED)
        runCurrent()

        assertEquals(Page.CALIBRATION, viewModel.state.value.page)
        assertTrue(links.isEmpty())
    }

    @Test
    fun `a calibration another device sets moves the recording off the phone's own microphone`() = runTest {
        started()
        assertEquals(1, links.size)

        emitSession(CALIBRATED_WAITING.replace("waiting_for_mic", "level"))
        runCurrent()

        assertEquals(true, microphone.external)
        assertTrue(links.single().closed)
    }

    @Test
    fun `a calibration another device takes off again gives the phone's own microphone back`() = runTest {
        val viewModel = started()
        emitSession(CALIBRATED_WAITING.replace("waiting_for_mic", "level"))
        runCurrent()

        emitSession(WAITING.replace("waiting_for_mic", "level"))
        runCurrent()

        assertEquals(RoomCorrectionViewModel.Microphone.PHONE_ELSEWHERE, viewModel.state.value.measuringWith)
        assertEquals(Page.LEVEL, viewModel.state.value.page)
        assertEquals(false, microphone.external)
        assertEquals(1, microphone.open)
    }

    @Test
    fun `a measurement joined with a calibration goes on with the phone when the calibration is taken off`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] =
            """{"session_id": "s1", "player_id": "player", "state": "level", "calibration": {"calibration_id": "c1"}}"""
        val viewModel = viewModel(RoomCorrectionLink.Session("s1"))

        emitSession(WAITING.replace("waiting_for_mic", "level"))
        runCurrent()

        assertEquals(RoomCorrectionViewModel.Microphone.PHONE_BOTTOM, viewModel.state.value.measuringWith)
        assertEquals(Page.LEVEL, viewModel.state.value.page)
    }

    @Test
    fun `the volume step of another device does not skip the choice of a calibration file`() = runTest {
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()
        viewModel.chooseMicrophone(RoomCorrectionViewModel.Microphone.CALIBRATED)
        runCurrent()

        emitSession(WAITING.replace("waiting_for_mic", "level"))
        emitSession(WAITING)
        runCurrent()

        assertEquals(Page.CALIBRATION, viewModel.state.value.page)
    }

    @Test
    fun `a calibration another device sets before the volume step brings the calibration step`() = runTest {
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()
        assertEquals(Page.PREPARE, viewModel.state.value.page)

        emitSession(CALIBRATED_WAITING)
        runCurrent()

        assertEquals(Page.CALIBRATION, viewModel.state.value.page)
    }

    @Test
    fun `a calibration that the server keeps stays chosen`() = runTest {
        client.errors[APICommands.ROOM_CORRECTION_SESSION_SET_CALIBRATION] = "invalid_state"
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()
        emitSession(CALIBRATED_WAITING)
        runCurrent()

        viewModel.chooseMicrophone(RoomCorrectionViewModel.Microphone.PHONE_ELSEWHERE)
        runCurrent()

        assertEquals(RoomCorrectionViewModel.Microphone.CALIBRATED, viewModel.state.value.measuringWith)
        assertEquals("invalid_state", viewModel.state.value.error?.code)
    }

    @Test
    fun `going on from the calibration step keeps the recording of the connected microphone`() = runTest {
        microphone.input = UMIK
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()
        viewModel.chooseMicrophone(RoomCorrectionViewModel.Microphone.CALIBRATED)
        emitSession(CALIBRATED_WAITING)
        runCurrent()

        viewModel.calibratedMicrophoneReady()
        runCurrent()

        assertEquals(Page.LEVEL, viewModel.state.value.page)
        assertEquals(listOf("open"), microphone.log)
        assertEquals(1, links.size)
    }

    @Test
    fun `an input that keeps changing on the calibration step shows the failure after a few tries`() = runTest {
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()
        viewModel.chooseMicrophone(RoomCorrectionViewModel.Microphone.CALIBRATED)
        runCurrent()

        microphone.reroute(CaptureInput("Phone", builtIn = true))
        runCurrent()
        microphone.reroute(CaptureInput("Phone", builtIn = true))
        runCurrent()
        microphone.reroute(CaptureInput("Phone", builtIn = true))
        runCurrent()
        assertEquals(BUILT_IN_MIC_FAILURE, viewModel.state.value.microphone.failure)
        microphone.reroute(CaptureInput("Phone", builtIn = true))
        runCurrent()

        assertEquals(MIC_ROUTE_CHANGED_FAILURE, viewModel.state.value.microphone.failure)
        assertEquals(0, microphone.open)
    }

    @Test
    fun `the calibration step goes on only with a calibration file and a connected microphone`() = runTest {
        microphone.input = UMIK
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()
        viewModel.chooseMicrophone(RoomCorrectionViewModel.Microphone.CALIBRATED)
        runCurrent()
        links.single().reply("""{"type":"ready"}""")
        runCurrent()

        viewModel.calibratedMicrophoneReady()
        assertEquals(Page.CALIBRATION, viewModel.state.value.page)

        emitSession(CALIBRATED_WAITING)
        microphone.reroute(CaptureInput("Phone", builtIn = true))
        runCurrent()
        viewModel.calibratedMicrophoneReady()
        assertEquals(Page.CALIBRATION, viewModel.state.value.page)

        links.last().reply("""{"type":"ready"}""")
        microphone.reroute(UMIK)
        runCurrent()
        viewModel.calibratedMicrophoneReady()
        runCurrent()
        assertEquals(Page.LEVEL, viewModel.state.value.page)
    }

    @Test
    fun `the calibration step does not go on once the recording failed`() = runTest {
        microphone.input = UMIK
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()
        viewModel.chooseMicrophone(RoomCorrectionViewModel.Microphone.CALIBRATED)
        emitSession(CALIBRATED_WAITING)
        runCurrent()
        links.single().reply("""{"type":"error","code":"capture_lost"}""")
        runCurrent()

        viewModel.calibratedMicrophoneReady()
        assertEquals(Page.CALIBRATION, viewModel.state.value.page)

        viewModel.reconnectMicrophone()
        runCurrent()
        viewModel.calibratedMicrophoneReady()
        assertEquals(Page.LEVEL, viewModel.state.value.page)
    }

    @Test
    fun `a measurement with a calibration file refuses the phone's own microphone on the volume step`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] =
            """{"session_id": "s1", "player_id": "player", "state": "level", "calibration": {"calibration_id": "c1"}}"""
        val viewModel = viewModel(RoomCorrectionLink.Session("s1"))

        assertEquals(RoomCorrectionViewModel.Microphone.CALIBRATED, viewModel.state.value.measuringWith)
        assertEquals(Page.LEVEL, viewModel.state.value.page)
        assertEquals(BUILT_IN_MIC_FAILURE, viewModel.state.value.microphone.failure)
    }

    @Test
    fun `measuring with the phone after a calibration file was set takes the file off the measurement`() = runTest {
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()
        viewModel.chooseMicrophone(RoomCorrectionViewModel.Microphone.CALIBRATED)
        emitSession(CALIBRATED_WAITING)
        runCurrent()

        viewModel.chooseMicrophone(RoomCorrectionViewModel.Microphone.PHONE_BOTTOM)
        runCurrent()

        assertEquals(Page.PREPARE, viewModel.state.value.page)
        val set = sent(APICommands.ROOM_CORRECTION_SESSION_SET_CALIBRATION).single()
        assertEquals(JsonNull, set.args?.get("calibration_id"))
    }

    @Test
    fun `the microphone closes while the app is not in front and opens again when it is`() = runTest {
        val viewModel = started()

        viewModel.setForeground(false)
        runCurrent()
        assertEquals(0, microphone.open)

        viewModel.setForeground(true)
        runCurrent()
        assertEquals(1, microphone.open)
    }

    @Test
    fun `leaving the front while the noise plays stops the noise and tells that the step was cut short`() = runTest {
        val viewModel = started()
        emitSession("""{"session_id": "s1", "state": "level"}""")
        runCurrent()

        viewModel.setForeground(false)
        runCurrent()

        assertEquals(listOf("s1"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_LEVEL_STOP, "session_id"))
        assertTrue(viewModel.state.value.interrupted)
    }

    @Test
    fun `leaving the front between steps cuts nothing short`() = runTest {
        val viewModel = started()

        viewModel.setForeground(false)
        runCurrent()

        assertFalse(viewModel.state.value.interrupted)
        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_LEVEL_STOP).isEmpty())
    }

    @Test
    fun `a session in a state this app does not know shows the update page and opens no microphone`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_START] = """{"session_id": "s1", "state": "calibrating"}"""

        val viewModel = started()

        assertEquals(RoomCorrectionState.UNKNOWN, viewModel.state.value.session?.state)
        assertEquals(Page.UPDATE_APP, viewModel.state.value.page)
        assertEquals(emptyList(), microphone.log)
    }

    @Test
    fun `leaving cancels a session in a state this app does not know`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_START] = """{"session_id": "s1", "state": "calibrating"}"""
        val viewModel = started()

        viewModel.stop()
        runCurrent()

        assertEquals(listOf("s1"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_CANCEL, "session_id"))
    }

    @Test
    fun `a microphone another phone took over stays closed until it is taken back`() = runTest {
        val viewModel = started()
        links.single().reply("""{"type":"ready"}""")
        runCurrent()
        links.single().server.trySend(io.music_assistant.client.data.roomcorrection.CaptureInbound.Closed(1000, ""))
        runCurrent()
        assertTrue(viewModel.state.value.yielded)

        viewModel.setForeground(false)
        viewModel.setForeground(true)
        runCurrent()
        assertEquals(0, microphone.open)

        viewModel.reconnectMicrophone()
        runCurrent()
        assertEquals(listOf("open", "close", "open"), microphone.log)
        assertFalse(viewModel.state.value.yielded)
    }

    @Test
    fun `back in front the server is asked about the microphone only once this phone closed its own`() = runTest {
        val viewModel = started()
        microphone.closingMs = 1_000
        viewModel.setForeground(false)
        viewModel.setForeground(true)
        runCurrent()
        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_GET).isEmpty())

        advanceTimeBy(1_001)
        runCurrent()

        assertEquals(1, sent(APICommands.ROOM_CORRECTION_SESSION_GET).size)
    }

    @Test
    fun `back in front the microphone stays closed when another phone started recording meanwhile`() = runTest {
        val viewModel = started()
        viewModel.setForeground(false)
        runCurrent()
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] =
            """{"session_id": "s1", "state": "ready", "capture": {"connected": true}}"""

        viewModel.setForeground(true)
        advanceTimeBy(1_001)
        runCurrent()

        assertEquals(0, microphone.open)
        assertTrue(viewModel.state.value.yielded)
    }

    @Test
    fun `back in front the microphone stays closed until the server tells that no other phone records`() = runTest {
        val viewModel = started()
        viewModel.setForeground(false)
        runCurrent()
        client.errors[APICommands.ROOM_CORRECTION_SESSION_GET] = "internal_error"

        viewModel.setForeground(true)
        runCurrent()
        assertEquals(0, microphone.open)
        assertTrue(viewModel.state.value.microphone.failed)

        client.errors.clear()
        viewModel.reconnectMicrophone()
        runCurrent()
        assertEquals(1, microphone.open)
        assertFalse(viewModel.state.value.microphone.failed)
    }

    @Test
    fun `a new measurement does not show the failed check of the one before`() = runTest {
        val viewModel = started()
        viewModel.setForeground(false)
        runCurrent()
        client.errors[APICommands.ROOM_CORRECTION_SESSION_GET] = "internal_error"
        viewModel.setForeground(true)
        runCurrent()

        viewModel.restart()
        viewModel.start()
        runCurrent()
        viewModel.chooseMicrophone(RoomCorrectionViewModel.Microphone.PHONE_ELSEWHERE)
        runCurrent()

        assertEquals(1, microphone.open)
        assertFalse(viewModel.state.value.microphone.failed)
    }

    @Test
    fun `reconnecting after a failed check leaves the microphone to another phone that records`() = runTest {
        val viewModel = started()
        viewModel.setForeground(false)
        runCurrent()
        client.failures += APICommands.ROOM_CORRECTION_SESSION_GET
        viewModel.setForeground(true)
        advanceTimeBy(3_001)
        runCurrent()
        assertTrue(viewModel.state.value.microphone.failed)

        client.failures.clear()
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] =
            """{"session_id": "s1", "state": "ready", "capture": {"connected": true}}"""
        viewModel.reconnectMicrophone()
        advanceTimeBy(1_001)
        runCurrent()

        assertEquals(0, microphone.open)
        assertTrue(viewModel.state.value.yielded)
    }

    @Test
    fun `back in front a connection that was lost meanwhile is asked again before the microphone opens`() = runTest {
        val viewModel = started()
        viewModel.setForeground(false)
        runCurrent()
        client.failures += APICommands.ROOM_CORRECTION_SESSION_GET

        viewModel.setForeground(true)
        runCurrent()
        assertEquals(0, microphone.open)
        client.failures.clear()
        advanceTimeBy(1_001)
        runCurrent()

        assertEquals(1, microphone.open)
        assertFalse(viewModel.state.value.microphone.failed)
    }

    @Test
    fun `back in front this phone's own microphone that is still closing does not count as another phone's`() = runTest {
        val viewModel = started()
        viewModel.setForeground(false)
        runCurrent()
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] =
            """{"session_id": "s1", "state": "ready", "capture": {"connected": true}}"""

        viewModel.setForeground(true)
        runCurrent()
        assertEquals(0, microphone.open)
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] = WAITING
        advanceTimeBy(1_001)
        runCurrent()

        assertEquals(1, microphone.open)
        assertFalse(viewModel.state.value.yielded)
    }

    @Test
    fun `leaving the front while another phone records cuts nothing short`() = runTest {
        val viewModel = started()
        links.single().reply("""{"type":"ready"}""")
        runCurrent()
        links.single().server.trySend(io.music_assistant.client.data.roomcorrection.CaptureInbound.Closed(1000, ""))
        emitSession("""{"session_id": "s1", "state": "level"}""")
        runCurrent()

        viewModel.setForeground(false)
        runCurrent()

        assertFalse(viewModel.state.value.interrupted)
        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_LEVEL_STOP).isEmpty())
    }

    @Test
    fun `the microphone closes on a remote connection and opens again on the direct one`() = runTest {
        val viewModel = started()
        val direct = client.sessionState.value as SessionState.Connected.Direct

        client.sessionState.value = SessionState.Connected.WebRTC(REMOTE, direct.connectionData)
        runCurrent()
        assertEquals(0, microphone.open)

        client.sessionState.value = direct
        runCurrent()
        assertEquals(1, microphone.open)
        assertFalse(viewModel.state.value.remote)
    }

    @Test
    fun `the microphone closes once the measurement ends`() = runTest {
        val viewModel = started()

        emitSession("""{"session_id": "s1", "state": "cancelled"}""")
        runCurrent()

        assertEquals(Page.ENDED, viewModel.state.value.page)
        assertEquals(0, microphone.open)
    }

    @Test
    fun `play noise starts the noise at once and counts the quiet down until the noise is heard`() = runTest {
        val viewModel = started()

        viewModel.startLevel()
        runCurrent()
        assertEquals(1, sent(APICommands.ROOM_CORRECTION_SESSION_LEVEL_START).size)
        assertEquals(3, viewModel.state.value.countdown)
        emitSession("""{"session_id": "s1", "state": "level"}""")
        advanceTimeBy(1000)
        runCurrent()
        assertEquals(2, viewModel.state.value.countdown)

        emitSession("""{"session_id": "s1", "state": "level", "live_level": {"hint": "good"}}""")
        runCurrent()

        assertNull(viewModel.state.value.countdown)
    }

    @Test
    fun `the quiet countdown ends once the noise is heard although a spot could be measured`() = runTest {
        val viewModel = started()
        emitSession(SPOT_READY)
        viewModel.startLevel()
        emitSession(NOISE)
        advanceTimeBy(1_000)
        assertNotNull(viewModel.state.value.countdown)

        emitSession(NOISE.replace("}", ", \"live_level\": {\"hint\": \"good\"}}"))
        runCurrent()

        assertNull(viewModel.state.value.countdown)
    }

    @Test
    fun `the quiet countdown ends once the noise stops`() = runTest {
        val viewModel = started()
        emitSession(SPOT_READY)
        viewModel.startLevel()
        emitSession(NOISE)
        advanceTimeBy(1_000)
        assertNotNull(viewModel.state.value.countdown)

        emitSession(SPOT_READY)
        runCurrent()

        assertNull(viewModel.state.value.countdown)
    }

    @Test
    fun `noise that starts after the app left the front is stopped`() = runTest {
        val viewModel = started()
        val answered = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_LEVEL_START] = answered
        viewModel.startLevel()
        runCurrent()

        viewModel.setForeground(false)
        answered.complete(Unit)
        runCurrent()

        assertNull(viewModel.state.value.countdown)
        assertEquals(listOf("s1"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_LEVEL_STOP, "session_id"))
    }

    @Test
    fun `cancelling the countdown stops the noise`() = runTest {
        val viewModel = started()
        viewModel.startLevel()
        runCurrent()

        viewModel.cancelCountdown()
        runCurrent()

        assertNull(viewModel.state.value.countdown)
        assertEquals(1, sent(APICommands.ROOM_CORRECTION_SESSION_LEVEL_STOP).size)
    }

    @Test
    fun `continue on the volume step starts the microphone check at once and leaves stopping the noise to the server`() =
        runTest {
            val viewModel = started()
            emitSession("""{"session_id": "s1", "state": "level", "live_level": {"hint": "good"}}""")
            runCurrent()

            viewModel.measure()
            runCurrent()

            assertEquals(1, sent(APICommands.ROOM_CORRECTION_SESSION_MEASURE).size)
            assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_LEVEL_STOP).isEmpty())
        }

    @Test
    fun `the volume step that was brought back closes once the volume can no longer change`() = runTest {
        val viewModel = started()
        emitSession(CHECKED)
        runCurrent()
        viewModel.changeVolume()
        assertEquals(Page.LEVEL, viewModel.state.value.page)

        emitSession("""{"session_id": "s1", "state": "phone_check", "can_set_volume": false}""")
        emitSession(
            """{"session_id": "s1", "state": "ready", "checks": {"quiet": {"ok": true}}, "can_set_volume": false}""",
        )
        runCurrent()

        assertFalse(viewModel.state.value.settingVolume)
        assertEquals(Page.PHONE_CHECK, viewModel.state.value.page)
    }

    @Test
    fun `trying again after a refused microphone check goes back to the volume with its noise`() = runTest {
        val viewModel = started()
        emitSession(CHECKED)
        runCurrent()

        viewModel.retryFromVolume()
        runCurrent()

        assertEquals(Page.LEVEL, viewModel.state.value.page)
        assertEquals(listOf("s1"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_LEVEL_START, "session_id"))
        assertEquals(emptyList(), sent(APICommands.ROOM_CORRECTION_SESSION_MEASURE))
    }

    @Test
    fun `leaving the front during the microphone check tells that it was cut short until it runs again`() = runTest {
        val viewModel = started()
        emitSession("""{"session_id": "s1", "state": "phone_check"}""")
        runCurrent()

        viewModel.setForeground(false)
        viewModel.setForeground(true)
        runCurrent()
        assertTrue(viewModel.state.value.interrupted)

        viewModel.measure()
        runCurrent()
        assertFalse(viewModel.state.value.interrupted)
    }

    @Test
    fun `a dragged volume reaches the server last and skips the volumes passed while one was sent`() = runTest {
        val viewModel = started()
        val answer = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME] = answer

        viewModel.setVolume(20)
        runCurrent()
        viewModel.setVolume(30)
        viewModel.setVolume(40)
        answer.complete(Unit)
        advanceTimeBy(300)
        runCurrent()

        assertEquals(listOf("20", "40"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME, "volume"))
    }

    @Test
    fun `the volume the slider set last is sent before the noise starts`() = runTest {
        val viewModel = started()
        val answer = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME] = answer
        viewModel.setVolume(20)
        runCurrent()
        viewModel.setVolume(35)

        viewModel.startLevel()
        answer.complete(Unit)
        runCurrent()

        val commands = client.sent.map { it.command }
            .filter { it != APICommands.ROOM_CORRECTION_SESSION_START && it != APICommands.ROOM_CORRECTION_SESSION_LIST }
        assertEquals(
            listOf(
                APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME,
                APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME,
                APICommands.ROOM_CORRECTION_SESSION_LEVEL_START,
            ),
            commands,
        )
    }

    @Test
    fun `the noise does not start when the volume before it was refused`() = runTest {
        val viewModel = started()
        client.errors[APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME] = "invalid_volume"
        val answer = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME] = answer
        viewModel.setVolume(20)
        runCurrent()
        viewModel.setVolume(35)

        viewModel.startLevel()
        answer.complete(Unit)
        runCurrent()

        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_LEVEL_START).isEmpty())
        assertEquals("invalid_volume", viewModel.state.value.error?.code)
    }

    @Test
    fun `a volume refused before the noise starts is asked for again first`() = runTest {
        val viewModel = started()
        emitSession("""{"session_id": "s1", "state": "ready", "can_set_volume": true, "volume": 60}""")
        client.errors[APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME] = "invalid_volume"
        viewModel.setVolume(20)
        advanceTimeBy(300)
        runCurrent()

        viewModel.startLevel()
        runCurrent()

        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_LEVEL_START).isEmpty())
        assertEquals("invalid_volume", viewModel.state.value.error?.code)
        assertEquals(20, viewModel.state.value.volumeToRetry)

        client.errors.remove(APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME)
        viewModel.startLevel()
        runCurrent()

        assertEquals(listOf("20", "20", "20"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME, "volume"))
        assertEquals(1, sent(APICommands.ROOM_CORRECTION_SESSION_LEVEL_START).size)
        assertNull(viewModel.state.value.error)
        assertNull(viewModel.state.value.volumeToRetry)
    }

    @Test
    fun `a volume the server accepts clears the refusal of the one before it and starts the noise`() = runTest {
        val viewModel = started()
        val first = CompletableDeferred<Unit>()
        val second = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME] = first
        client.errors[APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME] = "invalid_volume"
        viewModel.setVolume(20)
        runCurrent()
        viewModel.setVolume(35)
        viewModel.startLevel()
        client.errors.remove(APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME)
        client.holds[APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME] = second
        first.complete(Unit)
        runCurrent()
        assertEquals("invalid_volume", viewModel.state.value.error?.code)

        second.complete(Unit)
        runCurrent()

        assertEquals(listOf("20", "35"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME, "volume"))
        assertNull(viewModel.state.value.error)
        assertEquals(1, sent(APICommands.ROOM_CORRECTION_SESSION_LEVEL_START).size)
    }

    @Test
    fun `a volume refused in a step that has none does not hold the next command`() = runTest {
        val viewModel = started()
        client.errors[APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME] = "invalid_state"
        viewModel.setVolume(20)
        advanceTimeBy(300)
        runCurrent()

        viewModel.startLevel()
        runCurrent()

        assertEquals(1, sent(APICommands.ROOM_CORRECTION_SESSION_LEVEL_START).size)
    }

    @Test
    fun `the noise stops also when the volume before it was refused`() = runTest {
        val viewModel = started()
        client.errors[APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME] = "invalid_volume"
        val answer = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME] = answer
        viewModel.setVolume(20)
        runCurrent()
        viewModel.setVolume(35)

        viewModel.stopLevel()
        answer.complete(Unit)
        runCurrent()

        assertEquals(1, sent(APICommands.ROOM_CORRECTION_SESSION_LEVEL_STOP).size)
        assertEquals("invalid_volume", viewModel.state.value.error?.code)
    }

    @Test
    fun `the noise stops without waiting for a volume that is still on its way`() = runTest {
        val viewModel = started()
        val answer = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME] = answer
        viewModel.setVolume(20)
        runCurrent()
        viewModel.setVolume(35)

        viewModel.stopLevel()
        runCurrent()
        assertEquals(1, sent(APICommands.ROOM_CORRECTION_SESSION_LEVEL_STOP).size)

        answer.complete(Unit)
        advanceTimeBy(300)
        runCurrent()
        assertEquals(listOf("20", "35"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME, "volume"))
    }

    @Test
    fun `a command another device made pointless shows no error`() = runTest {
        val viewModel = started()
        val answer = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_LEVEL_START] = answer
        client.errors[APICommands.ROOM_CORRECTION_SESSION_LEVEL_START] = "invalid_state"
        viewModel.startLevel()
        runCurrent()

        emitSession("""{"session_id": "s1", "state": "level"}""")
        answer.complete(Unit)
        runCurrent()

        assertNull(viewModel.state.value.error)
    }

    @Test
    fun `a command refused in the state the session was in shows its error`() = runTest {
        val viewModel = started()
        client.errors[APICommands.ROOM_CORRECTION_SESSION_LEVEL_START] = "invalid_state"

        viewModel.startLevel()
        runCurrent()

        assertEquals("invalid_state", viewModel.state.value.error?.code)
    }

    @Test
    fun `the recordings are kept for one measurement only`() = runTest {
        val viewModel = viewModel()

        viewModel.keepRecordings(true)
        viewModel.start()
        runCurrent()

        assertEquals(listOf("true"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_START, "keep_recordings"))
        assertFalse(viewModel.state.value.keepRecordings)
    }

    @Test
    fun `keeping the recordings is offered by a server that can do it`() = runTest {
        client.sessionState.value = directSession(KEEP_RECORDINGS_MIN_SCHEMA)
        client.errors[APICommands.ROOM_CORRECTION_CALIBRATION_LIST] = "failed"
        val viewModel = viewModel()
        viewModel.openSetup()
        runCurrent()

        assertTrue(viewModel.state.value.canKeepRecordings)
    }

    @Test
    fun `keeping the recordings is not offered by an older server`() = runTest {
        client.sessionState.value = directSession(KEEP_RECORDINGS_MIN_SCHEMA - 1)
        val viewModel = viewModel()
        viewModel.openSetup()
        runCurrent()

        assertFalse(viewModel.state.value.canKeepRecordings)
    }

    @Test
    fun `a start refused for a measurement the player has asks first and replaces it once confirmed`() = runTest {
        client.errors[APICommands.ROOM_CORRECTION_SESSION_START] = "session_exists"
        val viewModel = viewModel()
        viewModel.start()
        runCurrent()
        assertTrue(viewModel.state.value.confirmReplace)
        assertNull(viewModel.state.value.error)
        assertNull(viewModel.state.value.session)

        client.errors.remove(APICommands.ROOM_CORRECTION_SESSION_START)
        viewModel.replace(true)
        runCurrent()

        assertEquals(listOf("false", "true"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_START, "replace"))
        assertEquals("s1", viewModel.state.value.session?.sessionId)
    }

    @Test
    fun `a started measurement the app cannot read shows an error`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_START] = """{"state": "ready"}"""

        val viewModel = started()

        assertNotNull(viewModel.state.value.error)
        assertFalse(viewModel.state.value.busy)
    }

    @Test
    fun `mono counts for one measurement only`() = runTest {
        val viewModel = viewModel()

        viewModel.setMono(true)
        viewModel.start()
        runCurrent()

        assertEquals(listOf("true"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_START, "mono"))
        assertFalse(viewModel.state.value.mono)
    }

    @Test
    fun `a remote connection starts no measurement`() = runTest {
        val direct = client.sessionState.value as SessionState.Connected.Direct
        client.sessionState.value = SessionState.Connected.WebRTC(REMOTE, direct.connectionData)
        val viewModel = viewModel()

        viewModel.start()
        runCurrent()

        assertTrue(viewModel.state.value.remote)
        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_START).isEmpty())
    }

    @Test
    fun `a session that arrives after the screen closed is cancelled`() = runTest {
        val viewModel = viewModel()
        val answer = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_START] = answer
        viewModel.start()
        runCurrent()

        viewModel.stop()
        answer.complete(Unit)
        runCurrent()

        assertEquals(listOf("s1"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_CANCEL, "session_id"))
        assertNull(viewModel.state.value.session)
        assertEquals(emptyList(), microphone.log)
    }

    @Test
    fun `a session that arrives after the setup closed is cancelled`() = runTest {
        val viewModel = viewModel()
        val answer = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_START] = answer
        viewModel.openSetup()
        viewModel.start()
        runCurrent()

        viewModel.closeSetup()
        answer.complete(Unit)
        runCurrent()

        assertEquals(listOf("s1"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_CANCEL, "session_id"))
        assertNull(viewModel.state.value.session)
        assertFalse(viewModel.state.value.busy)
    }

    @Test
    fun `no question about another measurement follows once the setup closed`() = runTest {
        val viewModel = viewModel()
        val answer = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_START] = answer
        client.errors[APICommands.ROOM_CORRECTION_SESSION_START] = "session_exists"
        viewModel.openSetup()
        viewModel.start()
        runCurrent()

        viewModel.closeSetup()
        answer.complete(Unit)
        runCurrent()

        assertFalse(viewModel.state.value.confirmReplace)
    }

    @Test
    fun `leaving closes the microphone and waits until the measurement is cancelled`() = runTest {
        val viewModel = started()
        val cancelled = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_CANCEL] = cancelled
        var left = false

        viewModel.leave { left = true }
        runCurrent()
        assertEquals(0, microphone.open)
        assertEquals(1, sent(APICommands.ROOM_CORRECTION_SESSION_CANCEL).size)
        assertFalse(left)
        cancelled.complete(Unit)
        runCurrent()

        assertTrue(left)
    }

    @Test
    fun `leaving while the result is computed cancels the measurement`() = runTest {
        val viewModel = started()
        emitSession(COMPUTING)
        runCurrent()

        viewModel.leave {}
        runCurrent()

        assertEquals(1, sent(APICommands.ROOM_CORRECTION_SESSION_CANCEL).size)
    }

    @Test
    fun `a session the server forgot while the connection was down shows as no longer available`() = runTest {
        val viewModel = started()
        client.errors[APICommands.ROOM_CORRECTION_SESSION_GET] = "unknown_session"

        client.ready.value = false
        client.ready.value = true
        runCurrent()

        val session = viewModel.state.value.session!!
        assertEquals(RoomCorrectionState.CANCELLED, session.state)
        assertEquals("unknown_session", session.error)
    }

    @Test
    fun `a measurement that failed keeps its reason once the server forgot it`() = runTest {
        val viewModel = started()
        emitSession("""{"session_id": "s1", "state": "failed", "error": "analysis_failed"}""")
        runCurrent()
        client.errors[APICommands.ROOM_CORRECTION_SESSION_GET] = "unknown_session"

        client.ready.value = false
        client.ready.value = true
        runCurrent()

        val session = viewModel.state.value.session!!
        assertEquals(RoomCorrectionState.FAILED, session.state)
        assertEquals("analysis_failed", session.error)
    }

    @Test
    fun `a spot starts once its countdown ends also when the session changes meanwhile`() = runTest {
        val viewModel = started()
        emitSession(SPOT_READY)
        runCurrent()

        viewModel.startCountdown()
        advanceTimeBy(1_000)
        emitSession(SPOT_READY.replace("}", ", \"measurement_seconds_left\": 40}"))
        advanceTimeBy(1_900)
        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_MEASURE).isEmpty())
        advanceTimeBy(200)

        assertEquals(1, sent(APICommands.ROOM_CORRECTION_SESSION_MEASURE).size)
        assertNull(viewModel.state.value.countdown)
    }

    @Test
    fun `the countdown of a spot stops once the server asks for another spot`() = runTest {
        val viewModel = started()
        emitSession(SPOT_READY.replace("}", ", \"next_spot\": 1}"))
        runCurrent()
        viewModel.startCountdown()
        advanceTimeBy(1_000)

        emitSession(SPOT_READY.replace("}", ", \"next_spot\": 0}"))
        advanceTimeBy(5_000)

        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_MEASURE).isEmpty())
        assertNull(viewModel.state.value.countdown)
    }

    @Test
    fun `the countdown of a spot stops once another device changes the volume`() = runTest {
        val viewModel = started()
        emitSession(SPOT_READY)
        runCurrent()
        viewModel.startCountdown()
        advanceTimeBy(1_000)

        emitSession(SPOT_READY.replace("\"phone_checked\": true", "\"phone_checked\": false"))
        advanceTimeBy(5_000)

        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_MEASURE).isEmpty())
        assertNull(viewModel.state.value.countdown)
    }

    @Test
    fun `the countdown of a spot stops once another device plays the noise of the volume step`() = runTest {
        val viewModel = started()
        emitSession(SPOT_READY)
        runCurrent()
        viewModel.startCountdown()
        advanceTimeBy(1_000)

        emitSession(NOISE)
        advanceTimeBy(5_000)

        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_MEASURE).isEmpty())
        assertNull(viewModel.state.value.countdown)
    }

    @Test
    fun `the countdown of a spot stops once another phone takes the microphone over`() = runTest {
        val viewModel = started()
        links.single().reply("""{"type":"ready"}""")
        emitSession(SPOT_READY)
        runCurrent()
        viewModel.startCountdown()
        advanceTimeBy(1_000)

        links.single().server.trySend(CaptureInbound.Closed(1000, ""))
        advanceTimeBy(5_000)

        assertTrue(viewModel.state.value.yielded)
        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_MEASURE).isEmpty())
        assertNull(viewModel.state.value.countdown)
    }

    @Test
    fun `leaving the front during the countdown of a spot starts no spot`() = runTest {
        val viewModel = started()
        emitSession(SPOT_READY)
        runCurrent()
        viewModel.startCountdown()
        advanceTimeBy(1_000)

        viewModel.setForeground(false)
        advanceTimeBy(5_000)

        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_MEASURE).isEmpty())
        assertNull(viewModel.state.value.countdown)
    }

    @Test
    fun `the countdown of a spot stops once the next spot can no longer start`() = runTest {
        val viewModel = started()
        emitSession(SPOT_READY)
        runCurrent()
        viewModel.startCountdown()
        advanceTimeBy(1_000)

        emitSession(SPOT_READY.replace("\"can_measure\": true", "\"can_measure\": false"))
        advanceTimeBy(5_000)

        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_MEASURE).isEmpty())
        assertNull(viewModel.state.value.countdown)
    }

    @Test
    fun `the end of a spot recorded here is signalled once and a failed spot not at all`() = runTest {
        val viewModel = started()
        val signals = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.spotRecorded.collect { signals += it }
        }
        emitSession("""{"session_id": "s1", "state": "measuring", "phone_checked": true}""")
        runCurrent()

        emitSession(spotDone(1, SPOT_ANALYZING))
        runCurrent()
        emitSession(spotDone(1, SPOT_ANALYZING))
        runCurrent()
        emitSession(measuring(1, SPOT_ANALYZING))
        emitSession(spotDone(1, SPOT_ANALYZING, error = "playback_failed"))
        runCurrent()

        assertEquals(1, signals.size)
    }

    @Test
    fun `a good spot after a failed one is signalled although the session still carries the old error`() = runTest {
        val viewModel = started()
        val signals = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.spotRecorded.collect { signals += it }
        }
        emitSession(measuring(0))
        emitSession(spotDone(0, error = "playback_failed"))
        runCurrent()

        emitSession(measuring(0, error = "playback_failed"))
        emitSession(spotDone(1, SPOT_ANALYZING, error = "playback_failed"))
        runCurrent()

        assertEquals(1, signals.size)
    }

    @Test
    fun `a spot measured again is signalled`() = runTest {
        val viewModel = started()
        val signals = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.spotRecorded.collect { signals += it }
        }
        emitSession(measuring(0, SPOT_OK))
        emitSession(spotDone(1, SPOT_ANALYZING))
        runCurrent()

        assertEquals(1, signals.size)
    }

    @Test
    fun `a spot cut short because the app left the front is not signalled as recorded`() = runTest {
        val viewModel = started()
        val signals = mutableListOf<Unit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.spotRecorded.collect { signals += it }
        }
        emitSession("""{"session_id": "s1", "state": "measuring", "phone_checked": true}""")
        runCurrent()

        viewModel.setForeground(false)
        emitSession("""{"session_id": "s1", "state": "spot_done", "phone_checked": true, "error": "capture_lost"}""")
        runCurrent()

        assertTrue(signals.isEmpty())
    }

    @Test
    fun `a result is saved with its selected version and the name and then the profiles show`() = runTest {
        val viewModel = started()
        emitSession(RESULT)
        runCurrent()
        viewModel.nameResult(true)
        assertEquals(Page.NAME, viewModel.state.value.page)

        viewModel.save("Evening")
        runCurrent()

        assertEquals(listOf("detailed"), sentArgs(APICommands.ROOM_CORRECTION_PROFILES_SAVE, "variant"))
        assertEquals(listOf("Evening"), sentArgs(APICommands.ROOM_CORRECTION_PROFILES_SAVE, "name"))
        assertEquals(Page.PROFILES, viewModel.state.value.page)
    }

    @Test
    fun `leaving a result ends its preview and keeps the result`() = runTest {
        val viewModel = started()
        emitSession(RESULT)
        runCurrent()

        viewModel.stop()
        runCurrent()

        assertEquals(listOf("null"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_PREVIEW, "variant"))
        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_CANCEL).isEmpty())
    }

    @Test
    fun `the volume step goes back to the spots while the microphone check still holds`() = runTest {
        val viewModel = started()
        emitSession(VOLUME_BETWEEN_SPOTS)
        viewModel.changeVolume()
        emitSession(VOLUME_BETWEEN_SPOTS.replace("spot_done", "level"))
        runCurrent()
        viewModel.setForeground(false)
        viewModel.setForeground(true)
        emitSession(VOLUME_BETWEEN_SPOTS)
        runCurrent()
        assertEquals(Page.LEVEL, viewModel.state.value.page)
        assertTrue(viewModel.state.value.interrupted)

        viewModel.volumeReady()
        runCurrent()

        assertEquals(Page.MEASURING, viewModel.state.value.page)
        assertFalse(viewModel.state.value.interrupted)
        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_MEASURE).isEmpty())
    }

    @Test
    fun `the volume step checks the microphone again for a volume that is still on its way`() = runTest {
        val viewModel = started()
        emitSession(VOLUME_BETWEEN_SPOTS)
        viewModel.changeVolume()
        runCurrent()
        val answer = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME] = answer

        viewModel.setVolume(35)
        viewModel.volumeReady()
        answer.complete(Unit)
        runCurrent()

        assertEquals(1, sent(APICommands.ROOM_CORRECTION_SESSION_MEASURE).size)
    }

    @Test
    fun `the volume step does not go back to the spots with a refused volume`() = runTest {
        val viewModel = started()
        emitSession(VOLUME_BETWEEN_SPOTS)
        viewModel.changeVolume()
        client.errors[APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME] = "invalid_volume"
        viewModel.setVolume(35)
        advanceTimeBy(300)
        runCurrent()

        viewModel.volumeReady()
        runCurrent()

        assertEquals(Page.LEVEL, viewModel.state.value.page)
        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_MEASURE).isEmpty())

        client.errors.remove(APICommands.ROOM_CORRECTION_SESSION_SET_VOLUME)
        viewModel.volumeReady()
        runCurrent()

        assertEquals(1, sent(APICommands.ROOM_CORRECTION_SESSION_MEASURE).size)
    }

    @Test
    fun `leaving a result drops the preview still waiting and ends the preview after the one on its way`() = runTest {
        val viewModel = started()
        emitSession(RESULT)
        runCurrent()
        val answered = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_PREVIEW] = answered
        viewModel.preview.select(false)
        viewModel.preview.select(true)
        runCurrent()
        var left = false

        viewModel.leave { left = true }
        runCurrent()
        assertFalse(left)
        answered.complete(Unit)
        runCurrent()

        assertEquals(listOf("off", null), sentVariants())
        assertTrue(left)
    }

    @Test
    fun `the switch shows the preview of the server except while a choice made here is on its way`() = runTest {
        val viewModel = started()
        emitSession(RESULT)
        runCurrent()
        val answered = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_PREVIEW] = answered

        viewModel.preview.select(true)
        runCurrent()
        emitSession(resultPreviewing("off"))
        runCurrent()
        assertEquals(true, viewModel.preview.state.value.on)

        answered.complete(Unit)
        runCurrent()
        emitSession(resultPreviewing("off"))
        runCurrent()
        assertEquals(false, viewModel.preview.state.value.on)
        assertEquals("detailed", viewModel.preview.state.value.variant)
    }

    @Test
    fun `a refused preview shows what the server plays and its error`() = runTest {
        val viewModel = started()
        emitSession(RESULT)
        runCurrent()
        client.errors[APICommands.ROOM_CORRECTION_SESSION_PREVIEW] = "grouped_player"

        viewModel.preview.select(true)
        runCurrent()

        assertNull(viewModel.preview.state.value.on)
        assertEquals("grouped_player", viewModel.preview.state.value.error?.code)
    }

    @Test
    fun `a blind comparison on another device is left alone by the switch and by leaving`() = runTest {
        val viewModel = started()
        emitSession(resultPreviewing("unknown"))
        runCurrent()

        viewModel.preview.select(true)
        viewModel.leave {}
        runCurrent()

        assertTrue(viewModel.preview.state.value.comparingElsewhere)
        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_PREVIEW).isEmpty())
    }

    @Test
    fun `leaving an adjusted correction keeps it while another device compares`() = runTest {
        val viewModel = started()
        emitSession(EDIT.replace("\"profile_id\"", "\"preview\": \"unknown\", \"profile_id\""))
        runCurrent()
        assertTrue(viewModel.preview.state.value.comparingElsewhere)

        viewModel.leave {}
        runCurrent()

        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_DISCARD).isEmpty())
        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_PREVIEW).isEmpty())
    }

    @Test
    fun `a sound change turns the correction on and tells that it updates until the player plays it`() = runTest {
        val viewModel = started()
        emitSession(RESULT)
        runCurrent()
        val designed = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_DESIGN] = designed

        viewModel.preview.setSound(Sound(preset = SOUND_WARM))
        runCurrent()
        emitSession(RESULT)
        runCurrent()
        assertEquals(listOf("detailed"), sentVariants())
        assertTrue(viewModel.preview.state.value.updating)

        designed.complete(Unit)
        runCurrent()
        assertFalse(viewModel.preview.state.value.updating)
    }

    @Test
    fun `a sound change still updates once the correction is switched off and that is heard`() = runTest {
        val viewModel = started()
        emitSession(RESULT)
        runCurrent()
        val designed = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_DESIGN] = designed

        viewModel.preview.setSound(Sound(preset = SOUND_WARM))
        viewModel.preview.select(false)
        runCurrent()
        assertFalse(viewModel.preview.state.value.switching)
        assertTrue(viewModel.preview.state.value.updating)

        designed.complete(Unit)
        runCurrent()
        assertFalse(viewModel.preview.state.value.updating)
    }

    @Test
    fun `a sound change that waits for an earlier one still updates once the earlier one is designed`() = runTest {
        val viewModel = started()
        emitSession(RESULT)
        runCurrent()
        val first = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_DESIGN] = first
        viewModel.preview.setSound(Sound(preset = SOUND_WARM))
        runCurrent()
        val second = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_DESIGN] = second
        viewModel.preview.setSound(Sound(preset = SOUND_NEUTRAL))
        viewModel.preview.select(false)

        first.complete(Unit)
        runCurrent()
        assertTrue(viewModel.preview.state.value.updating)

        second.complete(Unit)
        runCurrent()
        assertFalse(viewModel.preview.state.value.updating)
    }

    @Test
    fun `a sound change that gets no answer stops updating and tells the error`() = runTest {
        val viewModel = started()
        emitSession(RESULT)
        runCurrent()
        client.failures += APICommands.ROOM_CORRECTION_SESSION_DESIGN

        viewModel.preview.setSound(Sound(preset = SOUND_WARM))
        runCurrent()

        assertFalse(viewModel.preview.state.value.updating)
        assertFalse(viewModel.preview.state.value.switching)
        assertNotNull(viewModel.preview.state.value.error)
    }

    @Test
    fun `the sound shows the change made here until it is designed and then the sound of the server`() = runTest {
        val viewModel = started()
        emitSession(RESULT)
        runCurrent()
        val designed = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_DESIGN] = designed

        viewModel.preview.setSound(Sound(preset = SOUND_WARM))
        runCurrent()
        emitSession(RESULT)
        runCurrent()
        assertEquals(SOUND_WARM, viewModel.preview.state.value.sound.preset)

        designed.complete(Unit)
        runCurrent()
        assertEquals(SOUND_NEUTRAL, viewModel.preview.state.value.sound.preset)
    }

    @Test
    fun `a designed sound shows from the answer before the session reports it`() = runTest {
        val viewModel = started()
        emitSession(RESULT)
        runCurrent()
        client.results[APICommands.ROOM_CORRECTION_SESSION_DESIGN] =
            """{"session_id": "s1", "state": "result", "result": {"selected": "detailed", "design": {"sound": {"preset": "warm"}}}}"""

        viewModel.preview.setSound(Sound(preset = SOUND_WARM))
        runCurrent()

        assertEquals(SOUND_WARM, viewModel.preview.state.value.sound.preset)
    }

    @Test
    fun `a version the result no longer offers falls back to the recommended one`() = runTest {
        val viewModel = started()
        emitSession(RESULT)
        runCurrent()
        viewModel.preview.selectVariant("bass_timing")

        emitSession(
            """{"session_id": "s1", "state": "result",
                "result": {"selected": "detailed", "variants": {"bass_timing": {"not_allowed": "quick"}}}}""",
        )
        runCurrent()

        assertEquals("parametric", viewModel.preview.state.value.variant)
    }

    @Test
    fun `with the correction off the version follows the server unless one was picked here`() = runTest {
        val viewModel = started()
        emitSession(
            """{"session_id": "s1", "state": "result", "preview": "parametric", "result": {"selected": "parametric"}}""",
        )
        runCurrent()

        emitSession(resultPreviewing("off"))
        runCurrent()
        assertEquals("detailed", viewModel.preview.state.value.variant)

        viewModel.preview.selectVariant("full_timing")
        emitSession(resultPreviewing("off"))
        runCurrent()
        assertEquals("full_timing", viewModel.preview.state.value.variant)
    }

    @Test
    fun `a version picked while the correction is off plays once it is on and is saved once it is heard`() = runTest {
        val viewModel = started()
        emitSession(RESULT)
        runCurrent()

        viewModel.preview.selectVariant("full_timing")
        runCurrent()
        assertTrue(sentVariants().isEmpty())
        viewModel.preview.select(true)
        emitSession(resultPreviewing("full_timing").replace("\"preview\"", "\"preview_switching\": true, \"preview\""))
        runCurrent()
        viewModel.save(null)
        runCurrent()
        assertTrue(sent(APICommands.ROOM_CORRECTION_PROFILES_SAVE).isEmpty())

        emitSession(resultPreviewing("full_timing"))
        runCurrent()
        viewModel.save(null)
        runCurrent()

        assertEquals(listOf("full_timing"), sentVariants())
        assertEquals(listOf("full_timing"), sentArgs(APICommands.ROOM_CORRECTION_PROFILES_SAVE, "variant"))
    }

    @Test
    fun `a version picked right before the correction goes off is kept while an earlier preview is answered`() = runTest {
        val viewModel = started()
        emitSession(RESULT)
        runCurrent()
        val answer = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_PREVIEW] = answer

        viewModel.preview.select(true)
        runCurrent()
        viewModel.preview.selectVariant("full_timing")
        viewModel.preview.select(false)
        answer.complete(Unit)
        runCurrent()
        emitSession(resultPreviewing("off"))
        runCurrent()
        assertEquals("full_timing", viewModel.preview.state.value.variant)

        viewModel.preview.select(true)
        runCurrent()
        assertEquals(listOf("detailed", "off", "full_timing"), sentVariants())
    }

    @Test
    fun `a design change sends only the options the result knows`() = runTest {
        val viewModel = started()
        emitSession(ADVANCED_RESULT)
        runCurrent()

        viewModel.preview.setOptions(mapOf("dip_lift" to true, "future_option" to true))
        runCurrent()

        val options = sent(APICommands.ROOM_CORRECTION_SESSION_DESIGN).single().args!!.getValue("options").jsonObject
        assertEquals(setOf("dip_lift"), options.keys)
    }

    @Test
    fun `an option change still updates once a precision picked right after it is heard`() = runTest {
        val viewModel = started()
        emitSession(ADVANCED_RESULT)
        runCurrent()
        val designed = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_DESIGN] = designed

        viewModel.preview.setOptions(mapOf("ringing_correction" to true, "dip_lift" to true))
        viewModel.preview.selectVariant("detailed")
        runCurrent()
        assertFalse(viewModel.preview.state.value.switching)
        assertTrue(viewModel.preview.state.value.updating)

        designed.complete(Unit)
        runCurrent()
        assertFalse(viewModel.preview.state.value.updating)
    }

    @Test
    fun `reset puts the offered options and the version back to the recommended ones and keeps the sound`() = runTest {
        val viewModel = started()
        emitSession(ADVANCED_RESULT)
        runCurrent()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_DESIGN] = CompletableDeferred()
        viewModel.preview.setSound(Sound(preset = SOUND_WARM))
        viewModel.preview.setOptions(mapOf("ringing_correction" to false, "dip_lift" to true))
        viewModel.preview.selectVariant("detailed")

        viewModel.preview.resetAdvanced()

        val state = viewModel.preview.state.value
        assertEquals(mapOf("ringing_correction" to true, "dip_lift" to false), state.options)
        assertEquals("parametric", state.variant)
        assertEquals(SOUND_WARM, state.sound.preset)
    }

    @Test
    fun `reset leaves virtual bass as it is`() = runTest {
        val viewModel = started()
        emitSession(VIRTUAL_BASS_RESULT)
        runCurrent()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_DESIGN] = CompletableDeferred()
        viewModel.preview.setOptions(mapOf("dip_lift" to true, "virtual_bass" to false))

        viewModel.preview.resetAdvanced()

        assertEquals(mapOf("dip_lift" to false, "virtual_bass" to false), viewModel.preview.state.value.options)
    }

    @Test
    fun `an adjusted correction has changes once its virtual bass is switched`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_PROFILES_EDIT] =
            VIRTUAL_BASS_RESULT.replace("\"state\"", "\"profile_id\": \"p1\", \"state\"")
        val viewModel = viewModel()
        viewModel.adjust("p1")
        runCurrent()
        assertFalse(viewModel.hasUnsavedChanges())
        client.holds[APICommands.ROOM_CORRECTION_SESSION_DESIGN] = CompletableDeferred()

        val saved = viewModel.preview.state.value.options
        viewModel.preview.setOptions(saved + ("virtual_bass" to false))
        assertTrue(viewModel.hasUnsavedChanges())

        viewModel.preview.setOptions(saved)
        assertFalse(viewModel.hasUnsavedChanges())
    }

    @Test
    fun `an adjusted correction starts at its own version and is saved in place under its name`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_PROFILES_EDIT] = EDIT
        val viewModel = viewModel()

        viewModel.adjust("p1")
        runCurrent()
        assertEquals(Page.RESULT, viewModel.state.value.page)
        viewModel.saveResult()
        runCurrent()

        val save = sent(APICommands.ROOM_CORRECTION_PROFILES_SAVE).single().args!!
        assertEquals("bass_timing", save.getValue("variant").jsonPrimitive.content)
        assertNull(save.getValue("name").jsonPrimitive.contentOrNull)
    }

    @Test
    fun `an adjusted correction has changes once its version or sound differs from the saved one`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_PROFILES_EDIT] = EDIT
        val viewModel = viewModel()
        viewModel.adjust("p1")
        runCurrent()
        assertFalse(viewModel.hasUnsavedChanges())

        viewModel.preview.selectVariant("detailed")
        assertTrue(viewModel.hasUnsavedChanges())
        viewModel.preview.selectVariant("bass_timing")
        emitSession(EDIT.replace("\"bass_timing\"", "\"bass_timing\", \"design\": {\"sound\": {\"preset\": \"warm\"}}"))
        runCurrent()
        assertTrue(viewModel.hasUnsavedChanges())
    }

    @Test
    fun `changes of a saved correction that can no longer be saved are not asked about`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_PROFILES_EDIT] = EDIT
        val viewModel = viewModel()
        viewModel.adjust("p1")
        runCurrent()
        viewModel.preview.selectVariant("detailed")
        runCurrent()
        assertTrue(viewModel.hasUnsavedChanges())

        emitSession(EDIT.replace(""""state": "result"""", """"state": "cancelled""""))
        runCurrent()

        assertEquals(Page.ENDED, viewModel.state.value.page)
        assertFalse(viewModel.hasUnsavedChanges())
    }

    @Test
    fun `leaving an adjusted correction drops the changes`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_PROFILES_EDIT] = EDIT
        val viewModel = viewModel()
        viewModel.adjust("p1")
        runCurrent()

        viewModel.restart()
        runCurrent()

        assertEquals(1, sent(APICommands.ROOM_CORRECTION_SESSION_DISCARD).size)
    }

    @Test
    fun `adjusting while the player measures shows its measurement and tells why`() = runTest {
        client.errors[APICommands.ROOM_CORRECTION_PROFILES_EDIT] = "invalid_state"
        val viewModel = viewModel()
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[$OPEN]"

        viewModel.adjust("p1")
        runCurrent()

        assertEquals(RoomCorrectionViewModel.MEASURING_ERROR, viewModel.state.value.error?.code)
        assertEquals("s1", viewModel.state.value.open?.sessionId)
    }

    @Test
    fun `the open measurement of the player is offered and continues without a new start`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[$OPEN]"
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] = OPEN
        val viewModel = viewModel()
        assertEquals("s1", viewModel.state.value.open?.sessionId)

        viewModel.continueOpen()
        runCurrent()

        assertEquals(Page.MEASURING, viewModel.state.value.page)
        assertNull(viewModel.state.value.open)
        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_START).isEmpty())
    }

    @Test
    fun `a result left open plays its selected version again when it continues`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[$RESULT]"
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] = RESULT
        val viewModel = viewModel()

        viewModel.continueOpen()
        runCurrent()

        assertEquals(listOf<String?>("detailed"), sentVariants())
        assertEquals(true, viewModel.preview.state.value.on)
    }

    @Test
    fun `a result left open on a grouped player previews nothing when it continues`() = runTest {
        val grouped = RESULT.replace(""""state": "result",""", """"state": "result", "error": "grouped_player",""")
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[$grouped]"
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] = grouped
        val viewModel = viewModel()

        viewModel.continueOpen()
        runCurrent()

        assertTrue(sentVariants().isEmpty())
    }

    @Test
    fun `a result left open that still plays a preview keeps it when it continues`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[${resultPreviewing("off")}]"
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] = resultPreviewing("off")
        val viewModel = viewModel()

        viewModel.continueOpen()
        runCurrent()

        assertTrue(sentVariants().isEmpty())
    }

    @Test
    fun `an open measurement that still needs the microphone does not continue on a remote connection`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[$OPEN]"
        val viewModel = remoteViewModel()

        viewModel.continueOpen()
        runCurrent()

        assertNull(viewModel.state.value.session)
        assertEquals("s1", viewModel.state.value.open?.sessionId)
    }

    @Test
    fun `an open measurement continues on a remote connection once its result is computed`() = runTest {
        val computing = OPEN.replace("spot_done", "computing")
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[$computing]"
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] = computing
        val viewModel = remoteViewModel()

        viewModel.continueOpen()
        runCurrent()

        assertEquals(Page.COMPUTING, viewModel.state.value.page)
    }

    @Test
    fun `an open result continues on a remote connection`() = runTest {
        val result = OPEN.replace("spot_done", "result")
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[$result]"
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] = result
        val viewModel = remoteViewModel()

        viewModel.continueOpen()
        runCurrent()

        assertEquals(Page.RESULT, viewModel.state.value.page)
    }

    @Test
    fun `a link to a measurement joins it without a new start and records only once the phone is turned`() = runTest {
        val viewModel = viewModel(RoomCorrectionLink.Session("s1"))

        assertEquals("s1", viewModel.state.value.session?.sessionId)
        assertEquals(Page.PREPARE, viewModel.state.value.page)
        assertEquals(0, microphone.open)
        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_START).isEmpty())
    }

    @Test
    fun `a phone that joins a measurement takes the microphone over once it is turned`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] =
            """{"session_id": "s1", "state": "ready", "capture": {"connected": true}}"""
        val viewModel = viewModel(RoomCorrectionLink.Session("s1"))
        assertEquals(Page.PREPARE, viewModel.state.value.page)
        assertEquals(0, microphone.open)

        turnPhone(viewModel, turned = true, forMs = 800)

        assertEquals(Page.LEVEL, viewModel.state.value.page)
        assertFalse(viewModel.state.value.yielded)
        assertEquals(1, microphone.open)
    }

    @Test
    fun `a measurement a link joins keeps running when the screen closes before it arrives`() = runTest {
        val answer = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_GET] = answer
        val viewModel = viewModel(RoomCorrectionLink.Session("s1"))

        viewModel.stop()
        answer.complete(Unit)
        runCurrent()

        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_CANCEL).isEmpty())
    }

    @Test
    fun `leaving the result of a joined measurement keeps the preview of the other device`() = runTest {
        val viewModel = viewModel(RoomCorrectionLink.Session("s1"))
        emitSession(resultPreviewing("detailed"))
        runCurrent()

        viewModel.stop()
        runCurrent()

        assertTrue(sentVariants().isEmpty())
    }

    @Test
    fun `leaving the result of a joined measurement ends the preview chosen here`() = runTest {
        val viewModel = viewModel(RoomCorrectionLink.Session("s1"))
        emitSession(resultPreviewing("detailed"))
        runCurrent()
        viewModel.preview.select(false)
        runCurrent()

        viewModel.stop()
        runCurrent()

        assertEquals(listOf("off", null), sentVariants())
    }

    @Test
    fun `a link to a player opens the setup of a new measurement`() = runTest {
        val viewModel = viewModel(RoomCorrectionLink.Player("player"))

        assertEquals(Page.SETUP, viewModel.state.value.page)
        assertTrue(client.sent.none { it.command == APICommands.ROOM_CORRECTION_SESSION_START })
    }

    @Test
    fun `a change of a saved correction that was left open is offered`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[$EDIT]"

        val viewModel = viewModel()

        assertEquals("p1", viewModel.state.value.open?.profileId)
    }

    @Test
    fun `adjusting a correction with changes left open goes on with them`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[$EDIT]"
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] = EDIT
        val viewModel = viewModel()
        assertFalse(viewModel.dropsOpenChanges("p1"))
        assertTrue(viewModel.dropsOpenChanges("p2"))

        viewModel.adjust("p1")
        runCurrent()

        assertEquals("p1", viewModel.state.value.session?.profileId)
        assertEquals(emptyList(), sent(APICommands.ROOM_CORRECTION_PROFILES_EDIT))
    }

    @Test
    fun `an open measurement that arrives after the screen closed keeps running`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[$OPEN]"
        client.results[APICommands.ROOM_CORRECTION_SESSION_GET] = OPEN
        val viewModel = viewModel()
        val answer = CompletableDeferred<Unit>()
        client.holds[APICommands.ROOM_CORRECTION_SESSION_GET] = answer
        viewModel.continueOpen()
        runCurrent()

        viewModel.stop()
        answer.complete(Unit)
        runCurrent()

        assertTrue(sent(APICommands.ROOM_CORRECTION_SESSION_CANCEL).isEmpty())
        assertNull(viewModel.state.value.session)
    }

    @Test
    fun `stopping the open measurement discards it also while it measures`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[$OPEN]"
        val viewModel = viewModel()
        viewModel.stopOpen()
        runCurrent()

        assertEquals(listOf("s1"), sentArgs(APICommands.ROOM_CORRECTION_SESSION_DISCARD, "session_id"))
        assertNull(viewModel.state.value.open)
    }

    @Test
    fun `an open measurement another device ended is no longer offered`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[$OPEN]"
        val viewModel = viewModel()

        emitSession(OPEN.replace("spot_done", "cancelled"))
        runCurrent()

        assertNull(viewModel.state.value.open)
    }

    @Test
    fun `an open measurement the server forgot goes away without an error`() = runTest {
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[$OPEN]"
        client.errors[APICommands.ROOM_CORRECTION_SESSION_GET] = "unknown_session"
        val viewModel = viewModel()

        viewModel.continueOpen()
        runCurrent()

        assertNull(viewModel.state.value.open)
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun `the open measurement is looked up again after a reconnect`() = runTest {
        val viewModel = viewModel()
        client.results[APICommands.ROOM_CORRECTION_SESSION_LIST] = "[$OPEN]"

        client.ready.value = false
        runCurrent()
        client.ready.value = true
        runCurrent()

        assertEquals("s1", viewModel.state.value.open?.sessionId)
    }

    private companion object {
        const val SPOT_ANALYZING = """{"index": 0, "status": "analyzing"}"""
        const val SPOT_OK = """{"index": 0, "status": "ok"}"""

        /** [next] is the spot the session measures next. */
        fun measuring(next: Int, vararg spots: String, error: String? = null) =
            spotSession("measuring", next, spots, error)

        fun spotDone(next: Int, vararg spots: String, error: String? = null) =
            spotSession("spot_done", next, spots, error)

        private fun spotSession(state: String, next: Int, spots: Array<out String>, error: String?) =
            """{"session_id": "s1", "state": "$state", "phone_checked": true, "next_spot": $next, """ +
                """"spots": [${spots.joinToString()}]""" +
                (error?.let { """, "error": "$it"}""" } ?: "}")
        const val COMPUTING = """{"session_id": "s1", "state": "computing"}"""
        const val SPOT_READY =
            """{"session_id": "s1", "state": "ready", "phone_checked": true, "can_measure": true}"""
        const val NOISE = """{"session_id": "s1", "state": "level", "phone_checked": true, "can_measure": true}"""
        const val VOLUME_BETWEEN_SPOTS =
            """{"session_id": "s1", "state": "spot_done", "phone_checked": true, "can_set_volume": true}"""
        const val RESULT =
            """{"session_id": "s1", "state": "result", "result": {"recommended": "parametric", "selected": "detailed"}}"""

        const val EDIT = """{"session_id": "s1", "player_id": "player", "state": "result", "profile_id": "p1",
            "result": {"selected": "bass_timing"}}"""
        const val ADVANCED_RESULT = """{"session_id": "s1", "state": "result", "result": {
            "available_options": ["ringing_correction", "dip_lift"],
            "default_options": {"ringing_correction": true, "dip_lift": false}}}"""
        const val VIRTUAL_BASS_RESULT = """{"session_id": "s1", "player_id": "player", "state": "result", "result": {
            "available_options": ["dip_lift", "virtual_bass"],
            "default_options": {"dip_lift": false, "virtual_bass": true},
            "design": {"options": {"dip_lift": false, "virtual_bass": true}}}}"""

        fun resultPreviewing(preview: String) =
            """{"session_id": "s1", "state": "result", "preview": "$preview", "result": {"selected": "detailed"}}"""
        const val OPEN = """{"session_id": "s1", "player_id": "player", "state": "spot_done", "phone_checked": true}"""
        const val WAITING = """{"session_id": "s1", "state": "waiting_for_mic"}"""
        const val CALIBRATED_WAITING =
            """{"session_id": "s1", "state": "waiting_for_mic", "calibration": {"calibration_id": "c1"}}"""
        val UMIK = CaptureInput("UMIK-1", builtIn = false)
        const val CHECKED =
            """{"session_id": "s1", "state": "ready", "checks": {"quiet": {"ok": true}}, "can_set_volume": true}"""
        val REMOTE = RemoteId("PGSVXKGZJCFA6MOH4UPBH5Q9HY")
    }
}
