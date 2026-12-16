package io.music_assistant.client.data.model.client

import io.music_assistant.client.data.model.server.PlayerState
import io.music_assistant.client.data.model.server.SleepTimerMode

/** The item or chapter end that the sleep timer waits for, null for a duration timer or no timer. */
val Player.sleepTimerEndMode: SleepTimerMode?
    get() = sleepTimerMode?.takeIf { it != SleepTimerMode.DURATION }

/**
 * The end-of-content modes to offer: only while the queue plays or is paused on an item with a
 * known duration, like `players/sleep_timer/set` needs. The chapter mode needs chapters.
 */
fun PlayerData.sleepTimerEndModes(): List<SleepTimerMode> {
    val item = queueInfo
        ?.takeUnless { it.ended }
        ?.takeIf { player.isPlaying || it.playbackState == PlayerState.PAUSED }
        ?.currentItem
        ?.track
        ?.takeIf { (it.duration ?: 0.0) > 0.0 }
        ?: return emptyList()
    return listOfNotNull(
        SleepTimerMode.END_OF_ITEM,
        SleepTimerMode.END_OF_CHAPTER.takeIf { item.navigationChapters() != null },
    )
}
