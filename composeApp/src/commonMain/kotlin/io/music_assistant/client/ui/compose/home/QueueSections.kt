package io.music_assistant.client.ui.compose.home

import io.music_assistant.client.data.model.client.AutoplayState
import io.music_assistant.client.data.model.client.MediaType
import io.music_assistant.client.data.model.client.QueueInfo
import io.music_assistant.client.data.model.client.QueueItems
import io.music_assistant.client.data.model.client.items.AppMediaItem

/*
 * The sections of a sparsely loaded queue: what the user picked to play, then what Autoplay
 * added behind it. The server keeps the items that the user adds in front of the Autoplay
 * items, so these form the tail of the queue.
 */

/**
 * The queue index that the sections count from: the current item, -1 before the first item,
 * and the length of the queue after it ended (so an ended queue has no upcoming items).
 */
internal val QueueInfo.sectionIndex: Int
    get() = if (ended) itemCount ?: 0 else currentIndex ?: -1

/**
 * The queue index of the first upcoming item that Autoplay added, or [QueueItems.itemCount]
 * when none is loaded. An item counts only when the item in front of it is known too (the
 * current item or a loaded item of the user), so a section never opens in the middle of an
 * Autoplay run whose start is not loaded yet.
 */
internal fun QueueItems.autoplaySectionStart(sectionIndex: Int): Int =
    indices.asSequence()
        .filter { it > sectionIndex && this[it]?.addedByAutoplay == true }
        .filter { it - 1 == sectionIndex || this[it - 1]?.addedByAutoplay == false }
        .minOrNull() ?: itemCount

/**
 * The distinct containers (album, playlist, ...) that the current item and the loaded
 * upcoming items of the user were played from, in queue order. [current] is null after the
 * queue ended.
 */
internal fun QueueItems.playingFrom(current: AppMediaItem?, sectionIndex: Int, autoplayStart: Int): List<AppMediaItem> {
    val upcoming = indices.filter { it in (sectionIndex + 1)..<autoplayStart }.sorted().mapNotNull { this[it]?.origin }
    return (listOfNotNull(current) + upcoming).distinctBy { it.uri ?: it.itemId }
}

/** The line at the end of the queue list: what happens when the queue runs out. */
internal enum class QueueEndNote { ENDLESS_MIX, AUTOPLAY_ON, AUTOPLAY_OFF, AUTOPLAY_REPEAT_LOCKED }

/**
 * The end note of a queue, or null for none. Autoplay does not follow a live stream, and
 * queued Autoplay items already say with their own section that the queue keeps playing.
 */
internal fun queueEndNote(state: AutoplayState?, playsLiveStream: Boolean, hasAutoplayItems: Boolean): QueueEndNote? =
    when {
        state == AutoplayState.ENDLESS_MIX -> QueueEndNote.ENDLESS_MIX
        state == null || playsLiveStream -> null
        state == AutoplayState.REPEAT_LOCKED -> QueueEndNote.AUTOPLAY_REPEAT_LOCKED
        state == AutoplayState.OFF -> QueueEndNote.AUTOPLAY_OFF
        else -> QueueEndNote.AUTOPLAY_ON.takeUnless { hasAutoplayItems }
    }

/** A radio station or a live input never ends, so Autoplay does not apply to it. */
internal val QueueInfo.playsLiveStream: Boolean
    get() = (currentItem?.track as? AppMediaItem)?.mediaType.let { it == MediaType.RADIO || it == MediaType.AUDIO_SOURCE }
