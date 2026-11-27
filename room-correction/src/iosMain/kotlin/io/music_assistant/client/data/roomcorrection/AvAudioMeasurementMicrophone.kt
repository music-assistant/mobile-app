package io.music_assistant.client.data.roomcorrection

import co.touchlab.kermit.Logger
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import platform.AVFAudio.AVAudioConverter
import platform.AVFAudio.AVAudioConverterInputStatus_HaveData
import platform.AVFAudio.AVAudioConverterInputStatus_NoDataNow
import platform.AVFAudio.AVAudioConverterOutputStatus_Error
import platform.AVFAudio.AVAudioConverterOutputStatus_HaveData
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioEngineConfigurationChangeNotification
import platform.AVFAudio.AVAudioFormat
import platform.AVFAudio.AVAudioPCMBuffer
import platform.AVFAudio.AVAudioPCMFormatFloat32
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryOptionAllowBluetoothA2DP
import platform.AVFAudio.AVAudioSessionCategoryOptionDefaultToSpeaker
import platform.AVFAudio.AVAudioSessionCategoryOptionMixWithOthers
import platform.AVFAudio.AVAudioSessionCategoryPlayAndRecord
import platform.AVFAudio.AVAudioSessionDataSourceDescription
import platform.AVFAudio.AVAudioSessionInterruptionNotification
import platform.AVFAudio.AVAudioSessionInterruptionTypeBegan
import platform.AVFAudio.AVAudioSessionInterruptionTypeKey
import platform.AVFAudio.AVAudioSessionMediaServicesWereResetNotification
import platform.AVFAudio.AVAudioSessionModeMeasurement
import platform.AVFAudio.AVAudioSessionOrientationBottom
import platform.AVFAudio.AVAudioSessionPolarPatternOmnidirectional
import platform.AVFAudio.AVAudioSessionPortBuiltInMic
import platform.AVFAudio.AVAudioSessionPortDescription
import platform.AVFAudio.AVAudioSessionRecordPermissionGranted
import platform.AVFAudio.AVAudioSessionRouteChangeNotification
import platform.AVFAudio.AVAudioSessionRouteChangeReasonKey
import platform.AVFAudio.AVAudioTime
import platform.AVFAudio.availableInputs
import platform.AVFAudio.currentRoute
import platform.AVFAudio.preferredSampleRate
import platform.AVFAudio.setActive
import platform.AVFAudio.setPreferredSampleRate
import platform.Foundation.NSError
import platform.Foundation.NSNotification
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.UIKit.UIDevice
import platform.posix.uname
import platform.posix.utsname

