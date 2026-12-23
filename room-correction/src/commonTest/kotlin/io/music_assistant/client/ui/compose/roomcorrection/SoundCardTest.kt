package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession.CorrectionResult
import io.music_assistant.client.data.model.server.roomcorrection.SOUND_BRIGHT
import io.music_assistant.client.data.model.server.roomcorrection.SOUND_NEUTRAL
import io.music_assistant.client.data.model.server.roomcorrection.SOUND_REFERENCE
import io.music_assistant.client.data.model.server.roomcorrection.SOUND_WARM
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SoundCardTest {
    @Test
    fun `reference is offered only when the presets follow the speaker or while it is selected`() {
        val withoutReference = listOf(SOUND_NEUTRAL, SOUND_WARM, SOUND_BRIGHT)

        assertEquals(withoutReference + SOUND_REFERENCE, shownPresets(reference = true, SOUND_NEUTRAL))
        assertEquals(withoutReference, shownPresets(reference = false, SOUND_NEUTRAL))
        assertEquals(withoutReference + SOUND_REFERENCE, shownPresets(reference = false, SOUND_REFERENCE))
    }

    @Test
    fun `four characters take two rows`() {
        assertEquals(3, segmentsPerRow(3))
        assertEquals(2, segmentsPerRow(4))
    }

    @Test
    fun `a shelf snaps to its step and shows its sign`() {
        assertEquals("+1.5", formatShelf(snapToStep(1.2f)))
        assertEquals("-3", formatShelf(snapToStep(-3.1f)))
        assertEquals("0", formatShelf(snapToStep(0.4f)))
    }

    @Test
    fun `virtual bass shows only when the result offers it`() {
        val offering = CorrectionResult(availableOptions = listOf("strong_correction", "virtual_bass"))

        assertEquals(true, shownVirtualBass(offering, mapOf("virtual_bass" to true)))
        assertEquals(false, shownVirtualBass(offering, mapOf("virtual_bass" to false)))
        assertNull(shownVirtualBass(CorrectionResult(), mapOf("virtual_bass" to false)))
        assertNull(shownVirtualBass(CorrectionResult(availableOptions = listOf("strong_correction")), emptyMap()))
    }
}
