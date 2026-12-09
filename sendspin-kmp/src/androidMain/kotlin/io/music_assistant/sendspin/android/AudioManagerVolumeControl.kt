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
 * server that steps by 1 is not stuck between two device steps.
 *
 * Android mutes the stream on its lowest step, and any higher step unmutes it. The public SDK
 * cannot tell that mute from a real one, so only a mute from the server reports `muted=true`.
 * The lowest step, and a mute made on the device, report a volume of 0, and a later volume
 * applies at once. A volume set during a server mute waits for the unmute, because the spec keeps
 * the mute through a volume change. The server mute ends when the stream is unmuted outside the
 * server, for example with a volume key. A device with a fixed volume
 * ([AudioManager.isVolumeFixed]) ignores both commands.
 */
public class AudioManagerVolumeControl internal constructor(
    context: Context,
    private val stream: MediaStream,
) : VolumeControl {
    public constructor(context: Context) : this(
        context,
        AudioManagerStream(context.applicationContext.getSystemService(AudioManager::class.java)),
    )

    private val logger = Logger.withTag("Sendspin.Volume")
    private val appContext = context.applicationContext
    private val steps: VolumeSteps
        get() = VolumeSteps(stream.minIndex, stream.maxIndex)

    /** The last volume the server set, until the stream leaves its step. */
    @Volatile
    private var requested: Int? = null

    /** The server muted the stream, and the stream has stayed muted since. */
    @Volatile
    private var serverMuted = false

    /** The volume that a muted stream reports: Android reports step 0 for it. */
    @Volatile
    private var lastVolume: Int = if (stream.isMuted) 0 else steps.volumeOf(stream.index)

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
        if (stream.isVolumeFixed) {
            logger.i { "Ignoring a volume command: the device volume is fixed" }
            return
        }
        requested = volume
        // A step above the lowest one also clears a mute that the server did not set.
        if (!isMuted()) stream.setIndex(steps.indexOf(volume))
        commands.update { it + 1 }
    }

    override fun setMuted(muted: Boolean) {
        if (stream.isVolumeFixed) {
            logger.i { "Ignoring a mute command: the device volume is fixed" }
            return
        }
        if (muted) {
            stream.mute()
            // Set after the mute, so a level read in between does not see an unmuted stream and clear it.
            serverMuted = true
        } else {
            serverMuted = false
            stream.unmute()
            requested?.let { stream.setIndex(steps.indexOf(it)) }
        }
        commands.update { it + 1 }
    }

    /** The server mute, while the stream stays muted. */
    private fun isMuted(): Boolean {
        // Unmuted outside the server, for example with a volume key.
        if (!stream.isMuted) serverMuted = false
        return serverMuted
    }

    private fun current(): VolumeLevel {
        if (isMuted()) return VolumeLevel(requested ?: lastVolume, muted = true)
        val steps = steps
        val index = stream.index
        val volume = requested?.takeIf { steps.indexOf(it) == index } ?: run {
            requested = null
            steps.volumeOf(index)
        }
        lastVolume = volume
        return VolumeLevel(volume, muted = false)
    }

    private companion object {
        // Not in the public SDK, but sent by every Android version that the module supports.
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        const val STREAM_MUTE_CHANGED_ACTION = "android.media.STREAM_MUTE_CHANGED_ACTION"
    }
}

/** The calls that [AudioManagerVolumeControl] makes on the media stream, so a test can model them. */
internal interface MediaStream {
    val isVolumeFixed: Boolean
    val minIndex: Int
    val maxIndex: Int

    /** The current step. Android reports 0 for a muted stream. */
    val index: Int
    val isMuted: Boolean

    /** Without the system volume panel. */
    fun setIndex(index: Int)
    fun mute()
    fun unmute()
}

internal class AudioManagerStream(private val audio: AudioManager) : MediaStream {
    override val isVolumeFixed: Boolean get() = audio.isVolumeFixed
    override val minIndex: Int get() = audio.getStreamMinVolume(STREAM)
    override val maxIndex: Int get() = audio.getStreamMaxVolume(STREAM)
    override val index: Int get() = audio.getStreamVolume(STREAM)
    override val isMuted: Boolean get() = audio.isStreamMute(STREAM)

    override fun setIndex(index: Int) = audio.setStreamVolume(STREAM, index, 0)
    override fun mute() = audio.adjustStreamVolume(STREAM, AudioManager.ADJUST_MUTE, 0)
    override fun unmute() = audio.adjustStreamVolume(STREAM, AudioManager.ADJUST_UNMUTE, 0)

    private companion object {
        const val STREAM = AudioManager.STREAM_MUSIC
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
