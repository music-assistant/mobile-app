package io.music_assistant.client.roomcorrection

import io.music_assistant.client.api.DeepLinkBus
import io.music_assistant.client.api.DeepLinkDestination
import io.music_assistant.client.data.roomcorrection.RoomCorrectionLink
import io.music_assistant.client.data.roomcorrection.RoomCorrectionLinks
import io.music_assistant.client.utils.mapState
import kotlinx.coroutines.flow.StateFlow

/** The room correction links of the [DeepLinkBus]. */
internal class AppRoomCorrectionLinks(private val bus: DeepLinkBus) : RoomCorrectionLinks {
    override val pending: StateFlow<RoomCorrectionLink?> =
        bus.pending.mapState { (it as? DeepLinkDestination.RoomCorrection)?.link }

    override fun consume(link: RoomCorrectionLink) = bus.consume(DeepLinkDestination.RoomCorrection(link))
}
