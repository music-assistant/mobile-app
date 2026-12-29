package io.music_assistant.client.di

import io.music_assistant.client.api.DeepLinkBus
import io.music_assistant.client.api.DeepLinkDestination
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.MainDataSource
import io.music_assistant.client.data.model.client.QueueOption
import io.music_assistant.client.data.play.PlayLinkRunner
import io.music_assistant.client.data.play.linkId
import io.music_assistant.client.ui.compose.common.action.PlayerAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** A player that a shortcut can name. [id] is [DeepLinkBus.LOCAL_PLAYER] for the built-in player. */
data class IntentPlayer(val id: String, val name: String)

/** The result of an App Intent. Swift turns each failure into the error that Shortcuts shows. */
enum class IntentOutcome { DONE, NOT_CONNECTED, NO_PLAYER_SELECTED, PLAYER_NOT_FOUND, INVALID_MEDIA, REJECTED }

/** The transport commands of the Control Playback intent. */
enum class IntentPlayerCommand(internal val action: PlayerAction) {
    PLAY_PAUSE(PlayerAction.TogglePlayPause),
    PLAY(PlayerAction.Play),
    PAUSE(PlayerAction.Pause),
    STOP(PlayerAction.Stop),
    NEXT(PlayerAction.Next),
    PREVIOUS(PlayerAction.Previous),
}

/**
 * Bridge of the iOS App Intents (Shortcuts, Siri, Automations). An intent can run while the app is
 * in the background or not started, so each call first waits for a session that takes commands,
 * then for the player. Play goes through [PlayLinkRunner], the same path as a play deep link.
 * Completions arrive on the main thread.
 */
object AppIntentsHelper : KoinComponent {
    private val serviceClient: ServiceClient by inject()
    private val mainDataSource: MainDataSource by inject()
    private val playLinkRunner: PlayLinkRunner by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** The players of the pager, all of them also away from home. Waits for the session only if [waitForSession] is true. */
    fun players(waitForSession: Boolean, completion: (List<IntentPlayer>) -> Unit) {
        scope.launch {
            if (waitForSession && awaitSession()) {
                withTimeoutOrNull(PlayLinkRunner.PLAYER_TIMEOUT) {
                    mainDataSource.shortcutPlayers.first { it.isNotEmpty() }
                }
            }
            completion(mainDataSource.shortcutPlayers.value.map { IntentPlayer(it.linkId, it.player.name) })
        }
    }

    /**
     * Plays [media] on [player] (an id, a name, [DeepLinkBus.LOCAL_PLAYER], or null for the selected
     * player). [media] is a media uri or a play link ("Copy play link"). A null [player] or [option]
     * keeps the value of the link.
     */
    fun play(media: String, player: String?, option: QueueOption?, completion: (IntentOutcome) -> Unit) {
        val link = playLink(media.trim()) ?: return completion(IntentOutcome.INVALID_MEDIA)
        val request = link.copy(
            playerIdOrName = player ?: link.playerIdOrName,
            option = option ?: link.option,
        )
        scope.launch {
            if (!awaitSession()) return@launch completion(IntentOutcome.NOT_CONNECTED)
            completion(
                playLinkRunner.play(request)?.let { IntentOutcome.DONE } ?: failure(request.playerIdOrName),
            )
        }
    }

    /**
     * Sends [command] to [player] (as in [play]). Does not change the selected player. A server
     * player reports the answer of the server. The local player queues the command, like its buttons.
     */
    fun control(player: String?, command: IntentPlayerCommand, completion: (IntentOutcome) -> Unit) {
        scope.launch {
            if (!awaitSession()) return@launch completion(IntentOutcome.NOT_CONNECTED)
            completion(
                playLinkRunner.awaitTarget(player)
                    ?.let { target ->
                        when {
                            target.isLocal -> IntentOutcome.DONE.also {
                                mainDataSource.playerAction(target, command.action)
                            }
                            mainDataSource.sendRemotePlayerAction(target, command.action) -> IntentOutcome.DONE
                            else -> IntentOutcome.REJECTED
                        }
                    }
                    ?: failure(player),
            )
        }
    }

    /**
     * Asks for the session and waits until it takes commands. Without the wait, a cached player
     * list (a stale list stays listed) would let a command "succeed" while the server is out of reach.
     */
    private suspend fun awaitSession(): Boolean {
        serviceClient.requestCommandRecovery()
        return withTimeoutOrNull(PlayLinkRunner.PLAYER_TIMEOUT) {
            serviceClient.isReadyForCommands.first { it }
        } != null
    }

    /** An app link must be a valid play link. Any other text with a scheme is a media uri. */
    private fun playLink(media: String): DeepLinkDestination.Play? = when {
        DeepLinkBus.isAppLink(media) -> DeepLinkBus.parse(media) as? DeepLinkDestination.Play
        "://" in media -> DeepLinkDestination.Play(uri = media)
        else -> null
    }

    private fun failure(player: String?): IntentOutcome = when {
        !serviceClient.isReadyForCommands.value -> IntentOutcome.NOT_CONNECTED
        player == null -> IntentOutcome.NO_PLAYER_SELECTED
        else -> IntentOutcome.PLAYER_NOT_FOUND
    }
}
