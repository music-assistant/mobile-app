package io.music_assistant.client.data.roomcorrection

import io.music_assistant.client.ui.compose.roomcorrection.RoomCorrectionCalibrationViewModel
import io.music_assistant.client.ui.compose.roomcorrection.RoomCorrectionLinkViewModel
import io.music_assistant.client.ui.compose.roomcorrection.RoomCorrectionProfilesViewModel
import io.music_assistant.client.ui.compose.roomcorrection.RoomCorrectionViewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/** The app binds [RoomCorrectionPlayers], [CaptureSocket] and [RoomCorrectionLinks]. */
public val roomCorrectionModule: Module = module {
    includes(measurementMicrophoneModule)
    factory { params -> RoomCorrectionProfilesViewModel(params[0], get(), get<RoomCorrectionPlayers>().players) }
    factory { params -> RoomCorrectionLinkViewModel(params[0], get(), get<RoomCorrectionPlayers>().players) }
    factory { params -> RoomCorrectionCalibrationViewModel(params[0], get()) }
    factory { params ->
        RoomCorrectionViewModel(params[0], get(), params.getOrNull()) { scope ->
            RoomCorrectionCapture(scope, get(), get(), get<CaptureSocket>()::connect)
        }
    }
}

/** Binds the platform's [MeasurementMicrophone]. */
internal expect val measurementMicrophoneModule: Module
