package io.music_assistant.client.widget

import io.music_assistant.client.data.AwayPlayersMode
import io.music_assistant.client.discovery.HomeDetector
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * Returns when the app's own home or away check has ended for the current network, if the away
 * setting applies to [serverId]. The detector keeps its last answer in the background, so a stale
 * one must not pass. A search that the system holds back never ends, so the wait stops after the
 * time that a search takes, and the press goes on with what the app shows.
 */
internal suspend fun awaitAwayAnswer(
    detector: HomeDetector,
    serverId: String?,
    awayServers: Set<String>,
    sendspinEnabled: Boolean,
) {
    if (serverId == null || serverId !in awayServers || !sendspinEnabled) return
    withTimeoutOrNull(HomeDetector.SEARCH_TIMEOUT + SEARCH_MARGIN) { detector.resolved.first { it } }
}

private val SEARCH_MARGIN = 2.seconds

/** Away, the player lists hold the local player only, and they follow the answer a moment later. */
internal suspend fun <T : Any> awaitAwayPlayer(
    mode: StateFlow<AwayPlayersMode>,
    player: StateFlow<T?>,
    isLocal: (T) -> Boolean,
) {
    if (mode.value != AwayPlayersMode.LOCAL_ONLY) return
    player.first { it == null || isLocal(it) }
}
