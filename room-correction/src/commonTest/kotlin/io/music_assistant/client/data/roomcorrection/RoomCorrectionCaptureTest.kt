package io.music_assistant.client.data.roomcorrection

import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.webrtc.model.RemoteId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RoomCorrectionCaptureTest {
    private val microphone = FakeMicrophone()
    private val links = mutableListOf<FakeCaptureLink>()
    private val client = FakeRoomCorrectionClient(mutableMapOf()).apply {
        sessionState.value = directSession(schemaVersion = 0)
    }

    private fun TestScope.capture() = RoomCorrectionCapture(backgroundScope, client, microphone) {
        FakeCaptureLink().also { links += it }
    }.also { runCurrent() }

    @Test
    fun `the microphone records only between open and close`() = runTest {
        val capture = capture()
        assertEquals(0, microphone.open)

        capture.open(Recording("s1"))
        runCurrent()
        assertEquals(1, microphone.open)
        assertTrue(""""session_id":"s1"""" in links.single().sent[1] as String)

        capture.close()
        runCurrent()
        assertEquals(0, microphone.open)
        assertTrue(links.single().closed)
    }

    @Test
    fun `opening the session that already records starts nothing new`() = runTest {
        val capture = capture()
        capture.open(Recording("s1"))
        runCurrent()

        capture.open(Recording("s1"))
        runCurrent()

        assertEquals(listOf("open"), microphone.log)
    }

    @Test
    fun `the next capture starts only once the microphone of the one before it closed`() = runTest {
        microphone.closingMs = 500
        val capture = capture()
        capture.open(Recording("s1"))
        runCurrent()

        capture.open(Recording("s2"))
        advanceTimeBy(400)
        runCurrent()
        assertEquals(listOf("open"), microphone.log)
        advanceTimeBy(200)
        runCurrent()

        assertEquals(listOf("open", "close", "open"), microphone.log)
    }

    @Test
    fun `a capture the server ends shows why and records again on reconnect`() = runTest {
        val capture = capture()
        capture.open(Recording("s1"))
        runCurrent()
        links.single().reply("""{"type":"error","code":"capture_lost"}""")
        runCurrent()

        assertEquals(true to "capture_lost", capture.state.value.run { failed to failure })
        assertEquals(0, microphone.open)

        capture.reconnect()
        runCurrent()
        assertFalse(capture.state.value.failed)
        assertEquals(1, microphone.open)
    }

    @Test
    fun `a microphone that cannot start fails the capture with its reason`() = runTest {
        microphone.failure = MicrophoneFailure(MIC_INTERRUPTED_FAILURE)
        val capture = capture()

        capture.open(Recording("s1"))
        runCurrent()

        assertEquals(CaptureState(failed = true, failure = MIC_INTERRUPTED_FAILURE), capture.state.value)
        assertTrue(links.isEmpty())
    }

    @Test
    fun `a link that Ktor cancels while it opens fails the capture`() = runTest {
        val capture = RoomCorrectionCapture(backgroundScope, client, microphone) {
            throw CancellationException("socket is dead")
        }

        capture.open(Recording("s1"))
        runCurrent()

        assertEquals(LINK_FAILURE, capture.state.value.failure)
        assertEquals(0, microphone.open)
    }

    @Test
    fun `a recording that needs a connected microphone refuses the phone's own before it reaches the server`() =
        runTest {
            val capture = capture()
            capture.open(Recording("s1", calibrated = true))
            runCurrent()

            assertEquals(BUILT_IN_MIC_FAILURE, capture.state.value.failure)
            assertEquals(true, microphone.external)
            assertTrue(links.isEmpty())
        }

    @Test
    fun `a recording that needs a connected microphone refuses one whose input is not known`() = runTest {
        microphone.input = null
        val capture = capture()

        capture.open(Recording("s1", calibrated = true))
        advanceTimeBy(5_000)

        assertEquals(BUILT_IN_MIC_FAILURE, capture.state.value.failure)
        assertTrue(links.isEmpty())
    }

    @Test
    fun `a connected microphone that is known only after the start records`() = runTest {
        microphone.input = null
        val capture = capture()
        capture.open(Recording("s1", calibrated = true), waitForMicrophone = true)
        runCurrent()

        microphone.identify(UMIK)
        runCurrent()

        assertEquals(CaptureState(input = UMIK), capture.state.value)
        assertEquals(1, links.size)
        assertEquals(listOf("open"), microphone.log)
    }

    @Test
    fun `the phone's own microphone that is known only after the start is refused`() = runTest {
        microphone.input = null
        val capture = capture()
        capture.open(Recording("s1", calibrated = true))
        runCurrent()

        microphone.identify(CaptureInput("Phone", builtIn = true))
        runCurrent()

        assertEquals(BUILT_IN_MIC_FAILURE, capture.state.value.failure)
        assertTrue(links.isEmpty())
    }

    @Test
    fun `a microphone that changes before it is known fails with that reason`() = runTest {
        microphone.input = null
        val capture = capture()
        capture.open(Recording("s1", calibrated = true))
        runCurrent()

        microphone.reroute(UMIK)
        runCurrent()

        assertEquals(MIC_ROUTE_CHANGED_FAILURE, capture.state.value.failure)
    }

    @Test
    fun `a refused recording closes the microphone`() = runTest {
        val capture = capture()
        capture.open(Recording("s1", calibrated = true))
        runCurrent()

        assertEquals(0, microphone.open)
    }

    @Test
    fun `a refused recording that waits for a connected microphone keeps the microphone open`() = runTest {
        val capture = capture()
        capture.open(Recording("s1", calibrated = true), waitForMicrophone = true)
        runCurrent()

        assertEquals(1, microphone.open)
        assertEquals(BUILT_IN_MIC_FAILURE, capture.state.value.failure)
    }

    @Test
    fun `a remote connection opens no microphone`() = runTest {
        val direct = client.sessionState.value as SessionState.Connected.Direct
        client.sessionState.value = SessionState.Connected.WebRTC(REMOTE, direct.connectionData)
        val capture = capture()

        capture.open(Recording("s1"))
        runCurrent()

        assertEquals(RoomCorrectionCapture.NO_SERVER_FAILURE, capture.state.value.failure)
        assertEquals(emptyList(), microphone.log)
    }

    private companion object {
        val UMIK = CaptureInput("UMIK-1", builtIn = false)
        val REMOTE = RemoteId("PGSVXKGZJCFA6MOH4UPBH5Q9HY")
    }
}
