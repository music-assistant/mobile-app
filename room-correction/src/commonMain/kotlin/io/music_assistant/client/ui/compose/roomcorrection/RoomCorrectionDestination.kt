package io.music_assistant.client.ui.compose.roomcorrection

import androidx.compose.runtime.Composable
import io.music_assistant.client.data.roomcorrection.RoomCorrectionLink
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/** What the room correction entry of the app's back stack shows. */
@Serializable
public sealed interface RoomCorrectionDestination {
    /** What a link opens, which the user confirms first. */
    @Serializable
    public data class Link(val link: RoomCorrectionLink) : RoomCorrectionDestination

    /** [opening] is the confirmed link: the setup of a new measurement, or a measurement to join. */
    @Serializable
    public data class Player(
        val playerId: String,
        val playerName: String,
        // Not saved, so a page restored after the system stopped the app does not join without a tap.
        @Transient val opening: RoomCorrectionLink? = null,
    ) : RoomCorrectionDestination
}

/** The pages of room correction. [onOpen] replaces the back stack entry, so another destination gets new view models. */
@Composable
public fun RoomCorrection(
    destination: RoomCorrectionDestination,
    onOpen: (RoomCorrectionDestination) -> Unit,
    onClose: () -> Unit,
    playerControls: @Composable (playerId: String, playerName: String) -> Unit,
) {
    val onLink = { link: RoomCorrectionLink -> onOpen(RoomCorrectionDestination.Link(link)) }
    when (destination) {
        is RoomCorrectionDestination.Link -> RoomCorrectionLinkScreen(
            destination.link,
            onOpen = { playerId, playerName, opening ->
                onOpen(RoomCorrectionDestination.Player(playerId, playerName, opening))
            },
            onLink = onLink,
            onClose = onClose,
        )

        is RoomCorrectionDestination.Player -> RoomCorrectionScreen(
            destination.playerId,
            destination.playerName,
            destination.opening,
            onClose = onClose,
            onLink = onLink,
            playerControls = playerControls,
        )
    }
}
