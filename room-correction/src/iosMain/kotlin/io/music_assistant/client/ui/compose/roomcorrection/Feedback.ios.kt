package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.runtime.Composable
import platform.AudioToolbox.AudioServicesPlaySystemSound
import platform.AudioToolbox.kSystemSoundID_Vibrate

@Composable
internal actual fun rememberFeedback(): Feedback = SystemSoundFeedback

private object SystemSoundFeedback : Feedback {
    override fun vibrate() = AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
}
