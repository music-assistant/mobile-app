package io.music_assistant.client.ui.compose.roomcorrection

import kotlin.test.Test
import kotlin.test.assertEquals

class LevelMeterTest {
    @Test
    fun `the mark is measured from the side the bar fills from`() {
        assertEquals(25f, markPosition(0.25f, width = 100f, rtl = false))
        assertEquals(75f, markPosition(0.25f, width = 100f, rtl = true))
    }
}
