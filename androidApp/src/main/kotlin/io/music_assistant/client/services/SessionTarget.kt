package io.music_assistant.client.services

import io.music_assistant.client.utils.combineState
import kotlinx.coroutines.flow.StateFlow

/** The local player under a car host, else the one that the notification shows. */
internal fun <T> sessionTarget(
    autoHostActive: StateFlow<Boolean>,
    nowPlaying: StateFlow<T>,
    local: StateFlow<T>,
): StateFlow<T> = autoHostActive.combineState(nowPlaying.combineState(local, ::Pair)) { auto, (now, localPlayer) ->
    if (auto) localPlayer else now
}
