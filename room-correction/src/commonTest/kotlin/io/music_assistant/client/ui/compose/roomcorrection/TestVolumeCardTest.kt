package io.music_assistant.client.ui.compose.roomcorrection

import kotlin.test.Test
import kotlin.test.assertEquals

class TestVolumeCardTest {
    @Test
    fun `dragging right makes the test tones louder`() {
        assertEquals(30, volumeAfterDrag(start = 20, movedX = 10f, width = 99, rtl = false))
    }

    @Test
    fun `dragging right makes the test tones quieter in a right to left layout`() {
        assertEquals(10, volumeAfterDrag(start = 20, movedX = 10f, width = 99, rtl = true))
    }

    @Test
    fun `a tap steps towards the side of the thumb it hits`() {
        assertEquals(-1, stepAfterTap(volume = 20, x = 5f, width = 99, rtl = false))
        assertEquals(1, stepAfterTap(volume = 20, x = 50f, width = 99, rtl = false))
    }

    @Test
    fun `a tap steps towards the mirrored side in a right to left layout`() {
        assertEquals(-1, stepAfterTap(volume = 20, x = 94f, width = 99, rtl = true))
        assertEquals(1, stepAfterTap(volume = 20, x = 49f, width = 99, rtl = true))
    }
}
