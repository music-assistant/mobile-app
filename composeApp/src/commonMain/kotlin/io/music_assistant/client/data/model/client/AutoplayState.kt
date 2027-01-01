package io.music_assistant.client.data.model.client

/** What a queue does when it runs out. The player badge and the end of the queue list show it. */
enum class AutoplayState {
    /** A dynamic queue refills itself from its sources; Autoplay is implicitly on. */
    ENDLESS_MIX,
    ON,
    OFF,

    /** Repeat ONE or ALL masks Autoplay (server 2.11): the server reports it off and refuses to turn it on. */
    REPEAT_LOCKED,
}

/**
 * The Autoplay state of the queue, or null when the server has no Autoplay support.
 * [repeatLocksAutoplay] says whether the server masks Autoplay while repeat is on.
 */
fun QueueInfo.autoplayState(repeatLocksAutoplay: Boolean): AutoplayState? {
    val enabled = autoPlayEnabled ?: return null
    return when {
        isDynamicPlaylist -> AutoplayState.ENDLESS_MIX
        repeatLocksAutoplay && (repeatMode == RepeatMode.ONE || repeatMode == RepeatMode.ALL) ->
            AutoplayState.REPEAT_LOCKED
        enabled -> AutoplayState.ON
        else -> AutoplayState.OFF
    }
}
