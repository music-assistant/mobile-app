package io.music_assistant.client.api

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tests [executeLoginRequest] (used by credential and join-code login) through response parsing. */
class LoginExchangeTest {
    private fun answer(rawJson: String): Answer =
        Answer(Json.parseToJsonElement(rawJson) as JsonObject)

    private fun reauth() = SilentReauth(
        ReauthPolicy(
            maxSilentFailures = 3,
            roundTripTimeoutMs = 5_000,
            retryDelayMs = 1_000,
        ),
    )

    @Test
    fun `successful join code exchange authorizes with returned token`() = runTest {
        val authorizedTokens = mutableListOf<String>()
        val errors = mutableListOf<String>()
        var attempts = 0

        executeLoginRequest(
            silentReauth = reauth(),
            isConnected = { true },
            onAttempt = { attempts++ },
            send = {
                Result.success(
                    answer(
                        """
                        {
                            "message_id": "1",
                            "result": {
                                "success": true,
                                "access_token": "guest-token-123",
                                "user": {
                                    "user_id": "guest",
                                    "username": "party_guest",
                                    "role": "guest"
                                }
                            }
                        }
                        """.trimIndent(),
                    ),
                )
            },
            onAuthorized = { authorizedTokens += it },
            onFailed = { errors += it },
            onCancelled = {},
        )

        assertEquals(1, attempts)
        assertEquals(listOf("guest-token-123"), authorizedTokens)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun `failed join code exchange surfaces server error`() = runTest {
        val authorizedTokens = mutableListOf<String>()
        val errors = mutableListOf<String>()

        executeLoginRequest(
            silentReauth = reauth(),
            isConnected = { true },
            onAttempt = {},
            send = {
                Result.success(
                    answer(
                        """
                        {
                            "message_id": "1",
                            "result": {
                                "success": false,
                                "error": "Invalid join code"
                            }
                        }
                        """.trimIndent(),
                    ),
                )
            },
            onAuthorized = { authorizedTokens += it },
            onFailed = { errors += it },
            onCancelled = {},
        )

        assertTrue(authorizedTokens.isEmpty())
        assertEquals(listOf("Invalid join code"), errors)
    }

    @Test
    fun `response without required success field fails to parse`() = runTest {
        val authorizedTokens = mutableListOf<String>()
        val errors = mutableListOf<String>()

        executeLoginRequest(
            silentReauth = reauth(),
            isConnected = { true },
            onAttempt = {},
            send = {
                Result.success(
                    answer(
                        """
                        {
                            "message_id": "1",
                            "result": {
                                "access_token": "guest-token-123",
                                "user": {
                                    "username": "party_guest"
                                }
                            }
                        }
                        """.trimIndent(),
                    ),
                )
            },
            onAuthorized = { authorizedTokens += it },
            onFailed = { errors += it },
            onCancelled = {},
        )

        assertTrue(authorizedTokens.isEmpty())
        assertEquals(listOf("Failed to parse auth data"), errors)
    }
}
