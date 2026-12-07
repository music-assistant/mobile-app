package io.music_assistant.sendspin.android

import android.content.Context
import android.media.AudioManager
import android.os.Looper
import io.music_assistant.sendspin.api.SinkEvent
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioTrackSinkFocusTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val audioManager = shadowOf(context.getSystemService(AudioManager::class.java))
    private val sink = AudioTrackSink(context, ElapsedRealtimeClock)
    private val format = SinkFormat(sampleRate = 48_000, channels = 2, bitDepth = 16)

    /** The sink does its focus work on the main looper. */
    private fun idle(millis: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))

    private fun open() = sink.open(format).also { idle() }

    private fun SinkHandle.closeNow() = close().also { idle() }

    private fun lastRequest() = assertNotNull(audioManager.lastAudioFocusRequest, "no focus request")

    private fun focusChange(change: Int) = lastRequest().listener.onAudioFocusChange(change)

    private fun TestScope.eventsOf(handle: SinkHandle): List<SinkEvent> = mutableListOf<SinkEvent>().also { events ->
        CoroutineScope(Job(backgroundScope.coroutineContext.job) + UnconfinedTestDispatcher(testScheduler))
            .launch { handle.events.collect { events += it } }
    }

    @Test
    fun aRebuildKeepsTheFocusClient() {
        open().closeNow()
        val first = lastRequest().audioFocusRequest
        val second = open()
        idle(GRACE_MS * 2)

        assertSame(first, lastRequest().audioFocusRequest, "a rebuild must ask as the same focus client")
        assertNull(audioManager.lastAbandonedAudioFocusRequest, "a rebuild must not give the focus back")
        second.close()
    }

    @Test
    fun aCloseAndAnOpenQueuedTogetherKeepTheFocus() {
        val old = open()
        old.close()
        val new = sink.open(format)
        idle(GRACE_MS * 2)

        assertNull(audioManager.lastAbandonedAudioFocusRequest, "the queued close gave the focus back")
        new.closeNow()
    }

    @Test
    fun aClosedSinkGivesTheFocusBackAfterTheGracePeriod() {
        open().closeNow()

        idle(GRACE_MS - 1)
        assertNull(audioManager.lastAbandonedAudioFocusRequest, "the focus went back before the grace period")
        idle(1)
        assertSame(lastRequest().audioFocusRequest, audioManager.lastAbandonedAudioFocusRequest)
    }

    @Test
    fun aLateCloseOfAnOldTrackKeepsTheFocusOfTheNewTrack() {
        val old = open()
        val new = open()

        old.closeNow()
        idle(GRACE_MS * 2)
        assertNull(audioManager.lastAbandonedAudioFocusRequest, "the old track gave back the focus of the new track")

        new.closeNow()
        idle(GRACE_MS)
        assertNotNull(audioManager.lastAbandonedAudioFocusRequest, "the last track must give the focus back")
    }

    @Test
    fun focusChangesGoToTheCurrentTrackOnly() = runTest {
        val old = open()
        val oldEvents = eventsOf(old)
        old.closeNow()
        val new = open()
        val newEvents = eventsOf(new)

        focusChange(AudioManager.AUDIOFOCUS_LOSS)

        assertEquals(emptyList(), oldEvents)
        assertEquals(listOf(SinkEvent.FocusLost), newEvents)
        new.close()
    }

    @Test
    fun aTransientLossAndItsRegainReachTheSameTrack() = runTest {
        val handle = open()
        val events = eventsOf(handle)

        focusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        focusChange(AudioManager.AUDIOFOCUS_GAIN)

        assertEquals(listOf(SinkEvent.FocusLost, SinkEvent.FocusRegained), events)
        handle.close()
    }

    @Test
    fun aFocusChangeWithNoOpenTrackIsIgnored() {
        open().closeNow()

        focusChange(AudioManager.AUDIOFOCUS_LOSS)
    }

    private companion object {
        const val GRACE_MS = 1_000L
    }
}
