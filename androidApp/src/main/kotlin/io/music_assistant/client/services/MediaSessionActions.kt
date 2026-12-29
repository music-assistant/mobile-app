package io.music_assistant.client.services

/**
 * A custom action the media session can publish. Keep this Android-free so the
 * priority order below stays unit-testable.
 */
internal enum class SessionAction {
    SWITCH_PLAYER,
    FAVORITE,
    SHUFFLE,
    REPEAT,
    SEEK_BACK,
    SEEK_FORWARD,
    NEXT,
    PREVIOUS,
}

/** Session custom-action ids, part of the contract with the session callback. */
internal const val CUSTOM_ACTION_SEEK_BACK = "ACTION_SEEK_BACK"
internal const val CUSTOM_ACTION_SEEK_FORWARD = "ACTION_SEEK_FORWARD"
internal const val CUSTOM_ACTION_NEXT = "ACTION_NEXT"
internal const val CUSTOM_ACTION_PREVIOUS = "ACTION_PREVIOUS"

/** Where the session's controls are published. */
internal enum class MediaSurface {
    PHONE,
    CAR,
}

// Phone card keeps favorite ahead of shuffle so its 2-icon compact view is unchanged;
// Android Auto is always single-player (see SharedMediaSessionManager.sourcePlayerData)
// and never consumes this order.
private val QUEUE_ACTION_PRIORITY_SINGLE_PLAYER =
    listOf(SessionAction.SHUFFLE, SessionAction.FAVORITE, SessionAction.REPEAT)
private val QUEUE_ACTION_PRIORITY_MULTI_PLAYER =
    listOf(SessionAction.FAVORITE, SessionAction.SHUFFLE, SessionAction.REPEAT)

/**
 * Custom actions for [data], in render order. Publishes every supported action:
 * Android Auto overflows the extras, the phone card shows only the first two.
 *
 * Long-form content: the seek pair owns the leading slots, then track Next and
 * Previous as custom buttons. Standard Previous is the one omitted on multiple
 * players, because the switcher must not be pushed off the phone's four custom
 * slots (reviewer model, PR #1610).
 */
internal fun sessionActions(
    data: MediaNotificationData,
    surface: MediaSurface = MediaSurface.PHONE,
): List<SessionAction> = buildList {
    if (data.isLongFormContent) {
        if (surface == MediaSurface.CAR) {
            // Android Auto keeps its standard skip behavior; only the seek pair is custom.
            add(SessionAction.SEEK_BACK)
            add(SessionAction.SEEK_FORWARD)
            return@buildList
        }
        add(SessionAction.SEEK_BACK)
        add(SessionAction.SEEK_FORWARD)
        if (data.multiplePlayers) {
            add(SessionAction.SWITCH_PLAYER)
        }
        add(SessionAction.NEXT)
        if (!data.multiplePlayers) {
            add(SessionAction.PREVIOUS)
        }
    } else {
        if (data.multiplePlayers) {
            add(SessionAction.SWITCH_PLAYER)
        }
        val priority = if (data.multiplePlayers) {
            QUEUE_ACTION_PRIORITY_MULTI_PLAYER
        } else {
            QUEUE_ACTION_PRIORITY_SINGLE_PLAYER
        }
        addAll(priority.filter { data.supports(it) })
    }
}

internal fun MediaNotificationData.supports(action: SessionAction) = when (action) {
    SessionAction.FAVORITE -> isFavoritableTrack || isFavoritableStream
    SessionAction.SHUFFLE -> shuffleEnabled != null
    SessionAction.REPEAT -> repeatMode != null
    SessionAction.SWITCH_PLAYER -> multiplePlayers
    SessionAction.SEEK_BACK, SessionAction.SEEK_FORWARD -> isLongFormContent
    SessionAction.NEXT, SessionAction.PREVIOUS -> isLongFormContent
}

/**
 * Custom buttons the pre-API-33 media notification carries. SystemUI renders at
 * most 5 buttons there; with the standard Previous/Play/Next trio, only the first
 * two customs fit. Long-form keeps the seek pair leading, and the switcher wins
 * the right to those slots on multiple players (standard Previous is dropped from
 * the row instead — see [MediaNotificationManager]).
 */
internal fun notificationActions(data: MediaNotificationData): List<SessionAction> =
    if (data.isLongFormContent) {
        // Back first, then the switcher (so it survives the 2-custom budget), then forward.
        buildList {
            add(SessionAction.SEEK_BACK)
            if (data.multiplePlayers) add(SessionAction.SWITCH_PLAYER)
            add(SessionAction.SEEK_FORWARD)
        }
    } else {
        sessionActions(data).take(2)
    }

enum class NotificationLayout(val compactIndices: List<Int>) {
    STANDARD(listOf(0, 1, 2)),
    SEEK_PAIR(listOf(1, 2, 3)),
    ;

    /**
     * Buttons in display order for the pre-33 notification: position 2 must be
     * Play so the SEEK_PAIR compact view (positions 1, 2, 3) reads
     * Seek back / Play / Seek forward. [previous]/[next] are the standard
     * transport actions, [customs] the notification's custom list.
     */
    fun <T> order(
        previous: T?,
        playPause: T,
        next: T,
        customs: List<T>,
    ): List<T> {
        if (this == STANDARD) {
            previous?.let { return listOf(it, playPause, next) + customs }
            return listOf(playPause, next) + customs
        }
        // Seek-pair row: when the switcher needs a slot (multiple players), it takes
        // standard Previous's place at the front, and Seek back stays right after it.
        // Position 2 stays Play either way, so the compact view reads
        // Seek back / Play / Seek forward.
        val back = customs.first()
        val forward = customs.last()
        val middle = customs.drop(1).dropLast(1)
        return buildList {
            if (middle.isEmpty()) {
                previous?.let {
                    add(it)
                }
            }
            addAll(middle)
            add(back)
            add(playPause)
            add(forward)
            add(next)
        }
    }
}

internal fun notificationLayout(actions: List<SessionAction>): NotificationLayout =
    if (SessionAction.SEEK_BACK in actions && SessionAction.SEEK_FORWARD in actions) {
        NotificationLayout.SEEK_PAIR
    } else {
        NotificationLayout.STANDARD
    }
