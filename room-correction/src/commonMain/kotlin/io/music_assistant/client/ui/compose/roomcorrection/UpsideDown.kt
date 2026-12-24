package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.runtime.Composable

/**
 * How the phone is held. [turnedOver]: half a turn from upright, or from how it was held at first, since a tablet has
 * no one way up. [upsideDownOnScreen]: half a turn from how the screen is drawn, which can turn with the phone.
 */
internal data class PhoneHold(val turnedOver: Boolean = false, val upsideDownOnScreen: Boolean = false) {
    /** After the phone reports [degrees] from upright. The rotations are how far the system turned the screen. */
    fun at(degrees: Int, screenRotation: Int, firstScreenRotation: Int) = PhoneHold(
        turnedOver = upsideDownAfter(turnedOver, degrees) ||
            upsideDownAfter(turnedOver, degrees + firstScreenRotation),
        upsideDownOnScreen = upsideDownAfter(upsideDownOnScreen, degrees + screenRotation),
    )
}

/** How the phone is held while [enabled], compared to its hold when that began. */
@Composable
internal expect fun rememberPhoneHold(enabled: Boolean): PhoneHold

/** Whether a fling's speed comes from the touch positions on the screen rather than in turned content. */
internal expect val flingSpeedFromScreen: Boolean

/**
 * Whether the phone counts as upside down after it reports [degrees] of turn. Near sideways the previous answer
 * stays, so the screen does not flip back and forth.
 */
internal fun upsideDownAfter(previous: Boolean, degrees: Int): Boolean {
    val turned = degrees.mod(FULL_TURN_DEGREES)
    val fromUpright = minOf(turned, FULL_TURN_DEGREES - turned)
    return when {
        fromUpright >= HALF_TURN_DEGREES - FLIP_MARGIN_DEGREES -> true
        fromUpright <= FLIP_MARGIN_DEGREES -> false
        else -> previous
    }
}

internal const val HALF_TURN_DEGREES = 180f
private const val FULL_TURN_DEGREES = 360
private const val FLIP_MARGIN_DEGREES = 50
