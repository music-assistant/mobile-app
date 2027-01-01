package io.music_assistant.client.ui.compose.common.items

import androidx.compose.runtime.compositionLocalOf
import io.music_assistant.client.data.TapSettings
import io.music_assistant.client.data.model.client.ClickContext
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.client.items.Track
import io.music_assistant.client.data.play.PlayMode

/** The container page that the list items below are shown on; null on any other list. */
val LocalClickContext = compositionLocalOf<ClickContext?> { null }

/** What a tap on a list item does. */
sealed interface TapAction {
    /** Plays the item with [mode]. */
    data class Play(val mode: PlayMode) : TapAction

    /** Opens the item page. */
    data object Open : TapAction
}

/**
 * What a tap on [item] does in a list on a [context] page, following the [TapSettings]. Null for
 * an item type without a click action: the list keeps its own tap. An item that cannot play opens.
 * A play leaves the queue option to the server, which applies its default.
 */
fun TapSettings.tapActionFor(item: AppMediaItem, context: ClickContext?): TapAction? {
    val plays = playsOnTap(item.mediaType) ?: return null
    if (!plays || !item.isPlayable) return TapAction.Open
    val fromHere = item is Track && when (context) {
        ClickContext.ALBUM -> playActions.albumTrackPlaysFromHere
        ClickContext.PLAYLIST -> playActions.playlistTrackPlaysFromHere
        ClickContext.PODCAST, null -> false
    }
    return TapAction.Play(PlayMode(option = null, fromHereInParent = fromHere))
}
