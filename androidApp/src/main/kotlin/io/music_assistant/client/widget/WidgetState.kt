package io.music_assistant.client.widget

import io.music_assistant.client.utils.AuthProcessState
import io.music_assistant.client.utils.DataConnectionState
import io.music_assistant.client.utils.SessionState

internal data class WidgetTrack(
    val playerName: String,
    val title: String,
    val artist: String,
    val imageUrl: String?,
    val isPlaying: Boolean,
    val isLongForm: Boolean = false,
)

internal enum class WidgetLink { UP, DOWN, SIGNED_OUT }

internal sealed interface WidgetState {
    data class Connected(val track: WidgetTrack, val canSwitch: Boolean) : WidgetState
    data class Disconnected(val track: WidgetTrack, val connecting: Boolean) : WidgetState
    data object NothingPlaying : WidgetState
    data object NotSetUp : WidgetState
}

internal fun widgetLink(session: SessionState, playersLoaded: Boolean): WidgetLink {
    if (session is SessionState.Disconnected.NoServerData) return WidgetLink.SIGNED_OUT
    val connection = (session as? SessionState.Connected)?.dataConnectionState
    return when {
        (connection as? DataConnectionState.AwaitingAuth)?.authProcessState == AuthProcessState.LoggedOut ->
            WidgetLink.SIGNED_OUT

        playersLoaded && connection is DataConnectionState.Authenticated -> WidgetLink.UP
        else -> WidgetLink.DOWN
    }
}

/** The saved track and cover go on a logout, and when the app connects to another server. */
internal fun mustClearSaved(link: WidgetLink, serverId: String?, savedServerId: String?): Boolean =
    link == WidgetLink.SIGNED_OUT || (serverId != null && savedServerId != null && savedServerId != serverId)

internal fun widgetState(
    link: WidgetLink,
    current: WidgetTrack?,
    lastShown: WidgetTrack?,
    canSwitch: Boolean = false,
    connecting: Boolean = false,
): WidgetState =
    when (link) {
        WidgetLink.UP -> current?.let { WidgetState.Connected(it, canSwitch) } ?: WidgetState.NothingPlaying
        WidgetLink.DOWN -> lastShown?.let { WidgetState.Disconnected(it.copy(isPlaying = false), connecting) }
            ?: WidgetState.NotSetUp

        WidgetLink.SIGNED_OUT -> WidgetState.NotSetUp
    }
