package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import platform.UIKit.UIApplication
import platform.UIKit.UIInterfaceOrientationLandscapeLeft
import platform.UIKit.UIInterfaceOrientationLandscapeRight
import platform.UIKit.UIInterfaceOrientationPortraitUpsideDown
import platform.UIKit.UIWindowScene
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.roundToInt

@Composable
internal actual fun rememberPhoneHold(enabled: Boolean): PhoneHold {
    var hold by remember { mutableStateOf(PhoneHold()) }
    val firstRotation = remember(enabled) { interfaceRotationDegrees() }
    AccelerometerEffect(enabled) { x, y, z ->
        orientationDegrees(x, y, z)?.let { hold = hold.at(it, interfaceRotationDegrees(), firstRotation) }
    }
    LaunchedEffect(enabled) { if (!enabled) hold = PhoneHold() }
    return hold.takeIf { enabled } ?: PhoneHold()
}

// Compose for iOS tracks the speed from the touch positions in the scrolled node, which turn with it.
internal actual val flingSpeedFromScreen: Boolean = false

/**
 * How far the phone is turned clockwise from upright, from a reading in Android's convention, the way Android's
 * orientation listener counts it. Null while the phone lies too flat to tell.
 */
internal fun orientationDegrees(x: Float, y: Float, z: Float): Int? {
    if ((x * x + y * y) * FLAT_RATIO < z * z) return null
    val angle = atan2(y, -x) * HALF_TURN_DEGREES / PI.toFloat()
    return (QUARTER_TURN_DEGREES - angle.roundToInt()).mod(FULL_TURN_DEGREES)
}

/** How far iOS turned the interface, in the same direction [orientationDegrees] counts. */
private fun interfaceRotationDegrees(): Int {
    val scene = UIApplication.sharedApplication.connectedScenes.filterIsInstance<UIWindowScene>().firstOrNull()
    return when (scene?.interfaceOrientation) {
        UIInterfaceOrientationLandscapeLeft -> -QUARTER_TURN_DEGREES
        UIInterfaceOrientationLandscapeRight -> QUARTER_TURN_DEGREES
        UIInterfaceOrientationPortraitUpsideDown -> 2 * QUARTER_TURN_DEGREES
        else -> 0
    }
}

private const val FLAT_RATIO = 4 // Android's: a tilt of under about 27 degrees from flat counts as flat
private const val QUARTER_TURN_DEGREES = 90
private const val FULL_TURN_DEGREES = 360
