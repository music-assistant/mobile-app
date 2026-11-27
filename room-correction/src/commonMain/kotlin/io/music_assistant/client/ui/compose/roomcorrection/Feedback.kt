package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.runtime.Composable

/** Signals to a user who does not look at the screen. */
internal interface Feedback {
    /** Vibrates once, briefly. */
    fun vibrate()
}

@Composable
internal expect fun rememberFeedback(): Feedback
