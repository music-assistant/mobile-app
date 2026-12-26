package io.music_assistant.client.data.roomcorrection

import org.koin.core.module.Module
import org.koin.dsl.module

internal actual val measurementMicrophoneModule: Module = module {
    single<MeasurementMicrophone> { AvAudioMeasurementMicrophone() }
}
