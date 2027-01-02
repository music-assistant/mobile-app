package io.music_assistant.client.data

import co.touchlab.kermit.Logger
import io.music_assistant.client.api.Request
import io.music_assistant.client.api.ServiceClient
import io.music_assistant.client.data.model.client.RowsConfig
import io.music_assistant.client.data.model.server.ServerUserPreferences
import io.music_assistant.client.utils.mapState
import io.music_assistant.client.utils.myJson
import io.music_assistant.client.utils.resultAs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * Server-synced user preferences from `auth/me`, shared by every surface and by the web
 * frontend. An absent field keeps the documented server default.
 *
 * `auth/user/update` replaces the whole object and the server sends no change event, so the
 * raw object is kept and every write is a read-modify-write of one key. One mutex orders the
 * reads and the writes, so a refresh cannot overtake a write. A change from another client
 * between the read and the write is lost; the server offers no way to prevent that.
 */
@OptIn(ExperimentalAtomicApi::class)
class UserPreferences(private val apiClient: ServiceClient) {
    private val mutex = Mutex()

    // Bumped by [clear]: a fetch or a write that started for the previous server is dropped.
    private val generation = AtomicInt(0)

    private val raw = MutableStateFlow(JsonObject(emptyMap()))
    private val _playerFilter = MutableStateFlow(emptySet<String>())
    private val _preferences = MutableStateFlow(ServerUserPreferences())

    /** Reactive view of the whole preference set. */
    val preferences: StateFlow<ServerUserPreferences> = _preferences

    /** Chapter-based progress and navigation; the server default is on. */
    val chapterProgressEnabled: Flow<Boolean> =
        _preferences.map { it.chapterProgressEnabled }.distinctUntilChanged()

    /** Synchronous read for command-path call sites. */
    val isChapterProgressEnabled: Boolean get() = _preferences.value.chapterProgressEnabled

    /** Recent search terms, newest first. The web frontend shares the list. */
    val recentSearches: StateFlow<List<String>> = raw.mapState { it[RECENT_SEARCHES].strings() }

    /** The `providers` of a search: "library" and provider ids. Empty searches all. The web shares it. */
    val searchSources: StateFlow<List<String>> = raw.mapState { it[SEARCH_SOURCES].strings() }

    /** What a tap does per media type: the user's choice, else its default. The web frontend shares them. */
    val clickActions: StateFlow<Map<ClickActionPreference, ClickAction>> = raw.mapState { preferences ->
        ClickActionPreference.entries.associateWith {
            ClickAction.fromValue((preferences[it.key] as? JsonPrimitive)?.content) ?: it.default
        }
    }

    /** The Discover layout. The web frontend shares it. */
    val discoverRows: StateFlow<RowsConfig> = rowsConfig(RowsConfig.DISCOVER_KEY)

    /** Whether a player that is grouped with another player is listed; off by default. The web frontend shares it. */
    val showGroupedPlayers: StateFlow<Boolean> =
        raw.mapState { (it[SHOW_GROUPED_PLAYERS] as? JsonPrimitive)?.booleanOrNull == true }

    /**
     * The release types of each discography row of the artist page, by row id, as the server
     * stores them. A value that is not a list is empty. The web frontend shares it.
     */
    val artistDiscographyTypes: StateFlow<Map<String, List<String>>> = raw.mapState { preferences ->
        (preferences[ARTIST_DISCOGRAPHY_TYPES] as? JsonObject).orEmpty().mapValues { (_, types) -> types.strings() }
    }

    /**
     * The source the user chose for each row of the artist page, by row id: `all`, `library` or a
     * provider instance id. A row without an entry follows its default. The web frontend shares it.
     */
    val artistRowSources: StateFlow<Map<String, String>> = raw.mapState { preferences ->
        (preferences[ARTIST_ROW_SOURCES] as? JsonObject).orEmpty()
            .mapNotNull { (row, source) -> (source as? JsonPrimitive)?.takeIf { it.isString }?.let { row to it.content } }
            .toMap()
    }

    /** The row layout under [key], empty when unset or invalid. The web frontend shares it. */
    fun rowsConfig(key: String): StateFlow<RowsConfig> = raw.mapState { it[key].rowsConfig() ?: RowsConfig() }

