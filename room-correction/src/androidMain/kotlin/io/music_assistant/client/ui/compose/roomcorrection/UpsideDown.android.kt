package io.music_assistant.client.ui.compose.roomcorrection

import android.content.Context
import android.view.OrientationEventListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

@Composable
internal actual fun rememberUpsideDown(enabled: Boolean): Boolean {
    val context = LocalContext.current
    var upsideDown by remember { mutableStateOf(false) }
    DisposableEffect(context, enabled) {
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees != ORIENTATION_UNKNOWN) {
                    upsideDown = upsideDownAfter(upsideDown, degrees + displayRotationDegrees(context))
                }
            }
        }
        if (enabled) listener.enable() else upsideDown = false
        onDispose { listener.disable() }
    }
    return enabled && upsideDown
}

internal actual val flingSpeedFromScreen: Boolean = true

/** How far the system turned the screen, in the same direction the orientation listener counts. */
private fun displayRotationDegrees(context: Context): Int =
    ContextCompat.getDisplayOrDefault(context).rotation * QUARTER_TURN_DEGREES

// Surface.ROTATION_0 to ROTATION_270 count quarter turns from 0 to 3.
private const val QUARTER_TURN_DEGREES = 90
