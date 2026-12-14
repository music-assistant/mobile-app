package io.music_assistant.client.api

import io.music_assistant.client.settings.ConnectionHistoryEntry
import kotlinx.coroutines.flow.StateFlow

/**
 * The slice of app settings the session / service-client layer reads and writes: the saved
 * server connection, the per-server token store, the device identity, the client-certificate
 * alias (mTLS) and the connection history.
 *
 * [io.music_assistant.client.settings.SettingsRepository] implements it. The client layer
 * depends on this narrow surface instead of the whole settings object, so it carries no UI,
 * theming or player-settings weight into the UI-free `:client` module.
 */
interface SessionSettings {
    val connectionInfo: StateFlow<ConnectionInfo?>
    val connectionHistory: StateFlow<List<ConnectionHistoryEntry>>
    val clientCertificateAlias: StateFlow<String?>
    val deviceName: StateFlow<String>

    /** The token to try for a server: its most recent user's token, or the legacy token without a user. */
    fun savedTokenForServer(serverId: String): String?
    fun setLastConnectionMode(mode: String)
    fun addOrUpdateHistoryEntry(entry: ConnectionHistoryEntry)
}
