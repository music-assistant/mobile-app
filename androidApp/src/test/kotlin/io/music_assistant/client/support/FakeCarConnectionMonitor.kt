package io.music_assistant.client.support

import io.music_assistant.client.data.CarConnectionMonitor
import kotlinx.coroutines.flow.MutableStateFlow

/** Stands in for the car host; a test sets [connected]. */
class FakeCarConnectionMonitor : CarConnectionMonitor {
    override val connected = MutableStateFlow(false)
}
