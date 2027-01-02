package io.music_assistant.client.services

import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import kotlin.test.assertEquals

class SessionTargetTest {
    private val auto = MutableStateFlow(false)
    private val nowPlaying = MutableStateFlow<String?>("kitchen")
    private val local = MutableStateFlow<String?>("phone")
    private val target = sessionTarget(auto, nowPlaying, local)

    @Test
    fun `without a car host the target is the notification player`() {
        assertEquals("kitchen", target.value)
    }

    @Test
    fun `with a car host the target is the local player`() {
        auto.value = true

        assertEquals("phone", target.value)
    }

    @Test
    fun `a car host without a local player has no target`() {
        auto.value = true
        local.value = null

        assertEquals(null, target.value)
    }

    @Test
    fun `the target follows a change of either player at once`() {
        nowPlaying.value = "bathroom"
        assertEquals("bathroom", target.value)

        auto.value = true
        local.value = "tablet"
        assertEquals("tablet", target.value)
    }
}
