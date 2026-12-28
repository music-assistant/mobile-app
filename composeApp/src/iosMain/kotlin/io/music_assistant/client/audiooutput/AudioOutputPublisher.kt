package io.music_assistant.client.audiooutput

import co.touchlab.kermit.Logger
import io.music_assistant.client.data.model.server.sendspinWireFor
import io.music_assistant.client.utils.DataConnectionState
import io.music_assistant.client.utils.SessionState
import io.music_assistant.client.watchlink.WatchLinkState
import io.music_assistant.client.watchlink.linkStateOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What the user chose, and what the extension must know about this app. */
data class AudioOutputOptions(
    val enabled: Boolean,
    val allowsGrouping: Boolean,
    val hasClientCertificate: Boolean,
    val ownPlayerId: String?,
    val ownPlayerName: String,
    val appVersion: String,
)

/**
 * Keeps the server of the media device extension the same as the server of the app.
 *
 * Like the watch link, it changes the server only when the session says something new. So the
 * extension keeps its server while the app is in the background or not connected. A disconnect by
 * the user is different from the watch link: it also takes the players out of the AirPlay menu.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AudioOutputPublisher(
    sessionState: Flow<SessionState>,
    options: Flow<AudioOutputOptions>,
    store: AudioOutputStore,
    scope: CoroutineScope,
) {
    init {
        scope.launch {
            val news = sessionState.filter { linkStateOf(it) != null || it is SessionState.Disconnected.ByUser }
            options.distinctUntilChanged()
                .flatMapLatest { chosen ->
                    write { store.allowsGrouping = chosen.allowsGrouping }
                    if (chosen.enabled) news.map { audioOutputServerOf(it, chosen) } else flowOf(null)
                }
                .distinctUntilChanged()
                .collect { server ->
                    log.i { if (server == null) "No server for the extension" else "New server for the extension" }
                    write { store.server = server }
                }
        }
    }

    private fun write(block: () -> Unit) {
        runCatching(block).onFailure { log.w(it) { "The shared Keychain failed" } }
    }

    private companion object {
        val log = Logger.withTag("AudioOutput")
    }
}

/**
 * The server for the extension, or null if the extension cannot use the session of the app: it has
 * no WebRTC, it cannot read the client certificate, and an older server takes no Sendspin source.
 */
internal fun audioOutputServerOf(state: SessionState, options: AudioOutputOptions): AudioOutputServer? {
    if (options.hasClientCertificate) return null
    val session = linkStateOf(state) as? WatchLinkState.Configured ?: return null
    val connection = (state as? SessionState.Connected.Direct) ?: return null
    val info = (connection.dataConnectionState as? DataConnectionState.Authenticated)?.serverInfo ?: return null
    val wire = sendspinWireFor(info.schemaVersion, info.serverVersion).takeIf { it.isSpec } ?: return null
    return AudioOutputServer(
        serverId = session.serverId,
        host = session.host,
        port = session.port,
        webUrl = connection.connectionInfo.webUrl,
        wsUrl = connection.connectionInfo.wsUrl,
        token = session.token,
        wire = wire,
        ownPlayerId = options.ownPlayerId,
        // The server lists the extension as a device of its own, next to the player of the app.
        deviceName = "${options.ownPlayerName} (AirPlay)",
        appVersion = options.appVersion,
    )
}
