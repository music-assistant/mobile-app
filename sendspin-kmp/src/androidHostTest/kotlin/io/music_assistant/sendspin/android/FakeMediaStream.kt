package io.music_assistant.sendspin.android

/**
 * The media stream as `AudioService` runs it: a step change mutes the stream on the lowest step
 * and unmutes it on any other, and a mute keeps the step it muted. Robolectric's
 * `ShadowAudioManager` does not couple the two, so these tests use this model instead.
 */
internal class FakeMediaStream(
    override val minIndex: Int = 0,
    override val maxIndex: Int = 15,
    initialIndex: Int = 8,
    override val isVolumeFixed: Boolean = false,
) : MediaStream {
    /** The step the stream keeps through a mute. */
    var step: Int = initialIndex
        private set

    override var isMuted: Boolean = initialIndex == minIndex
        private set

    var calls: Int = 0
        private set

    override val index: Int get() = if (isMuted) 0 else step

    override fun setIndex(index: Int) {
        calls++
        step = index.coerceIn(minIndex, maxIndex)
        isMuted = step == minIndex
    }

    override fun mute() {
        calls++
        isMuted = true
    }

    override fun unmute() {
        calls++
        isMuted = false
    }

    /** A volume key: a step change outside the server. */
    fun pressKeyTo(index: Int) {
        step = index.coerceIn(minIndex, maxIndex)
        isMuted = step == minIndex
    }
}