    /**
     * The `player_filter` of the user: the ids of the players to list, empty for all. The server
     * applies it for a user without full access; for an admin it is a list filter only, like in
     * the web frontend. It is a user field, not a preference, and nothing here writes it.
     */
    val playerFilter: StateFlow<Set<String>> = _playerFilter

    /** Fetches `auth/me`; a failed fetch keeps the current values. */
    suspend fun refresh() {
        val started = generation.load()
        mutex.withLock { fetch(started)?.let { cache(it, started) } }
    }

    /**
     * Sets [key] to what [change] makes of its current server value. A null result, or the
     * same value, writes nothing. Says whether the server holds the result. A failed fetch
     * writes nothing, because the write would replace the object with what this client has.
     */
    suspend fun update(key: String, change: (JsonElement?) -> JsonElement?): Boolean =
        updateAll(key) { current -> change(current[key])?.let { JsonObject(current + (key to it)) } }

    /**
     * Sets the whole object to what [change] makes of its current server value, for a write of
     * more than one key. [what] names the keys in the log. The rules of [update] apply.
     */
    private suspend fun updateAll(what: String, change: (JsonObject) -> JsonObject?): Boolean {
        val started = generation.load()
        return mutex.withLock {
            val current = fetch(started) ?: return@withLock false.also {
                log.w { "Not saving $what: preferences could not be read" }
            }
            cache(current, started)
            val next = change(current)
            if (next == null || next == current) return@withLock true
            // Shown while the write is on its way; a failed write puts the server state back.
            cache(next, started)
            val saved = apiClient.sendRequest(Request.Auth.updatePreferences(next))
                .resultAs<JsonObject>()
                ?.preferences()
            cache(saved ?: current, started)
            (saved != null).also { if (!it) log.w { "Server did not save $what" } }
        }
    }

    /** Puts [term] first in [recentSearches], with the rules of the web frontend. */
    suspend fun addRecentSearch(term: String): Boolean =
        update(RECENT_SEARCHES) { current ->
            withRecentSearch(current.strings(), term)
                ?.let { recents -> JsonArray(recents.map(::JsonPrimitive)) }
        }

    /** Takes [term], whatever its capitals, out of [recentSearches]. */
    suspend fun removeRecentSearch(term: String): Boolean =
        update(RECENT_SEARCHES) { current ->
            JsonArray(withoutRecentSearch(current.strings(), term).map(::JsonPrimitive))
        }

    suspend fun setSearchSources(sources: List<String>): Boolean =
        update(SEARCH_SOURCES) { JsonArray(sources.map(::JsonPrimitive)) }

    /** Sets [chapterProgressEnabled]. The web frontend shares the preference. */
    suspend fun setChapterProgress(enabled: Boolean): Boolean =
        update(CHAPTER_PROGRESS) { JsonPrimitive(enabled) }

    /** Sets what a tap on an item of the type of [preference] does. The web frontend shares it. */
    suspend fun setClickAction(preference: ClickActionPreference, action: ClickAction): Boolean =
        update(preference.key) { JsonPrimitive(action.value) }

    /**
     * Sets the row layout under [key] to what [edit] makes of the server value, null when the
     * server has none. [edit] runs on the value just read, so a change from the web is kept.
     */
    suspend fun editRowsConfig(key: String, edit: (RowsConfig?) -> RowsConfig?): Boolean =
        update(key) { current -> edit(current.rowsConfig())?.toJson() }

    /** Sets the source of the artist page row [row] in [artistRowSources]; null removes it, so the row follows its default. */
    suspend fun setArtistRowSource(row: String, source: String?): Boolean =
        update(ARTIST_ROW_SOURCES) { current ->
            val sources = (current as? JsonObject).orEmpty()
            JsonObject(source?.let { sources + (row to JsonPrimitive(it)) } ?: (sources - row))
        }

    /**
     * Sets the release types of the discography row [row] in [artistDiscographyTypes] to what
     * [edit] makes of its saved types. [edit] runs on the value just read, so quick changes add up.
     */
    suspend fun editArtistDiscographyTypes(row: String, edit: (List<String>) -> List<String>): Boolean =
        update(ARTIST_DISCOGRAPHY_TYPES) { current ->
            val types = (current as? JsonObject).orEmpty()
            JsonObject(types + (row to JsonArray(edit(types[row].strings()).map(::JsonPrimitive))))
        }

