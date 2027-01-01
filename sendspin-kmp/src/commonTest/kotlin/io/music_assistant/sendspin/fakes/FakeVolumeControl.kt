package io.music_assistant.sendspin.fakes

import io.music_assistant.sendspin.api.VolumeControl
import io.music_assistant.sendspin.api.VolumeLevel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update

/** An output level that applies each command at once. [level] is also what the device keys would change. */
class FakeVolumeControl(initial: VolumeLevel = VolumeLevel(volume = 40, muted = false)) : VolumeControl {
    val level = MutableStateFlow(initial)

    /** The collections that are running now. */
    var collectors = 0
        private set

    val volumeCommands = mutableListOf<Int>()
    val muteCommands = mutableListOf<Boolean>()

    override fun levels(): Flow<VolumeLevel> = level
        .onStart { collectors++ }
        .onCompletion { collectors-- }

    override fun setVolume(volume: Int) {
        volumeCommands += volume
        level.update { it.copy(volume = volume) }
    }

    override fun setMuted(muted: Boolean) {
        muteCommands += muted
        level.update { it.copy(muted = muted) }
    }
}
