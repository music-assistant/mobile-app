package io.music_assistant.client.data.model.client

data class Queue(
    val info: QueueInfo,
    /** The loaded pages of the queue. `QueueItemsStore` owns them; the rows name only what it loaded. */
    val items: QueueItems,
)
