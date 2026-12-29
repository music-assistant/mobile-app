package io.music_assistant.client.api

import io.music_assistant.client.data.model.client.MediaType
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/** Pins the wire shape of the commands that clear a favorite against the server's api_command signatures. */
class FavoriteRequestTest {
    @Test
    fun setFavoriteNullClearsByUri() {
        val request = Request.Library.setFavorite(itemUri = "spotify://track/abc", favorite = null)

        assertEquals("music/favorites/set_item", request.command)
        assertEquals(JsonPrimitive("spotify://track/abc"), request.args?.get("item"))
        assertEquals(JsonNull, request.args?.get("favorite"))
        assertEquals(setOf("item", "favorite"), request.args?.keys)
    }

    @Test
    fun libraryItemLooksUpByProviderItem() {
        val request = Request.Library.libraryItem(MediaType.TRACK, "abc", "spotify--1")

        assertEquals("music/get_library_item", request.command)
        assertEquals(JsonPrimitive("track"), request.args?.get("media_type"))
        assertEquals(JsonPrimitive("abc"), request.args?.get("item_id"))
        assertEquals(JsonPrimitive("spotify--1"), request.args?.get("provider_instance_id_or_domain"))
        assertEquals(setOf("media_type", "item_id", "provider_instance_id_or_domain"), request.args?.keys)
    }
}
