package io.music_assistant.sendspin.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRouting
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import co.touchlab.kermit.Logger
import io.music_assistant.sendspin.api.AudioSink
import io.music_assistant.sendspin.api.MonotonicClock
import io.music_assistant.sendspin.api.MonotonicFrameCounter
import io.music_assistant.sendspin.api.SinkEvent
import io.music_assistant.sendspin.api.SinkFormat
import io.music_assistant.sendspin.api.SinkHandle
import io.music_assistant.sendspin.api.SinkPosition
import io.music_assistant.sendspin.api.SteppedHeadTracker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * [AudioSink] over [AudioTrack]. Every [open] builds a fresh track: audio
 * routing goes stale silently while paused (Bluetooth, Android Auto), and a
 * rebuild makes that bug class impossible by construction.
 *
 * Interruptions are reported, not handled: focus loss, an incoming call, or
 * unplugged headphones kill the handle (every later [SinkHandle.write] returns
 * -1) and emit [SinkEvent.FocusLost]; the player ends the stream, the app
 * pauses the server, and the next stream opens a new track. Ducking is the
 * track's own gain.
 *
 * The sink, not the track, owns the audio focus: one request, so one focus client for every
 * track. A rebuild asks again as the client that already holds the focus, which leaves the focus
 * stack as it is. A release between two tracks makes Android Auto take the car focus back, and
 * the new track then loses it (#1448). So a closed track gives the focus back after
 * [FOCUS_RELEASE_GRACE_MS], and only if no track opened in that time. All focus work runs on the
 * main thread, in the order of the open and close calls, so it needs no lock.
 *
 * Position feedback is the playback head only. [AudioTrack.getTimestamp] sits
 * behind the head by the output latency and is unavailable or stale for the
 * first few hundred ms of a fresh track, so mixing the two sources moves the
 * scheduler's queue estimate by that latency on every switch. Do not add it
 * back as a fallback. The head moves in mixer-period steps, so
 * [SteppedHeadTracker] stamps each reading with the time the head last moved.
 */
public class AudioTrackSink(
    context: Context,
    private val clock: MonotonicClock,
) : AudioSink {
    private val logger = Logger.withTag("Sendspin.AudioTrackSink")
    private val context = context.applicationContext
    private val audioManager = this.context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Main thread only: the track that gets the focus changes; null between a close and the next open. */
    private var current: Handle? = null

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(MEDIA_ATTRIBUTES)
        .setOnAudioFocusChangeListener({ change -> current?.onFocusChange(change) }, mainHandler)
        .build()
    private val abandonFocus = Runnable { audioManager.abandonAudioFocusRequest(focusRequest) }

    override fun open(format: SinkFormat): SinkHandle {
        require(format.isPcm) { "AudioTrackSink plays PCM only, got ${format.codec}" }
        val channelMask = when (format.channels) {
            1 -> AudioFormat.CHANNEL_OUT_MONO
            2 -> AudioFormat.CHANNEL_OUT_STEREO
            else -> throw IllegalArgumentException("unsupported channel count ${format.channels}")
        }
        val encoding = when {
            format.bitDepth == 16 -> AudioFormat.ENCODING_PCM_16BIT
            format.bitDepth == 24 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> AudioFormat.ENCODING_PCM_24BIT_PACKED
            else -> throw IllegalArgumentException(
                "unsupported bit depth ${format.bitDepth} on API ${Build.VERSION.SDK_INT}",
            )
        }
        val minBuffer = AudioTrack.getMinBufferSize(format.sampleRate, channelMask, encoding)
        check(minBuffer > 0) { "audio configuration not supported by the device ($minBuffer)" }

        val track = AudioTrack.Builder()
            .setAudioAttributes(MEDIA_ATTRIBUTES)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(format.sampleRate)
                    .setChannelMask(channelMask)
                    .setEncoding(encoding)
                    .build(),
            )
            // 4x minimum absorbs scheduling jitter while keeping the steady-state fill low.
            .setBufferSizeInBytes(minBuffer * BUFFER_MULTIPLIER)
            .setTransferMode(AudioTrack.MODE_STREAM)
            // Not LOW_LATENCY: aptX Adaptive "Auto-adjust" switches codec profile on every foreground
            // change of a low-latency track, which pauses playback (#1141). The extra mixer delay is
            // unmeasured (latencyMicros = null), a constant offset that matters only for grouping.
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_NONE)
            .build()
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            error("AudioTrack failed to initialize")
        }
        // The default start threshold is the whole buffer: hundreds of ms of pure latency.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { track.setStartThresholdInFrames(1) }
        }
        track.play()
        logger.i {
            "AudioTrack opened: ${format.sampleRate}Hz ${format.channels}ch ${format.bitDepth}bit, " +
                "buffer ${minBuffer * BUFFER_MULTIPLIER}, performanceMode=${track.performanceMode}"
        }
        return Handle(track, format)
    }

    private inner class Handle(private val track: AudioTrack, private val format: SinkFormat) : SinkHandle {
        private val sinkEvents = MutableSharedFlow<SinkEvent>(extraBufferCapacity = 8)

        /** The head position wraps at 32 bits. */
        private val frames = MonotonicFrameCounter()
        private val head = SteppedHeadTracker(format.sampleRate)
        private val interruption = SinkInterruption()

        /** Audio thread only: frames the track accepted since the last flush. */
        private var framesWritten = 0L

        /** The gain that the audio focus asks for. The lock keeps a [resume] from undoing a [silence]. */
        private var gain = 1f
        private val gainLock = Any()

        override val events: Flow<SinkEvent> = sinkEvents
        override val latencyMicros: Long? = null

        fun onFocusChange(change: Int) {
            logger.i { "Audio focus change: $change" }
            when (change) {
                AudioManager.AUDIOFOCUS_GAIN -> {
                    setGain(1f)
                    if (interruption.focusGained()) sinkEvents.tryEmit(SinkEvent.FocusRegained)
                }

                AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    interruption.focusLost(transient = change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
                    silence()
                }

                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> setGain(DUCK_GAIN)
            }
        }

        // Headphones unplugged or Bluetooth gone: the output is no longer what the user hears.
        private val noisyReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != AudioManager.ACTION_AUDIO_BECOMING_NOISY) return
                interruption.outputGone()
                silence()
            }
        }

        // Some Bluetooth and Android Auto routings deliver no focus loss on a call, so the end of
        // call mode can be the only sign that the call is over.
        private val modeListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AudioManager.OnModeChangedListener { mode ->
                logger.i { "Audio mode change: $mode" }
                when (mode) {
                    AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION -> {
                        interruption.callStarted()
                        silence()
                    }

                    AudioManager.MODE_NORMAL -> if (interruption.callEnded()) {
                        sinkEvents.tryEmit(SinkEvent.FocusRegained)
                    }
                }
            }
        } else {
            null
        }

        // Fires once with the initial device, then on every reroute, including a track the system rebuilds.
        private val routingListener = AudioRouting.OnRoutingChangedListener { router ->
            val device = router.routedDevice
            logger.i { "AudioTrack routed to ${device?.productName} type=${device?.type} id=${device?.id}" }
            sinkEvents.tryEmit(SinkEvent.RouteChanged)
        }

        init {
            track.addOnRoutingChangedListener(routingListener, null)
            mainHandler.post { acquireFocus(this@Handle) }
            context.registerReceiver(noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                modeListener?.let { runCatching { audioManager.addOnModeChangedListener(context.mainExecutor, it) } }
            }
        }

        // Mute, never pause, from this thread: a write blocked on a paused track never returns,
        // and the audio thread must stay free to end the stream and apply the app's hold.
        private fun silence() {
            setGain(0f)
            sinkEvents.tryEmit(SinkEvent.FocusLost)
        }

        private fun setGain(value: Float) = synchronized(gainLock) {
            gain = value
            runCatching { track.setVolume(value) }
            Unit
        }

        /**
         * A flush right after a pause cuts the wave where it is, which clicks. The mixer ramps a volume
         * change over its next period, so let it reach zero first. [resume] restores the gain.
         */
        private fun fadeOut() {
            val audible = track.playState == AudioTrack.PLAYSTATE_PLAYING &&
                synchronized(gainLock) { gain > 0f } &&
                framesWritten > frames.extend(track.playbackHeadPosition.toLong())
            if (!audible) return
            track.setVolume(0f)
            SystemClock.sleep(FADE_OUT_MS)
        }

        override fun write(pcm: ByteArray, offset: Int, length: Int): Int {
            val written = try {
                track.write(pcm, offset, length)
            } catch (e: IllegalStateException) {
                logger.w(e) { "AudioTrack write on a released track" }
                return -1
            }
            return when {
                written < 0 -> {
                    logger.w { "AudioTrack write error $written" }
                    -1
                }

                // A stopped or paused track accepts nothing; the contract has no zero.
                written == 0 -> -1
                else -> {
                    framesWritten += written / format.bytesPerFrame
                    written
                }
            }
        }

        override fun pause() {
            runCatching {
                fadeOut()
                track.pause()
            }
        }

        override fun resume() {
            synchronized(gainLock) { runCatching { track.setVolume(gain) } }
            runCatching { track.play() }
        }

        override fun flush() {
            runCatching { track.flush() }
            framesWritten = 0L
            frames.reset()
            head.reset()
        }

        override fun position(): SinkPosition =
            head.position(frames.extend(track.playbackHeadPosition.toLong()), clock.nowMicros())

        override fun underrunCount(): Int = runCatching { track.underrunCount }.getOrDefault(0)

        override fun close() {
            track.removeOnRoutingChangedListener(routingListener)
            runCatching { context.unregisterReceiver(noisyReceiver) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                modeListener?.let { runCatching { audioManager.removeOnModeChangedListener(it) } }
            }
            runCatching {
                fadeOut()
                track.pause()
                track.flush()
                track.stop()
            }
            track.release()
            mainHandler.post { releaseFocus(this@Handle) }
            logger.i { "AudioTrack closed (${format.sampleRate}Hz)" }
        }
    }

    /** Main thread: [handle] gets the focus changes, and a pending release of the focus is cancelled. */
    private fun acquireFocus(handle: Handle) {
        mainHandler.removeCallbacks(abandonFocus)
        current = handle
        val granted = audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (!granted) logger.w { "Audio focus not granted; playing anyway" }
    }

    /** Main thread: gives the focus back after the grace period, unless a newer track holds it. */
    private fun releaseFocus(handle: Handle) {
        if (current !== handle) return
        current = null
        mainHandler.postDelayed(abandonFocus, FOCUS_RELEASE_GRACE_MS)
    }

    private companion object {
        const val BUFFER_MULTIPLIER = 4
        const val FOCUS_RELEASE_GRACE_MS = 1_000L
        const val DUCK_GAIN = 0.2f

        /** Covers the mixer period in progress and the ramp, also on a deep-buffer output. */
        const val FADE_OUT_MS = 50L
        val MEDIA_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }
}
