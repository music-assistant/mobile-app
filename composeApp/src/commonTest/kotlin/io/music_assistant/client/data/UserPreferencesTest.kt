package io.music_assistant.client.data

import io.music_assistant.client.data.UserPreferences.Companion.RECENT_SEARCHES
import io.music_assistant.client.data.UserPreferences.Companion.withRecentSearch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UserPreferencesTest {
    private fun recents(vararg terms: String) = JsonArray(terms.map(::JsonPrimitive))

    @Test
    fun `a write changes its own key on the latest server object and keeps the other keys`() = runTest {
        val client = FakePreferencesClient(buildJsonObject { put("sidebar.shortcuts", recents("a")) })
        val preferences = UserPreferences(client).apply { refresh() }
        // The web writes after this client read the object.
        client.serverPreferences = buildJsonObject {
            put("sidebar.shortcuts", recents("a", "b"))
            put("audiobook_chapter_progress", false)
            put(RECENT_SEARCHES, recents("web"))
        }

        assertTrue(preferences.addRecentSearch("jazz"))

        assertEquals(
            buildJsonObject {
                put("sidebar.shortcuts", recents("a", "b"))
                put("audiobook_chapter_progress", false)
                put(RECENT_SEARCHES, recents("jazz", "web"))
            },
            client.updates.single(),
        )
        assertEquals(listOf("jazz", "web"), preferences.recentSearches.value)
        assertFalse(preferences.isChapterProgressEnabled)
    }

    @Test
    fun `the player filter comes from the user and goes with clear`() = runTest {
        val client = FakePreferencesClient().apply { playerFilter = listOf("kitchen", "bedroom") }
        val preferences = UserPreferences(client).apply { refresh() }

        assertEquals(setOf("kitchen", "bedroom"), preferences.playerFilter.value)

        client.failFetch = true
        preferences.refresh()
        assertEquals(setOf("kitchen", "bedroom"), preferences.playerFilter.value)

        preferences.clear()
        assertEquals(emptySet(), preferences.playerFilter.value)
    }

    @Test
    fun `nothing is written when the preferences cannot be read`() = runTest {
        val client = FakePreferencesClient(buildJsonObject { put("theme", "dark") }).apply { failFetch = true }
        val preferences = UserPreferences(client)

        assertFalse(preferences.addRecentSearch("jazz"))

        assertTrue(client.updates.isEmpty())
        assertEquals(emptyList(), preferences.recentSearches.value)
    }

    @Test
    fun `a rejected write puts the server state back`() = runTest {
        val client = FakePreferencesClient(buildJsonObject { put(RECENT_SEARCHES, recents("rock")) })
            .apply { rejectUpdate = true }
        val preferences = UserPreferences(client)

        assertFalse(preferences.addRecentSearch("jazz"))

        assertEquals(listOf("rock"), preferences.recentSearches.value)
    }

    @Test
    fun `an unchanged value is not written`() = runTest {
        val client = FakePreferencesClient(buildJsonObject { put(RECENT_SEARCHES, recents("jazz", "rock")) })
        val preferences = UserPreferences(client)

        assertTrue(preferences.addRecentSearch(" jazz "))

        assertTrue(client.updates.isEmpty())
    }

    @Test
    fun `a removed recent search goes in any spelling and keeps the other searches and keys`() = runTest {
        val client = FakePreferencesClient(
            buildJsonObject {
                put("theme", "dark")
                put(RECENT_SEARCHES, recents("rock", "JAZZ", "jazz fusion"))
            },
        )
        val preferences = UserPreferences(client)

        assertTrue(preferences.removeRecentSearch("jazz"))

        assertEquals(
            buildJsonObject {
                put("theme", "dark")
                put(RECENT_SEARCHES, recents("rock", "jazz fusion"))
            },
            client.updates.single(),
        )
        assertEquals(listOf("rock", "jazz fusion"), preferences.recentSearches.value)
    }

    @Test
    fun `a write that started for the previous server does not reach the cache`() = runTest {
        val client = FakePreferencesClient()
        val preferences = UserPreferences(client)
        client.onUpdate = { preferences.clear() }

        preferences.addRecentSearch("jazz")

        assertEquals(emptyList(), preferences.recentSearches.value)
    }

    @Test
    fun `a click action is the choice of the user or else the default of its type`() = runTest {
        val client = FakePreferencesClient(
            buildJsonObject {
                put("click_action_album", "play")
                put("click_action_track", "browse")
                put("click_action_radio", "shuffle")
                put("click_action_genre", true)
            },
        )
        val preferences = UserPreferences(client)
        assertEquals(ClickActionPreference.entries.associateWith { it.default }, preferences.clickActions.value)

        preferences.refresh()

        assertEquals(
            mapOf(
                ClickActionPreference.ARTIST to ClickAction.BROWSE,
                ClickActionPreference.ALBUM to ClickAction.PLAY,
                ClickActionPreference.PLAYLIST to ClickAction.BROWSE,
                ClickActionPreference.GENRE to ClickAction.BROWSE,
                ClickActionPreference.TRACK to ClickAction.BROWSE,
                ClickActionPreference.RADIO to ClickAction.PLAY,
                ClickActionPreference.PODCAST_EPISODE to ClickAction.PLAY,
            ),
            preferences.clickActions.value,
        )
    }

    @Test
    fun `a click action is saved under its key and keeps the other keys`() = runTest {
        val client = FakePreferencesClient(buildJsonObject { put("click_action_album", "play") })
        val preferences = UserPreferences(client)

        assertTrue(preferences.setClickAction(ClickActionPreference.PODCAST_EPISODE, ClickAction.BROWSE))

        assertEquals(
            buildJsonObject {
                put("click_action_album", "play")
                put("click_action_podcast_episode", "browse")
            },
            client.updates.single(),
        )
        assertEquals(ClickAction.BROWSE, preferences.clickActions.value[ClickActionPreference.PODCAST_EPISODE])
    }

    @Test
    fun `grouped players are off without the key and on for a stored true`() = runTest {
        val client = FakePreferencesClient()
        val preferences = UserPreferences(client).apply { refresh() }
        assertFalse(preferences.showGroupedPlayers.value)

        client.serverPreferences = buildJsonObject { put("playerSelect.showGroupedPlayers", true) }
        preferences.refresh()

        assertTrue(preferences.showGroupedPlayers.value)
    }

    @Test
    fun `the grouped players option is saved under its key and keeps the other keys`() = runTest {
        val client = FakePreferencesClient(buildJsonObject { put("click_action_album", "play") })
        val preferences = UserPreferences(client)

        assertTrue(preferences.setShowGroupedPlayers(true))

        assertEquals(
            buildJsonObject {
                put("click_action_album", "play")
                put("playerSelect.showGroupedPlayers", true)
            },
            client.updates.single(),
        )
        assertTrue(preferences.showGroupedPlayers.value)
    }

    @Test
    fun `an artist row source is saved and removed under its row and keeps the other rows`() = runTest {
        val client = FakePreferencesClient(
            buildJsonObject { put("artist.rowSources", buildJsonObject { put("top_tracks", "all") }) },
        )
        val preferences = UserPreferences(client)

        assertTrue(preferences.setArtistRowSource("albums", "library"))
        assertEquals(mapOf("top_tracks" to "all", "albums" to "library"), preferences.artistRowSources.value)

        assertTrue(preferences.setArtistRowSource("top_tracks", null))
        assertEquals(mapOf("albums" to "library"), preferences.artistRowSources.value)
        assertEquals(2, client.updates.size)
    }

    @Test
    fun `an artist row source that is not a string is ignored`() = runTest {
        val client = FakePreferencesClient(
            buildJsonObject {
                put(
                    "artist.rowSources",
                    buildJsonObject {
                        put("albums", 1)
                        put("singles_eps", "spotify--a")
                    },
                )
            },
        )
        val preferences = UserPreferences(client).apply { refresh() }

        assertEquals(mapOf("singles_eps" to "spotify--a"), preferences.artistRowSources.value)
    }

    @Test
    fun `a recent search goes first trimmed without its other spellings`() {
        assertEquals(listOf("Jazz", "rock"), withRecentSearch(listOf("rock", "jazz"), "  Jazz "))
    }

    @Test
    fun `recent searches keep the five newest`() {
        assertEquals(
            listOf("f", "a", "b", "c", "d").map { it.repeat(2) },
            withRecentSearch(listOf("a", "b", "c", "d", "e").map { it.repeat(2) }, "ff"),
        )
    }

    @Test
    fun `a term shorter than two characters is not a recent search`() {
        assertNull(withRecentSearch(listOf("rock"), " j "))
    }
}
