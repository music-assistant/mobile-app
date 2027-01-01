package io.music_assistant.client.data.model.server

import io.music_assistant.client.data.factory.MediaItemFactory
import io.music_assistant.client.data.factory.QueueFactory
import io.music_assistant.client.utils.myJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Pins the mapping of the server's queue `state`, which gates the end-of-content sleep timer. */
class QueueStateMappingTest {
    private val queueFactory = QueueFactory(MediaItemFactory(StubServiceClient()))

    private fun queue(json: String) = queueFactory.create(myJson.decodeFromString<ServerQueue>(json))

    @Test
    fun aPausedQueueMapsItsState() {
        assertEquals(PlayerState.PAUSED, queue("""{"queue_id":"q1","state":"paused"}""").playbackState)
    }

    @Test
    fun aMissingOrUnknownStateIsNull() {
        assertNull(queue("""{"queue_id":"q1"}""").playbackState)
        assertNull(queue("""{"queue_id":"q1","state":"buffering"}""").playbackState)
    }
}
