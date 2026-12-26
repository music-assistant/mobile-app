package io.music_assistant.client.ui.compose.roomcorrection

import kotlin.test.Test
import kotlin.test.assertEquals

class ErrorTextTest {
    @Test
    fun `every code the server ends a measurement with has a text of its own`() {
        val codes = listOf(
            "analysis_failed",
            "too_few_spots",
            "capture_lost",
            "no_capture",
            "playback_failed",
            "grouped_player",
            "replaced",
            "idle_closed",
        )

        assertEquals(emptyList(), codes.filter { errorResource(it) == null })
    }
}
