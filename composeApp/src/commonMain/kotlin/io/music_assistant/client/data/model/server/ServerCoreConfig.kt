package io.music_assistant.client.data.model.server

import kotlinx.serialization.Serializable

/** The core player setting that decides how far `volume_up`/`volume_down` move the level. */
private const val VOLUME_STEP_KEY = "volume_step"

/**
 * The `config/core/get` answer for one core controller, cut to the entries, which have the same
 * shape as the player entries ([ServerConfigEntry]).
 *
 * Only the values the app acts on are exposed here. They need the `config.core.read` scope, which
 * `admin` and `user` have but `guest` does not.
 */
@Serializable
data class ServerCoreConfig(
    val values: Map<String, ServerConfigEntry> = emptyMap(),
) {
    /**
     * How far one `volume_up`/`volume_down` command moves the level. The server applies this step
     * itself; the app needs it to show the level the step goes to before the player reports it.
     * `0` (also when unset) is the server's adaptive default ladder.
     */
    val volumeStep: Int get() = values[VOLUME_STEP_KEY]?.intValue ?: 0
}