    /**
     * Clears every artist page preference: the row layout, the row sources and the discography
     * types, in one write, like the "Reset to default" of the web frontend.
     */
    suspend fun resetArtistRows(): Boolean =
        updateAll("the artist rows") { current ->
            JsonObject(
                current + mapOf(
                    RowsConfig.ARTIST_KEY to RowsConfig().toJson(),
                    ARTIST_ROW_SOURCES to JsonObject(emptyMap()),
                    ARTIST_DISCOGRAPHY_TYPES to JsonNull,
                ),
            )
        }

    /** Sets [showGroupedPlayers]. The web frontend shares the preference. */
    suspend fun setShowGroupedPlayers(show: Boolean): Boolean =
        update(SHOW_GROUPED_PLAYERS) { JsonPrimitive(show) }

    /** Drops cached values so the next server does not inherit them. */
    fun clear() {
        generation.addAndFetch(1)
        raw.value = JsonObject(emptyMap())
        _playerFilter.value = emptySet()
        _preferences.value = ServerUserPreferences()
    }

    private suspend fun fetch(started: Int): JsonObject? =
        apiClient.sendRequest(Request.Auth.me()).resultAs<JsonObject>()?.let { user ->
            if (generation.load() == started) _playerFilter.value = user["player_filter"].strings().toSet()
            user.preferences()
        }

    private fun cache(preferences: JsonObject, started: Int) {
        if (generation.load() != started) return
        raw.value = preferences
        try {
            _preferences.value = myJson.decodeFromJsonElement<ServerUserPreferences>(preferences)
        } catch (e: SerializationException) {
            log.w(e) { "Keeping the typed preferences: the server set does not decode" }
        }
    }

    companion object {
        const val RECENT_SEARCHES = "search.recent"
        const val SEARCH_SOURCES = "search.sources"
        const val CHAPTER_PROGRESS = "audiobook_chapter_progress"
        const val SHOW_GROUPED_PLAYERS = "playerSelect.showGroupedPlayers"
        const val ARTIST_DISCOGRAPHY_TYPES = "artist.discographyTypes"
        const val ARTIST_ROW_SOURCES = "artist.rowSources"
        const val MAX_RECENT_SEARCHES = 5
        const val MIN_RECENT_SEARCH_LENGTH = 2

        private val log = Logger.withTag("UserPreferences")

        /**
         * [term], trimmed, first in [recents], without its other spellings in a different case,
         * cut to [MAX_RECENT_SEARCHES]. Null for a term shorter than [MIN_RECENT_SEARCH_LENGTH].
         */
        fun withRecentSearch(recents: List<String>, term: String): List<String>? =
            term.trim().takeIf { it.length >= MIN_RECENT_SEARCH_LENGTH }?.let { trimmed ->
                (listOf(trimmed) + withoutRecentSearch(recents, trimmed))
                    .take(MAX_RECENT_SEARCHES)
            }

        /** [recents] without [term] and its other spellings in a different case. */
        fun withoutRecentSearch(recents: List<String>, term: String): List<String> =
            recents.filterNot { it.equals(term, ignoreCase = true) }

        // A user answer always holds a preference object; a user without one has an empty
        // object. No user (an error answer) is null, so nothing gets written over it.
        private fun JsonObject.preferences(): JsonObject = this["preferences"] as? JsonObject ?: JsonObject(emptyMap())

        // Like the web: a value that is not an object is no layout, a field that is not a list is empty.
        private fun JsonElement?.rowsConfig(): RowsConfig? = (this as? JsonObject)?.let {
            RowsConfig(hidden = it["hidden"].strings(), shown = it["shown"].strings(), order = it["order"].strings())
        }

        // The web stores all three lists.
        private fun RowsConfig.toJson() = JsonObject(
            mapOf("hidden" to hidden, "shown" to shown, "order" to order)
                .mapValues { (_, ids) -> JsonArray(ids.map(::JsonPrimitive)) },
        )

        private fun JsonElement?.strings(): List<String> =
            (this as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }
    }
}
