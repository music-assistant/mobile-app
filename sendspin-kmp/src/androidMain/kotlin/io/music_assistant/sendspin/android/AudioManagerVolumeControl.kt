package io.music_assistant.sendspin.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import co.touchlab.kermit.Logger
import io.music_assistant.sendspin.api.VolumeControl
import io.music_assistant.sendspin.api.VolumeLevel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * [VolumeControl] over the media stream of the device (`STREAM_MUSIC`). The server sets the
 * same volume that the hardware keys change, and the player reports a change made with the keys.
 * The changes show no system volume panel.
 *
 * The stream has fewer steps than the 0 to 100 range, so a level maps to the nearest step. The
 * reported level is the requested one while the stream is on the step of that request, so a
 * server that steps by 1 is not stuck between two device steps. A volume set while the stream is
 * muted waits for the unmute, because the spec keeps the mute through a volume change. A device
 * with a fixed volume ([AudioManager.isVolumeFixed]) ignores both commands.
 */
public class AudioManagerVolumeControl(context: Context) : VolumeControl {
    private val logger = Logger.withTag("Sendspin.Volume")
    private val appContext = context.applicationContext
    private val audio = appContext.getSystemService(AudioManager::class.java)
    private val steps: VolumeSteps
        get() = VolumeSteps(audio.getStreamMinVolume(STREAM), audio.getStreamMaxVolume(STREAM))

    /** The last volume the server set, until the stream leaves its step. */
    @Volatile
    private var requested: Int? = null

    /** The volume that a muted stream reports: Android reports 0 for it. */
    @Volatile
    private var lastVolume: Int = steps.volumeOf(audio.getStreamVolume(STREAM))

    /** A command whose level change may send no broadcast, for example a request on the same step. */
    private val commands = MutableStateFlow(0)

    override fun levels(): Flow<VolumeLevel> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(Unit)
            }
        }
        val filter = IntentFilter(VOLUME_CHANGED_ACTION).apply { addAction(STREAM_MUTE_CHANGED_ACTION) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            appContext.registerReceiver(receiver, filter)
        }
        // A StateFlow emits at once, so the collection starts with the current level.
        launch { commands.collect { send(Unit) } }
        awaitClose { appContext.unregisterReceiver(receiver) }
    }.conflate().map { current() }.distinctUntilChanged()

    override fun setVolume(volume: Int) {
        if (audio.isVolumeFixed) {
            logger.i { "Ignoring a volume command: the device volume is fixed" }
            return
        }
        requested = volume
        if (!audio.isStreamMute(STREAM)) audio.setStreamVolume(STREAM, steps.indexOf(volume), 0)
        commands.update { it + 1 }
    }

    override fun setMuted(muted: Boolean) {
        if (audio.isVolumeFixed) {
            logger.i { "Ignoring a mute command: the device volume is fixed" }
            return
        }
        if (muted) {
            audio.adjustStreamVolume(STREAM, AudioManager.ADJUST_MUTE, 0)
        } else {
            audio.adjustStreamVolume(STREAM, AudioManager.ADJUST_UNMUTE, 0)
            requested?.let { audio.setStreamVolume(STREAM, steps.indexOf(it), 0) }
        }
        commands.update { it + 1 }
    }

    private fun current(): VolumeLevel {
        val muted = audio.isStreamMute(STREAM)
        if (muted) return VolumeLevel(requested ?: lastVolume, muted = true)
        val steps = steps
        val index = audio.getStreamVolume(STREAM)
        val volume = requested?.takeIf { steps.indexOf(it) == index } ?: run {
            requested = null
            steps.volumeOf(index)
        }
        lastVolume = volume
        return VolumeLevel(volume, muted = false)
    }

    private companion object {
        const val STREAM = AudioManager.STREAM_MUSIC

        // Not in the public SDK, but sent by every Android version that the module supports.
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        const val STREAM_MUTE_CHANGED_ACTION = "android.media.STREAM_MUTE_CHANGED_ACTION"
    }
}

/** A linear map between the 0 to 100 range and the stream steps from [min] to [max], each to the nearest. */
internal class VolumeSteps(private val min: Int, max: Int) {
    private val span = (max - min).coerceAtLeast(0)

    fun indexOf(volume: Int): Int = min + (volume.coerceIn(0, MAX_VOLUME) * span + MAX_VOLUME / 2) / MAX_VOLUME

    /** A stream without steps has nothing to set, so it reports 0. */
    fun volumeOf(index: Int): Int =
        if (span == 0) 0 else ((index - min).coerceIn(0, span) * MAX_VOLUME + span / 2) / span

    private companion object {
        const val MAX_VOLUME = 100
    }
}
