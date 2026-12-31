package io.music_assistant.client.widget

import android.content.Intent
import android.support.v4.media.session.MediaControllerCompat
import co.touchlab.kermit.Logger
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal enum class WidgetCommand {
    PLAY_PAUSE,
    PREVIOUS,
    NEXT,
    SEEK_BACK,
    SEEK_FORWARD,
    SWITCH_PLAYER,
    ;

    val action: String get() = ACTION_PREFIX + name

    companion object {
        private const val ACTION_PREFIX = "io.music_assistant.client.widget."

        fun from(intent: Intent?): WidgetCommand? = entries.firstOrNull { it.action == intent?.action }
    }
}

/** What a button press needs from the app. */
internal interface PressEnvironment {
    val ready: StateFlow<Boolean>

    /** The id of the player that the media session controls. */
    val playerId: StateFlow<String?>
    val playerPlaying: Boolean

    fun requestRecovery()

    /** Returns when the home or away answer is known for the current network, if the away setting applies. */
    suspend fun awaitAwayCheck()

    fun setSearching(searching: Boolean)
    fun setConnecting(connecting: Boolean)
    fun switchPlayer()
}

internal interface PressControls {
    fun play()
    fun pause()
    fun skipToPrevious()
    fun skipToNext()
    fun seekBack()
    fun seekForward()
}

internal fun MediaControllerCompat.TransportControls.asPressControls() = object : PressControls {
    override fun play() = this@asPressControls.play()
    override fun pause() = this@asPressControls.pause()
    override fun skipToPrevious() = this@asPressControls.skipToPrevious()
    override fun skipToNext() = this@asPressControls.skipToNext()
    override fun seekBack() = sendCustomAction("ACTION_SEEK_BACK", null)
    override fun seekForward() = sendCustomAction("ACTION_SEEK_FORWARD", null)
}

/** Forwards a widget button to the media session, the same path as the notification buttons. */
internal class WidgetPress(
    private val environment: PressEnvironment,
    private val onScreen: () -> Boolean = { AppPresence.onScreen.value },
) {
    private val logger = Logger.withTag("NowPlayingWidget")

    suspend fun run(command: WidgetCommand, controls: PressControls) {
        // With no screen, nothing else tells the home detection to look.
        val offScreen = !onScreen()
        if (offScreen) environment.setSearching(true)
        try {
            val warm = environment.ready.value && environment.playerId.value != null
            if (!warm) environment.setConnecting(true)
            withTimeoutOrNull(TIMEOUT_MS) { awaitPlayer(warm) } ?: run {
                logger.w { "Gave up on $command: no player in ${TIMEOUT_MS}ms" }
                return
            }
            send(command, controls)
        } finally {
            environment.setConnecting(false)
            if (offScreen && !onScreen()) environment.setSearching(false)
        }
    }

    @OptIn(FlowPreview::class)
    private suspend fun awaitPlayer(warm: Boolean) {
        environment.requestRecovery()
        environment.ready.first { it }
        environment.awaitAwayCheck()
        // The default player changes while the list loads, so wait for it to stop changing.
        val settle = if (warm) 0L else SETTLE_MS
        environment.playerId.debounce(settle).filterNotNull().first()
    }

    private fun send(command: WidgetCommand, controls: PressControls) {
        when (command) {
            WidgetCommand.PLAY_PAUSE -> if (environment.playerPlaying) controls.pause() else controls.play()
            WidgetCommand.PREVIOUS -> controls.skipToPrevious()
            WidgetCommand.NEXT -> controls.skipToNext()
            WidgetCommand.SEEK_BACK -> controls.seekBack()
            WidgetCommand.SEEK_FORWARD -> controls.seekForward()
            WidgetCommand.SWITCH_PLAYER -> environment.switchPlayer()
        }
    }

    internal companion object {
        const val TIMEOUT_MS = 12_000L
        const val SETTLE_MS = 1_500L
    }
}
