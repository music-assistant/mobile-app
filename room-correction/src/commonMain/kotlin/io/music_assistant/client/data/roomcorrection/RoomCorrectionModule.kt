package io.music_assistant.client.data.roomcorrection

import io.music_assistant.client.ui.compose.roomcorrection.RoomCorrectionProfilesViewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/** The app binds [RoomCorrectionPlayers]. */
public val roomCorrectionModule: Module = module {
    factory { params -> RoomCorrectionProfilesViewModel(params[0], get(), get<RoomCorrectionPlayers>().players) }
}
