package io.music_assistant.client.ui.compose.common.items

import io.music_assistant.client.data.model.client.QueueOption
import io.music_assistant.client.settings.DefaultClickOption

/** Display mapping of a car action setting (no concrete item — reuses ItemAction.title()/icon()). */
fun DefaultClickOption.toItemAction(): ItemAction = when (this) {
    DefaultClickOption.PLAY_NOW -> ItemAction.Play(QueueOption.REPLACE)
    DefaultClickOption.INSERT_NEXT_AND_PLAY -> ItemAction.Play(QueueOption.PLAY)
    DefaultClickOption.INSERT_NEXT -> ItemAction.Play(QueueOption.NEXT)
    DefaultClickOption.ADD_TO_QUEUE -> ItemAction.Play(QueueOption.ADD)
    DefaultClickOption.START_ENDLESS_MIX -> ItemAction.StartEndlessMix
    DefaultClickOption.PLAY_FROM_HERE -> ItemAction.PlayFromHere
    DefaultClickOption.PLAY_SHUFFLED -> ItemAction.PlayShuffled
}
