package io.music_assistant.client.data.model.client

/**
 * Item types that get their own Android Auto / CarPlay action: a tap action for a playable kind
 * (track/radio/podcast-episode/audiobook), bulk actions for a browsable kind (album/artist/…).
 * Used as the preference key of the car settings.
 */
enum class ItemKind { TRACK, RADIO, PODCAST_EPISODE, ALBUM, ARTIST, PLAYLIST, PODCAST, AUDIOBOOK }

/** Maps a server media type onto its customizable kind, or null for non-customizable types. */
fun MediaType.toItemKind(): ItemKind? = when (this) {
    MediaType.TRACK -> ItemKind.TRACK
    MediaType.RADIO -> ItemKind.RADIO
    MediaType.PODCAST_EPISODE -> ItemKind.PODCAST_EPISODE
    MediaType.ALBUM -> ItemKind.ALBUM
    MediaType.ARTIST -> ItemKind.ARTIST
    MediaType.PLAYLIST -> ItemKind.PLAYLIST
    MediaType.PODCAST -> ItemKind.PODCAST
    MediaType.AUDIOBOOK -> ItemKind.AUDIOBOOK
    else -> null
}
