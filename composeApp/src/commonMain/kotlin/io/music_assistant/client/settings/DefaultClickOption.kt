package io.music_assistant.client.settings

import io.music_assistant.client.data.model.client.ItemKind

/**
 * User-chosen Android Auto / CarPlay action: the tap action of a playable kind, or a bulk action
 * of a browsable kind (see CarActionPrefs.kt). Pure preference value (no UI deps) — UI mapping
 * lives in DefaultClickActionUi.kt.
 */
enum class DefaultClickOption {
    PLAY_NOW,
    INSERT_NEXT_AND_PLAY,
    INSERT_NEXT,
    ADD_TO_QUEUE,
    START_ENDLESS_MIX,
    PLAY_FROM_HERE,
    PLAY_SHUFFLED,
    ;

    /** Whether this action is ever meaningful for [kind]. */
    fun appliesTo(kind: ItemKind): Boolean = when (this) {
        START_ENDLESS_MIX -> kind in setOf(
            ItemKind.TRACK,
            ItemKind.ALBUM,
            ItemKind.ARTIST,
            ItemKind.PLAYLIST,
        )

        // Containers with an order worth shuffling. A podcast or an audiobook is heard in order.
        PLAY_SHUFFLED -> kind in setOf(ItemKind.ALBUM, ItemKind.ARTIST, ItemKind.PLAYLIST)

        else -> true
    }
}
