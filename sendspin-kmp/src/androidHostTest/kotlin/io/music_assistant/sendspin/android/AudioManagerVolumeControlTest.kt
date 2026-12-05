package io.music_assistant.sendspin.android

import android.content.Context
import android.media.AudioManager
import io.music_assistant.sendspin.api.VolumeLevel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioManagerVolumeControlTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val audio = context.getSystemService(AudioManager::class.java)
    private val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

    private fun index() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)

    private suspend fun AudioManagerVolumeControl.level() = levels().first()

    @Test
    fun theFirstLevelIsTheCurrentStreamVolume() = runTest {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)
        assertEquals(VolumeLevel(100, muted = false), AudioManagerVolumeControl(context).level())
    }

    @Test
    fun aVolumeSetsTheNearestStepAndReportsTheRequestWhileTheStreamStaysOnIt() = runTest {
        val control = AudioManagerVolumeControl(context)
        control.setVolume(50)
        assertEquals(VolumeSteps(0, max).indexOf(50), index())
        assertEquals(VolumeLevel(50, muted = false), control.level())

        // One more percent stays on the same step: the report follows the request, not the step.
        control.setVolume(51)
        assertEquals(VolumeLevel(51, muted = false), control.level())
    }

    @Test
    fun aChangeOnTheDeviceReportsTheVolumeOfItsStep() = runTest {
        val control = AudioManagerVolumeControl(context)
        control.setVolume(51)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)
        assertEquals(VolumeLevel(100, muted = false), control.level())
    }

    @Test
    fun stepsMapBothWaysToTheNearestValue() {
        val steps = VolumeSteps(min = 0, max = 15)
        assertEquals(0, steps.indexOf(0))
        assertEquals(8, steps.indexOf(50))
        assertEquals(15, steps.indexOf(100))
        assertEquals(15, steps.indexOf(130))
        assertEquals(53, steps.volumeOf(8))
        assertEquals(100, steps.volumeOf(15))
        for (index in 0..15) assertEquals(index, steps.indexOf(steps.volumeOf(index)))

        val offset = VolumeSteps(min = 1, max = 25)
        assertEquals(1, offset.indexOf(0))
        assertEquals(0, offset.volumeOf(0))
        assertEquals(100, offset.volumeOf(25))
    }

    @Test
    fun aStreamWithOneStepDoesNotDivideByZero() {
        val steps = VolumeSteps(min = 3, max = 3)
        assertEquals(3, steps.indexOf(70))
        assertEquals(0, steps.volumeOf(3))
    }
}