/** [MeasurementMicrophone] over an [AVAudioEngine] tap on the built-in bottom microphone or a connected one, in measurement mode. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class AvAudioMeasurementMicrophone : MeasurementMicrophone {
    private val log = Logger.withTag("RoomCorrection")

    override val platform = "ios"

    override val model = "Apple ${hardwareModel()}"

    override fun record(external: Boolean): Flow<MeasurementCapture> = callbackFlow {
        val session = AVAudioSession.sharedInstance()
        // Without the grant the input node has no format, and the tap would raise an ObjC exception.
        check(session.recordPermission == AVAudioSessionRecordPermissionGranted) { "No microphone permission" }
        val undo = mutableListOf(saveSession(session))
        var engine: AVAudioEngine? = null
        val center = NSNotificationCenter.defaultCenter
        val observers = mutableListOf<Any>()
        fun fail(code: String) {
            close(MicrophoneFailure(code))
        }
        fun stop() {
            observers.forEach(center::removeObserver)
            engine?.inputNode?.removeTapOnBus(0u)
            engine?.stop()
            undo.asReversed().forEach { it() }
        }
        try {
            attempt {
                session.setCategory(AVAudioSessionCategoryPlayAndRecord, AVAudioSessionModeMeasurement, OPTIONS, it)
            }
            // iOS mutes haptics and system sounds while recording unless this is set.
            prefer("system sounds") { session.setAllowHapticsAndSystemSoundsDuringRecording(true, it) }
            // Preferences the hardware turns down are not fatal: the route check below shows what the recording got.
            prefer("sample rate") { session.setPreferredSampleRate(MEASUREMENT_SAMPLE_RATE.toDouble(), it) }
            val inputs = session.availableInputs.orEmpty().filterIsInstance<AVAudioSessionPortDescription>()
            val builtIn = inputs.firstOrNull { it.portType == AVAudioSessionPortBuiltInMic }
            val connected = inputs.firstOrNull { it.portType != AVAudioSessionPortBuiltInMic }.takeIf { external }
            if (!external) checkNotNull(builtIn) { "No built-in microphone" }
            // Without a connected microphone yet, nothing is preferred, so one plugged in later can take the route.
            (if (external) connected else builtIn)?.let { preferred ->
                prefer("input") { session.setPreferredInput(preferred, it) }
            }
            builtIn?.takeIf { connected == null }?.let { undo += preferBottom(it) }
            attempt { session.setActive(true, it) }
            if (!external && !session.onBuiltInMic()) throw MicrophoneFailure(MIC_ROUTE_CHANGED_FAILURE)
            val routed = session.inputPorts().map { it.UID }
            // Made once the session is active, so the input node takes the format of the active route.
            val running = AVAudioEngine().also { engine = it }
            val input = running.inputNode
            val format = input.outputFormatForBus(0u)
            log.i { "Microphone format ${format.sampleRate} Hz, ${format.channelCount} channels" }
            check(format.sampleRate > 0 && format.channelCount > 0u) { "Microphone has no input format" }
            log.i { "Voice processing: ${input.isVoiceProcessingEnabled()}" }
            val target = AVAudioFormat(AVAudioPCMFormatFloat32, MEASUREMENT_SAMPLE_RATE.toDouble(), 1u, false)
            val converter = AVAudioConverter(format, target)
            val converted = AVAudioPCMBuffer(target, CHUNK_SAMPLES.toUInt())
            val chunk = FloatArray(CHUNK_SAMPLES)
            var filled = 0
            var chunkTime = Double.NaN
            input.installTapOnBus(0u, CHUNK_SAMPLES.toUInt(), format) { buffer, time ->
                buffer ?: return@installTapOnBus
                val bufferTime = time?.takeIf { it.isHostTimeValid() }?.let { AVAudioTime.secondsForHostTime(it.hostTime) }
                    ?: Double.NaN
                var done = 0
                var given = false
                // Hands the converter this buffer once, then drains what it made from it.
                do {
                    val status = memScoped {
                        val error = alloc<ObjCObjectVar<NSError?>>()
                        converter.convertToBuffer(converted, error.ptr) { _, inputStatus ->
                            inputStatus?.pointed?.value = if (given) {
                                AVAudioConverterInputStatus_NoDataNow
                            } else {
                                AVAudioConverterInputStatus_HaveData
                            }
                            buffer.takeUnless { given }.also { given = true }
                        }.also {
                            if (it == AVAudioConverterOutputStatus_Error) {
                                val reason = error.value?.localizedDescription ?: "Microphone conversion failed"
                                close(IllegalStateException(reason))
                            }
                        }
                    }
                    if (status == AVAudioConverterOutputStatus_Error) return@installTapOnBus
                    val samples = converted.floatChannelData?.get(0) ?: return@installTapOnBus
                    for (i in 0 until converted.frameLength.toInt()) {
                        if (filled == 0) chunkTime = bufferTime + (done + i).toDouble() / MEASUREMENT_SAMPLE_RATE
                        chunk[filled++] = samples[i]
                        if (filled == CHUNK_SAMPLES) {
                            trySend(MeasurementCapture.Samples(chunk.copyOf(), chunkTime))
                            filled = 0
                        }
                    }
                    done += converted.frameLength.toInt()
                } while (status == AVAudioConverterOutputStatus_HaveData && converted.frameLength > 0u)
            }
            observers += center.addObserverForName(AVAudioSessionInterruptionNotification, session, null) { note ->
                log.w { "Microphone interrupted: ${note?.userInfo}" }
                if (note.number(AVAudioSessionInterruptionTypeKey) == AVAudioSessionInterruptionTypeBegan) {
                    fail(MIC_INTERRUPTED_FAILURE)
                }
            }
            observers += center.addObserverForName(AVAudioSessionMediaServicesWereResetNotification, session, null) {
                log.w { "Audio services were reset" }
                fail(MIC_INTERRUPTED_FAILURE)
            }
            observers += center.addObserverForName(AVAudioSessionRouteChangeNotification, session, null) { note ->
                log.w { "Audio route changed, reason ${note.number(AVAudioSessionRouteChangeReasonKey)}" }
                val rerouted = session.inputPorts().map { it.UID } != routed
                if (rerouted || (external && connected == null && session.hasConnectedInput())) {
                    fail(MIC_ROUTE_CHANGED_FAILURE)
                }
            }
            // The engine stops itself when the hardware changes under it, and then delivers nothing more.
            observers += center.addObserverForName(AVAudioEngineConfigurationChangeNotification, running, null) {
                log.w { "Audio engine configuration changed, running: ${running.running}" }
                fail(MIC_ROUTE_CHANGED_FAILURE)
            }
            running.prepare()
            attempt { running.startAndReturnError(it) }
            trySend(MeasurementCapture.Started(session.captureInput()))
        } catch (e: Exception) {
            stop()
            throw e
        }
        awaitClose { stop() }
    }.buffer(Channel.UNLIMITED).flowOn(Dispatchers.Default)

    /** Prefers the bottom microphone of [builtIn], omnidirectional where it can be, and returns what puts it back. */
    private fun preferBottom(builtIn: AVAudioSessionPortDescription): () -> Unit {
        val sources = builtIn.dataSources.orEmpty().filterIsInstance<AVAudioSessionDataSourceDescription>()
        val dataSource = sources.firstOrNull { it.orientation == AVAudioSessionOrientationBottom } ?: sources.firstOrNull()
            ?: return {}
        val pattern = dataSource.preferredPolarPattern
        val source = builtIn.preferredDataSource
        if (dataSource.supportedPolarPatterns.orEmpty().contains(AVAudioSessionPolarPatternOmnidirectional)) {
            prefer("polar pattern") {
                dataSource.setPreferredPolarPattern(AVAudioSessionPolarPatternOmnidirectional, it)
            }
        }
        prefer("data source") { builtIn.setPreferredDataSource(dataSource, it) }
        return {
            prefer("polar pattern") { dataSource.setPreferredPolarPattern(pattern, it) }
            prefer("data source") { builtIn.setPreferredDataSource(source, it) }
        }
    }

    private fun AVAudioSession.hasConnectedInput() = availableInputs.orEmpty()
        .filterIsInstance<AVAudioSessionPortDescription>()
        .any { it.portType != AVAudioSessionPortBuiltInMic }

    private fun AVAudioSession.inputPorts() = currentRoute.inputs.filterIsInstance<AVAudioSessionPortDescription>()

    private fun AVAudioSession.captureInput() = inputPorts().firstOrNull()?.let {
        CaptureInput(it.portName, builtIn = it.portType == AVAudioSessionPortBuiltInMic)
    }

    private fun AVAudioSession.onBuiltInMic(): Boolean {
        val inputs = inputPorts().map { it.portType }
        log.i { "Microphone inputs $inputs" }
        return inputs == listOf(AVAudioSessionPortBuiltInMic)
    }

    private fun NSNotification?.number(key: String?): ULong? =
        (this?.userInfo?.get(key) as? NSNumber)?.unsignedLongValue

    /**
     * Saves what [record] changes on [session], and returns what puts it back. Playback that starts meanwhile sets its
     * own category and maybe another rate, which stay.
     */
    internal fun saveSession(session: AVAudioSession): () -> Unit {
        val category = session.category
        val mode = session.mode
        val options = session.categoryOptions
        val input = session.preferredInput
        val sounds = session.allowHapticsAndSystemSoundsDuringRecording
        val rate = session.preferredSampleRate
        return {
            if (session.preferredSampleRate == MEASUREMENT_SAMPLE_RATE.toDouble()) {
                prefer("sample rate") { session.setPreferredSampleRate(rate, it) }
            }
            prefer("system sounds") { session.setAllowHapticsAndSystemSoundsDuringRecording(sounds, it) }
            prefer("input") { session.setPreferredInput(input, it) }
            if (session.category == AVAudioSessionCategoryPlayAndRecord && session.mode == AVAudioSessionModeMeasurement) {
                prefer("category") { session.setCategory(category, mode, options, it) }
            }
        }
    }

    private fun prefer(what: String, call: (CPointer<ObjCObjectVar<NSError?>>) -> Boolean) {
        runCatching { attempt(call) }.onFailure { log.w { "Microphone $what not taken: ${it.message}" } }
    }

    /** Runs an NSError-reporting call and throws when it fails. */
    private fun attempt(call: (CPointer<ObjCObjectVar<NSError?>>) -> Boolean) = memScoped {
        val error = alloc<ObjCObjectVar<NSError?>>()
        check(call(error.ptr)) { error.value?.localizedDescription ?: "Audio session call failed" }
    }

    /** The hardware identifier, like `iPhone15,2`, which names the exact model where [UIDevice] only says iPhone. */
    private fun hardwareModel(): String = memScoped {
        val name = alloc<utsname>()
        if (uname(name.ptr) == 0) name.machine.toKString() else UIDevice.currentDevice.model
    }

    private companion object {
        val OPTIONS = AVAudioSessionCategoryOptionDefaultToSpeaker or
            AVAudioSessionCategoryOptionAllowBluetoothA2DP or
            AVAudioSessionCategoryOptionMixWithOthers

        const val CHUNK_SAMPLES = MEASUREMENT_SAMPLE_RATE / 50 // 20 ms, like the Android microphone
    }
}
