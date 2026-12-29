package io.music_assistant.client.data.roomcorrection

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.AudioRouting
import android.media.AudioTimestamp
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import co.touchlab.kermit.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.util.concurrent.atomic.AtomicBoolean

/** [MeasurementMicrophone] over [AudioRecord] in float PCM, unprocessed where the device can, with its effects off. */
internal class AudioRecordMeasurementMicrophone(context: Context) : MeasurementMicrophone {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val log = Logger.withTag("RoomCorrection")

    override val platform = "android"

    override val model = "${Build.MANUFACTURER} ${Build.MODEL}"

    // Callers ask for RECORD_AUDIO first. Without it the recorder does not initialize, and that throws.
    @SuppressLint("MissingPermission")
    override fun record(external: Boolean): Flow<MeasurementCapture> = flow {
        val unprocessed = audioManager.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED).toBoolean()
        val record = AudioRecord(
            if (unprocessed) MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MEASUREMENT_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_FLOAT,
            maxOf(
                AudioRecord.getMinBufferSize(
                    MEASUREMENT_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_FLOAT,
                ),
                BUFFER_BYTES,
            ),
        )
        val effects = mutableListOf<AudioEffect>()
        val silenced = AtomicBoolean(false)
        val silenceWatch = watchSilence(record, silenced)
        val rerouted = AtomicBoolean(false)
        var routeWatch: AudioRouting.OnRoutingChangedListener? = null
        var deviceWatch: AudioDeviceCallback? = null
        try {
            check(record.state == AudioRecord.STATE_INITIALIZED) { "Microphone did not initialize" }
            val connected = connectedMicrophone().takeIf { external }
            (connected ?: builtInMicrophone())?.let(record::setPreferredDevice)
            record.startRecording()
            check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone did not start" }
            log.i { "Recording from the ${if (unprocessed) "unprocessed" else "voice recognition"} source" }
            // Platform pre-processing attaches when the input starts, so the effects are checked after it.
            disableEffects(record.audioSessionId, effects)
            val routed = record.routedDevice
            routeWatch = watchRoute(record, routed?.id, rerouted)
            // A microphone plugged in later is one the recording should move to.
            if (external && connected == null) deviceWatch = watchConnected(rerouted)
            emit(MeasurementCapture.Started(routed?.toCaptureInput()))
            var inputKnown = routed != null
            val stamp = AudioTimestamp()
            var framesRead = 0L
            while (currentCoroutineContext().isActive) {
                val chunk = FloatArray(CHUNK_SAMPLES)
                var filled = 0
                while (filled < CHUNK_SAMPLES) {
                    val read = record.read(chunk, filled, CHUNK_SAMPLES - filled, AudioRecord.READ_BLOCKING)
                    check(read > 0) { "Microphone read failed: $read" }
                    filled += read
                }
                // A silenced recorder keeps reading, and what it reads is zeros.
                if (silenced.get()) throw MicrophoneFailure(MIC_INTERRUPTED_FAILURE)
                if (rerouted.get()) throw MicrophoneFailure(MIC_ROUTE_CHANGED_FAILURE)
                // The system can need a moment after the start to tell the input.
                if (!inputKnown) {
                    record.routedDevice?.let {
                        inputKnown = true
                        emit(MeasurementCapture.InputKnown(it.toCaptureInput()))
                    }
                }
                emit(MeasurementCapture.Samples(chunk, captureTime(record, stamp, framesRead)))
                framesRead += CHUNK_SAMPLES
            }
        } finally {
            silenceWatch?.let(record::unregisterAudioRecordingCallback)
            routeWatch?.let(record::removeOnRoutingChangedListener)
            deviceWatch?.let(audioManager::unregisterAudioDeviceCallback)
            effects.forEach { it.release() }
            runCatching { record.stop() }
            record.release()
        }
    }.flowOn(Dispatchers.IO)

    /** The time frame [frame] of the stream was recorded at, from the recorder's latest timestamp. */
    private fun captureTime(record: AudioRecord, stamp: AudioTimestamp, frame: Long): Double {
        if (record.getTimestamp(stamp, AudioTimestamp.TIMEBASE_MONOTONIC) != AudioRecord.SUCCESS) return Double.NaN
        return stamp.nanoTime / NANOS_PER_SECOND + (frame - stamp.framePosition).toDouble() / MEASUREMENT_SAMPLE_RATE
    }

    /** Sets [silenced] once the system hands this recorder silence, as during a call or in the background. */
    private fun watchSilence(record: AudioRecord, silenced: AtomicBoolean): AudioManager.AudioRecordingCallback? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val sessionId = record.audioSessionId
        val callback = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
                if (configs.any { it.clientAudioSessionId == sessionId && it.isClientSilenced }) silenced.set(true)
            }
        }
        record.registerAudioRecordingCallback(Runnable::run, callback)
        return callback
    }

    /** Sets [rerouted] once the recorder reports an input other than its first one, which is [deviceId] when known. */
    private fun watchRoute(
        record: AudioRecord,
        deviceId: Int?,
        rerouted: AtomicBoolean,
    ): AudioRouting.OnRoutingChangedListener {
        var started = deviceId
        val listener = AudioRouting.OnRoutingChangedListener { routing ->
            val id = routing.routedDevice?.id ?: return@OnRoutingChangedListener
            when (started) {
                null -> started = id
                id -> Unit
                else -> rerouted.set(true)
            }
        }
        record.addOnRoutingChangedListener(listener, null)
        return listener
    }

    private fun builtInMicrophone(): AudioDeviceInfo? =
        audioManager.getDevices(
            AudioManager.GET_DEVICES_INPUTS,
        ).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }

    /** Sets [rerouted] once a microphone is connected to the phone. */
    private fun watchConnected(rerouted: AtomicBoolean): AudioDeviceCallback {
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                if (addedDevices.any { it.isSource && it.type in CONNECTED_MICROPHONES }) rerouted.set(true)
            }
        }
        audioManager.registerAudioDeviceCallback(callback, null)
        return callback
    }

    private fun connectedMicrophone(): AudioDeviceInfo? =
        audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type in CONNECTED_MICROPHONES }

    /** Turns off each effect the session carries, and keeps them in [keep] until the recording ends. */
    private fun disableEffects(sessionId: Int, keep: MutableList<AudioEffect>) {
        val effects = listOf(
            Triple("AcousticEchoCanceler", AcousticEchoCanceler.isAvailable(), AcousticEchoCanceler::create),
            Triple("NoiseSuppressor", NoiseSuppressor.isAvailable(), NoiseSuppressor::create),
            Triple("AutomaticGainControl", AutomaticGainControl.isAvailable(), AutomaticGainControl::create),
        )
        effects.forEach { (name, available, create) ->
            val effect = if (available) runCatching { create(sessionId) }.getOrNull() else null
            effect?.let(keep::add)
            val enabledBefore = effect?.enabled
            effect?.takeIf { it.enabled }?.setEnabled(false)
            log.i { "$name available: $available, enabled before: $enabledBefore, after: ${effect?.enabled}" }
        }
    }

    private companion object {
        const val CHUNK_SAMPLES = MEASUREMENT_SAMPLE_RATE / 50 // 20 ms
        const val BUFFER_BYTES = MEASUREMENT_SAMPLE_RATE * Float.SIZE_BYTES / 2 // 500 ms
        const val NANOS_PER_SECOND = 1e9
        val CONNECTED_MICROPHONES = setOf(
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
        )
    }
}

private fun AudioDeviceInfo.toCaptureInput() =
    CaptureInput(productName.toString(), builtIn = type == AudioDeviceInfo.TYPE_BUILTIN_MIC)
