package io.music_assistant.client.data.model.client

/**
 * The wire-relevant sort types, in [:client] because the request surface and the server
 * sort DTOs ([io.music_assistant.client.data.model.server.ListSort]) need them. The field
 * table, the per-list defaults and the client-side comparators stay in :composeApp
 * (SortConfig.kt), with the domain models they sort.
 *
 * [serverKey] is the server 2.11 `sort_field` value, [legacyKey] the `order_by` key of older
 * servers. The random orders are absent on purpose: a paged list in a random order repeats items.
 */
enum class SortField(val serverKey: String, val displayName: String, val legacyKey: String = serverKey) {
    ORIGINAL("original", "Original"),
    NAME("sort_name", "Name"),
    EXACT_NAME("name", "Exact name"),
    DURATION("duration", "Duration"),
    DATE_ADDED("timestamp_added", "Date added"),
    DATE_MODIFIED("timestamp_modified", "Date modified"),
    DATE_FAVORITED("favorite_timestamp", "Date favorited"),
    LAST_PLAYED("last_played", "Last played"),
    PLAY_COUNT("play_count", "Play count"),
    YEAR("year", "Year"),
    POSITION("position", "Position"),
    ARTIST_NAME("artist_name", "Artist", legacyKey = "album_artist_name"),

    // Server 2.11 only: the album and playlist track listings (`LibrarySortRepository.trackListingMenu`).
    TRACK_NUMBER("track_number", "Track number"),
    ALBUM_NAME("album_name", "Album"),

    // Client-only: podcast episodes sort on the client.
    RELEASE_DATE("release_date", "Release date"),
    ;

    companion object {
        fun fromServerKey(key: String): SortField? = entries.firstOrNull { it.serverKey == key }
    }
}

data class SortOption(
    val field: SortField,
    val descending: Boolean = false,
) {
    fun toServerString(): String = if (descending) "${field.legacyKey}_desc" else field.legacyKey
}
