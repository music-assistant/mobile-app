package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreMotion.CMAccelerometerData
import platform.CoreMotion.CMMotionManager
import platform.Foundation.NSOperationQueue

/** Calls [onSample] with each accelerometer reading while [enabled], the acceleration in m/s² with gravity. */
@Composable
internal fun AccelerometerEffect(enabled: Boolean, onSample: (x: Float, y: Float, z: Float) -> Unit) {
    val currentOnSample by rememberUpdatedState(onSample)
    DisposableEffect(enabled) {
        val listener: (AccelerometerSample) -> Unit = { currentOnSample(it.x, it.y, it.z) }
        if (enabled) Accelerometer.add(listener)
        onDispose { Accelerometer.remove(listener) }
    }
}

/** A reading in Android's convention: m/s² of the force that holds the phone up, so upright reads +9.81 on y. */
internal class AccelerometerSample(val x: Float, val y: Float, val z: Float)

/** Converts a Core Motion reading, in g along gravity, so upright reads -1 on y, to Android's convention. */
internal fun accelerometerSample(x: Double, y: Double, z: Double) = AccelerometerSample(
    x = (-x * STANDARD_GRAVITY).toFloat(),
    y = (-y * STANDARD_GRAVITY).toFloat(),
    z = (-z * STANDARD_GRAVITY).toFloat(),
)

/** One motion manager for the app, as Core Motion asks, shared by every effect that listens. */
@OptIn(ExperimentalForeignApi::class)
private object Accelerometer {
    private val manager = CMMotionManager().apply { accelerometerUpdateInterval = UPDATE_SECONDS }
    private val listeners = mutableListOf<(AccelerometerSample) -> Unit>()

    val available: Boolean get() = manager.accelerometerAvailable

    fun add(listener: (AccelerometerSample) -> Unit) {
        listeners += listener
        if (listeners.size == 1 && available) {
            manager.startAccelerometerUpdatesToQueue(NSOperationQueue.mainQueue) { data, _ ->
                data?.toSample()?.let { sample -> listeners.toList().forEach { it(sample) } }
            }
        }
    }

    fun remove(listener: (AccelerometerSample) -> Unit) {
        if (listeners.remove(listener) && listeners.isEmpty()) manager.stopAccelerometerUpdates()
    }

    private fun CMAccelerometerData.toSample() = acceleration.useContents { accelerometerSample(x, y, z) }
}

private const val STANDARD_GRAVITY = 9.80665
private const val UPDATE_SECONDS = 0.02 // 50 Hz
