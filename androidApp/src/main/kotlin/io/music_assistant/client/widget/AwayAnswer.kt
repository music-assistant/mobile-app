package io.music_assistant.client.widget

import io.music_assistant.client.data.AwayPlayersMode
import io.music_assistant.client.discovery.HomeDetector
import io.music_assistant.client.discovery.HomePresence
import io.music_assistant.client.utils.NetworkLink
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * Waits for the app's own home or away check, if the away setting applies to the server. The
 * detector keeps its last answer in the background, so a stale one must not pass. A search that the
 * system holds back never ends, so the wait stops after the time that a search takes, and the press
 * goes on with what the app shows. The network where the phone was found away is remembered, so the
 * next press there does not search again.
 */
internal class AwayCheck(private val detector: HomeDetector) {
    private var awayOn: Pair<String, NetworkLink>? = null

    suspend fun await(
        serverId: String?,
        awayServers: Set<String>,
        sendspinEnabled: Boolean,
        link: NetworkLink?,
        inCar: Boolean,
    ) {
        if (serverId == null || serverId !in awayServers || !sendspinEnabled) return
        val here = link?.let { serverId to it }
        if (!inCar && here != null && here == awayOn && detector.presence.value == HomePresence.AWAY) return
        val ended = withTimeoutOrNull(HomeDetector.SEARCH_TIMEOUT + SEARCH_MARGIN) {
            detector.resolved.first { it }
        } != null
        // A car means away on any network, so it says nothing about this one.
        awayOn = here.takeIf { ended && !inCar && detector.presence.value == HomePresence.AWAY }
    }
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
