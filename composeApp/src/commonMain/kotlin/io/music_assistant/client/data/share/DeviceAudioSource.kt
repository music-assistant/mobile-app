package io.music_assistant.client.data.share

import io.music_assistant.sendspin.api.SourceConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine

/**
 * What the local player offers the server as a source. The local player reads [config]. It has
 * no dependency on the player or on [DeviceAudioRouter], so both can hold it.
 */
class DeviceAudioSource(
    share: DeviceAudioShare,
    /** The provider instance that lists this device as a live input; null if the server has none. */
    val instanceId: StateFlow<String?>,
) {
    /** Null while nothing is shared, and on a server without Sendspin sources. */
    val config: Flow<SourceConfig?> = combine(share.capture, instanceId) { capture, instance ->
        capture?.takeIf { instance != null }?.let(::SourceConfig)
    }
}
