package io.music_assistant.client.api

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/** Pins `auth/authorization_url` against the server's api_command signature. */
class AuthorizationUrlRequestTest {
    @Test
    fun `a sign-in without a challenge sends the arguments of an older server only`() {
        val request = Request.Auth.authorizationUrl("homeassistant", "musicassistant://auth/callback")

        assertEquals(setOf("provider_id", "return_url"), request.args?.keys)
    }

    @Test
    fun `a sign-in with a challenge names where the browser returns to`() {
        val request = Request.Auth.authorizationUrl(
            "example",
            "musicassistant://auth/callback",
            codeChallenge = "challenge",
            redirectTarget = "server",
        )

        assertEquals(JsonPrimitive("challenge"), request.args?.get("code_challenge"))
        assertEquals(JsonPrimitive("S256"), request.args?.get("code_challenge_method"))
        assertEquals(JsonPrimitive("server"), request.args?.get("redirect_target"))
    }
}
