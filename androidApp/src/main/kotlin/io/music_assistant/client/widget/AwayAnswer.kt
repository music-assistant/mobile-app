package io.music_assistant.client.widget

import io.music_assistant.client.discovery.HomeDetector
import io.music_assistant.client.discovery.HomePresence
import kotlinx.coroutines.flow.first

/**
 * Returns when [detector] has settled for the current network, if the away setting applies to [serverId].
 * The detector keeps its last answer in the background, so a stale one must not pass.
 */
internal suspend fun awaitAwayAnswer(
    detector: HomeDetector,
    serverId: String?,
    awayServers: Set<String>,
    sendspinEnabled: Boolean,
) {
    if (serverId == null || serverId !in awayServers || !sendspinEnabled) return
    val answer: HomePresence = detector.lookFor(serverId).first()
    detector.presence.first { it == answer }
}
