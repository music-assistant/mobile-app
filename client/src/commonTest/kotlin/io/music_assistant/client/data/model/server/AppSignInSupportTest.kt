package io.music_assistant.client.data.model.server

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppSignInSupportTest {
    @Test
    fun aDirectConnectionReturnsACodeFromSchema142() {
        assertFalse(supportsDirectAppSignIn(null))
        assertFalse(supportsDirectAppSignIn(133), "Server 2.11 returns an access token")
        assertFalse(supportsDirectAppSignIn(141))
        assertTrue(supportsDirectAppSignIn(142))
    }

    @Test
    fun theSignInPolicyIsKnownFromSchema145() {
        assertFalse(supportsSignInPolicy(null))
        assertFalse(supportsSignInPolicy(144))
        assertTrue(supportsSignInPolicy(145))
    }

    @Test
    fun aRemotePasskeySignInReturnsToTheAppFromSchema149() {
        assertFalse(supportsRemotePasskeySignIn(null))
        assertFalse(supportsRemotePasskeySignIn(148))
        assertTrue(supportsRemotePasskeySignIn(149))
    }
}
