@file:Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")

package io.music_assistant.client.utils

import io.music_assistant.client.player.PlatformContext
import kotlinx.coroutines.flow.StateFlow

/**
 * The network that the device is on, under a VPN if there is one. Another [id] can be another
 * network, also of the same kind.
 */
data class NetworkLink(val id: Long, val isCellular: Boolean)

expect class NetworkMonitor(platformContext: PlatformContext) {
    val isAvailable: StateFlow<Boolean>

    /** Null while no network is up, and until the system reports the first one. */
    val link: StateFlow<NetworkLink?>
}
