package io.music_assistant.client.data.roomcorrection

import io.music_assistant.client.ui.compose.roomcorrection.RoomCorrectionProfilesViewModel
import io.music_assistant.client.ui.compose.roomcorrection.RoomCorrectionViewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/** The app binds [RoomCorrectionPlayers] and [CaptureSocket]. */
public val roomCorrectionModule: Module = module {
    includes(measurementMicrophoneModule)
    factory { params -> RoomCorrectionProfilesViewModel(params[0], get(), get<RoomCorrectionPlayers>().players) }
    factory { params ->
        RoomCorrectionViewModel(params[0], get()) { scope ->
            RoomCorrectionCapture(scope, get(), get(), get<CaptureSocket>()::connect)
        }
    }
}

/** Binds the platform's [MeasurementMicrophone]. */
internal expect val measurementMicrophoneModule: Module
