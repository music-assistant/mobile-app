package io.music_assistant.client.ui.compose.roomcorrection

import kotlin.test.Test
import kotlin.test.assertEquals

class UpsideDownTest {
    @Test
    fun `turning past the margin flips the screen in both directions`() {
        assertEquals(true, upsideDownAfter(previous = false, degrees = 140))
        assertEquals(true, upsideDownAfter(previous = false, degrees = 220))
        assertEquals(false, upsideDownAfter(previous = true, degrees = 40))
        assertEquals(false, upsideDownAfter(previous = true, degrees = 320))
    }

    @Test
    fun `a phone held sideways keeps the way it was shown`() {
        assertEquals(true, upsideDownAfter(previous = true, degrees = 90))
        assertEquals(false, upsideDownAfter(previous = false, degrees = 270))
    }

    @Test
    fun `a turn added to the display rotation wraps past a full turn`() {
        assertEquals(true, upsideDownAfter(previous = false, degrees = 270 + 270))
        assertEquals(true, upsideDownAfter(previous = true, degrees = 270 + 180))
    }
}
