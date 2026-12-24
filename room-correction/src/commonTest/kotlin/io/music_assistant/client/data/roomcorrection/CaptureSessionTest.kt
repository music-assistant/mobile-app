package io.music_assistant.client.data.roomcorrection

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CaptureSessionTest {
    private val link = FakeCaptureLink()
    private val samples = Channel<MeasurementCapture.Samples>(Channel.UNLIMITED)

    private fun TestScope.start() = async { runCapture(link, "token-1", """{"type":"hello"}""", samples) }

    private fun chunk(value: Float) = MeasurementCapture.Samples(floatArrayOf(value), timestamp = 1.0)

    @Test
    fun `sends auth and hello and drops audio from before ready then streams until done`() = runTest {
        samples.trySend(chunk(1f))
        val result = start()
        runCurrent()
        assertEquals(listOf("auth", "hello"), link.types())

        link.reply("""{"type":"ready"}""")
        runCurrent()
        val recorded = chunk(2f)
        samples.trySend(recorded)
        runCurrent()
        assertEquals(listOf("auth", "hello", "audio"), link.types())
        assertContentEquals(recorded.toFrame(), link.sent.last() as ByteArray)

        link.reply("""{"type":"done"}""")
        assertEquals(CaptureOutcome.Done, result.await())
        assertTrue(link.closed)
    }

    @Test
    fun `a failed microphone is reported to the server before the link closes`() = runTest {
        val result = start()
        link.reply("""{"type":"ready"}""")
        runCurrent()

        samples.close(IllegalStateException("AudioRecord stopped"))

        assertEquals(CaptureOutcome.Failed(MICROPHONE_STOPPED_FAILURE), result.await())
        assertEquals(MICROPHONE_STOPPED_FAILURE, link.errorCode())
        assertTrue(link.closed)
    }

    @Test
    fun `a link that breaks is reported as a link failure`() = runTest {
        val result = start()
        link.reply("""{"type":"ready"}""")
        runCurrent()

        link.server.close(IllegalStateException("connection reset"))

        assertEquals(CaptureOutcome.Failed(LINK_FAILURE), result.await())
    }

    @Test
    fun `a link that Ktor cancels before ready is reported as a link failure`() = runTest {
        val result = start()
        runCurrent()

        link.server.close(CancellationException("socket is dead"))

        assertEquals(CaptureOutcome.Failed(LINK_FAILURE), result.await())
        assertEquals(0, currentTime)
        assertTrue(link.closed)
    }

    @Test
    fun `a send that Ktor cancels is reported before the server gives the audio up`() = runTest {
        val result = start()
        link.reply("""{"type":"ready"}""")
        runCurrent()
        link.sendFailure = CancellationException("socket is dead")
        samples.trySend(chunk(1f))

        assertEquals(CaptureOutcome.Failed(LINK_FAILURE), result.await())
        assertTrue(currentTime < SERVER_AUDIO_WAIT_MS)
    }

    @Test
    fun `a link that never finishes closing still reports the failure`() = runTest {
        link.closeHangs = true
        val result = start()
        link.reply("""{"type":"ready"}""")
        runCurrent()

        link.server.close(IllegalStateException("connection reset"))

        assertEquals(CaptureOutcome.Failed(LINK_FAILURE), result.await())
        assertTrue(currentTime < SERVER_AUDIO_WAIT_MS)
    }

    @Test
    fun `a capture can be cancelled while its link never finishes closing`() = runTest {
        link.closeHangs = true
        val result = start()
        link.reply("""{"type":"ready"}""")
        runCurrent()

        result.cancelAndJoin()

        assertTrue(link.closed)
    }

    @Test
    fun `a microphone taken away is reported with its reason`() = runTest {
        val result = start()
        link.reply("""{"type":"ready"}""")
        runCurrent()

        samples.close(MicrophoneFailure(MIC_INTERRUPTED_FAILURE))

        assertEquals(CaptureOutcome.Failed(MIC_INTERRUPTED_FAILURE), result.await())
        assertEquals(MIC_INTERRUPTED_FAILURE, link.errorCode())
    }

    @Test
    fun `a server that goes silent after ready ends the capture but not before the server gives the audio up`() = runTest {
        val result = start()
        link.reply("""{"type":"ready"}""")
        runCurrent()

        advanceTimeBy(SERVER_AUDIO_WAIT_MS)
        runCurrent()
        assertFalse(result.isCompleted)

        assertEquals(CaptureOutcome.Failed(LINK_FAILURE), result.await())
        assertTrue(link.closed)
    }

    @Test
    fun `the server's level messages keep a quiet capture open`() = runTest {
        val result = start()
        link.reply("""{"type":"ready"}""")
        advanceTimeBy(SERVER_AUDIO_WAIT_MS)
        link.reply("""{"type":"level","rms_dbfs":-40.0,"peak_dbfs":-20.0}""")
        runCurrent()
        advanceTimeBy(SERVER_AUDIO_WAIT_MS)
        link.reply("""{"type":"level","rms_dbfs":-40.0,"peak_dbfs":-20.0}""")
        runCurrent()
        advanceTimeBy(SERVER_AUDIO_WAIT_MS)
        runCurrent()

        assertFalse(result.isCompleted)
        result.cancel()
    }

    @Test
    fun `a server that never says ready is told so`() = runTest {
        val result = start()

        assertEquals(CaptureOutcome.Failed(NO_READY_FAILURE), result.await())
        assertEquals(NO_READY_FAILURE, link.errorCode())
    }

    @Test
    fun `server error ends the capture with its code`() = runTest {
        val result = start()
        link.reply("""{"type":"error","code":"unknown_session"}""")

        assertEquals(CaptureOutcome.Failed("unknown_session"), result.await())
    }

    @Test
    fun `a refused client ends with the reason the server closed it with`() = runTest {
        val result = start()
        link.server.trySend(CaptureInbound.Closed(4001, TOO_MANY_CLIENTS_REASON))

        assertEquals(CaptureOutcome.Failed(TOO_MANY_CLIENTS_REASON), result.await())
    }

    @Test
    fun `a close without a word after ready means another client took over`() = runTest {
        val result = start()
        link.reply("""{"type":"ready"}""")
        runCurrent()
        link.server.trySend(CaptureInbound.Closed(1000, ""))

        assertEquals(CaptureOutcome.Failed(TAKEN_OVER_FAILURE), result.await())
    }

    @Test
    fun `a link that ends without a close is reported as a link failure`() = runTest {
        val result = start()
        link.reply("""{"type":"ready"}""")
        runCurrent()

        link.server.close()

        assertEquals(CaptureOutcome.Failed(LINK_FAILURE), result.await())
        assertTrue(link.closed)
    }

    @Test
    fun `a send that fails before the link ends without a close is reported as a link failure`() = runTest {
        val result = start()
        link.reply("""{"type":"ready"}""")
        runCurrent()
        link.sendFailure = IllegalStateException("link closed")
        samples.trySend(chunk(1f))
        runCurrent()

        link.server.close()

        assertEquals(CaptureOutcome.Failed(LINK_FAILURE), result.await())
    }

    @Test
    fun `a send that fails as the server closes keeps the reason of the close`() = runTest {
        val result = start()
        link.reply("""{"type":"ready"}""")
        runCurrent()
        link.sendFailure = IllegalStateException("link closed")
        samples.trySend(chunk(1f))
        runCurrent()
        link.server.trySend(CaptureInbound.Closed(1000, ""))

        assertEquals(CaptureOutcome.Failed(TAKEN_OVER_FAILURE), result.await())
    }

    private companion object {
        const val SERVER_AUDIO_WAIT_MS = 10_000L
    }
}
