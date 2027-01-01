package io.music_assistant.client.data

import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.model.client.items.AppMediaItem
import io.music_assistant.client.data.model.server.ServerMediaItem
import kotlinx.serialization.json.JsonNull

/** What clearing the like or dislike of an item takes. */
internal sealed interface FavoriteClear {
    /** Send [request] to the server. */
    data class Send(val request: Request) : FavoriteClear

    /** The server holds no favorite for the item: only the heart goes off. */
    data object NothingStored : FavoriteClear

    /** Nothing can be cleared now: the item has no URI, or the library lookup failed. */
    data object Unavailable : FavoriteClear
}

/**
 * How to clear the like or dislike of [item].
 *
 * @param dislikeSupported True on a server that records dislikes (2.11 and newer).
 * @param sendRequest Sends the library lookup that an older server needs for a provider item.
 */
internal suspend fun favoriteClear(
    item: AppMediaItem,
    dislikeSupported: Boolean,
    sendRequest: suspend (Request) -> Result<Answer>,
): FavoriteClear {
    if (dislikeSupported) {
        return item.mediaUri?.let { FavoriteClear.Send(Request.Library.setFavorite(it, null)) }
            ?: FavoriteClear.Unavailable
    }
    // an older server clears a favorite only by its library id, which a provider item does not carry
    if (item.isLibraryItem) return FavoriteClear.Send(Request.Library.removeFavorite(item.itemId, item.mediaType))
    val answer = sendRequest(Request.Library.libraryItem(item.mediaType, item.itemId, item.provider))
        .getOrNull()?.takeUnless { it.isError }
        ?: return FavoriteClear.Unavailable
    if (answer.result == null || answer.result is JsonNull) return FavoriteClear.NothingStored
    val libraryItemId = answer.resultAs<ServerMediaItem>()?.itemId ?: return FavoriteClear.Unavailable
    return FavoriteClear.Send(Request.Library.removeFavorite(libraryItemId, item.mediaType))
}
