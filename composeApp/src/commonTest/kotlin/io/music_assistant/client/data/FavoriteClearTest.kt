package io.music_assistant.client.data

import io.music_assistant.client.api.Answer
import io.music_assistant.client.api.Request
import io.music_assistant.client.data.model.client.testTrack
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * [favoriteClear]: a server with dislikes clears by URI; an older one clears by library id, which
 * a provider item gets from a lookup. No library item means nothing to clear on the server, and a
 * failed lookup clears nothing.
 */
class FavoriteClearTest {
    private val providerTrack = testTrack().copy(itemId = "abc", provider = "spotify--1", uri = "spotify://track/abc")
    private val libraryTrack = testTrack().copy(itemId = "42", provider = "library", uri = "library://track/42")
    private val sent = mutableListOf<Request>()

    private fun answering(result: Result<Answer>): suspend (Request) -> Result<Answer> = { request ->
        sent += request
        result
    }

    private fun answer(json: String) = Answer(Json.parseToJsonElement(json) as JsonObject)

    private fun assertRemovesById(clear: FavoriteClear, libraryItemId: String) {
        val request = assertIs<FavoriteClear.Send>(clear).request
        assertEquals("music/favorites/remove_item", request.command)
        assertEquals(JsonPrimitive(libraryItemId), request.args?.get("library_item_id"))
        assertEquals(JsonPrimitive("track"), request.args?.get("media_type"))
    }

    @Test
    fun aServerWithDislikesClearsByUriWithoutALookup() = runTest {
        val clear = favoriteClear(providerTrack, dislikeSupported = true, answering(Result.success(answer("{}"))))

        val request = assertIs<FavoriteClear.Send>(clear).request
        assertEquals("music/favorites/set_item", request.command)
        assertEquals(JsonPrimitive("spotify://track/abc"), request.args?.get("item"))
        assertEquals(JsonNull, request.args?.get("favorite"))
        assertTrue(sent.isEmpty())
    }

    @Test
    fun aServerWithDislikesCannotClearAnItemWithoutAUri() = runTest {
        val clear = favoriteClear(
            providerTrack.copy(uri = null),
            dislikeSupported = true,
            answering(Result.success(answer("{}"))),
        )

        assertEquals(FavoriteClear.Unavailable, clear)
    }

    @Test
    fun anOlderServerClearsALibraryItemByItsOwnId() = runTest {
        val clear = favoriteClear(libraryTrack, dislikeSupported = false, answering(Result.success(answer("{}"))))

        assertRemovesById(clear, "42")
        assertTrue(sent.isEmpty())
    }

    @Test
    fun anOlderServerClearsAProviderItemByTheLibraryIdItLooksUp() = runTest {
        val libraryItem = """{"result":{"item_id":"42","provider":"library","name":"Track","media_type":"track"}}"""

        val clear = favoriteClear(
            providerTrack,
            dislikeSupported = false,
            answering(Result.success(answer(libraryItem))),
        )

        assertRemovesById(clear, "42")
        assertEquals(listOf("music/get_library_item"), sent.map { it.command })
        assertEquals(JsonPrimitive("abc"), sent.single().args?.get("item_id"))
        assertEquals(JsonPrimitive("spotify--1"), sent.single().args?.get("provider_instance_id_or_domain"))
    }

    @Test
    fun anOlderServerWithoutALibraryItemHasNothingToClear() = runTest {
        val clear = favoriteClear(
            providerTrack,
            dislikeSupported = false,
            answering(Result.success(answer("""{"result":null}"""))),
        )

        assertEquals(FavoriteClear.NothingStored, clear)
    }

    @Test
    fun aFailedLookupClearsNothing() = runTest {
        val lost = favoriteClear(
            providerTrack,
            dislikeSupported = false,
            answering(Result.failure(IllegalStateException("lost"))),
        )
        val refused = favoriteClear(
            providerTrack,
            dislikeSupported = false,
            answering(Result.success(answer("""{"error_code":999}"""))),
        )

        assertEquals(FavoriteClear.Unavailable, lost)
        assertEquals(FavoriteClear.Unavailable, refused)
    }
}
