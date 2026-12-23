package io.music_assistant.client.ui.compose.roomcorrection

import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession.CorrectionResult
import io.music_assistant.client.data.model.server.roomcorrection.RoomCorrectionSession.Variant
import kotlin.test.Test
import kotlin.test.assertEquals

class AdvancedChoicesTest {
    @Test
    fun `turning a precision step off selects the step before it and the allowed steps are offered`() {
        val result = CorrectionResult(
            variants = mapOf(
                "detailed" to Variant(),
                "bass_timing" to Variant(),
                "full_timing" to Variant("quick"),
            ),
        )
        val steps = offeredSteps(result)

        assertEquals(listOf("detailed", "bass_timing"), steps)
        assertEquals("bass_timing", precisionVariant(steps, 1, on = true))
        assertEquals("detailed", precisionVariant(steps, 1, on = false))
        assertEquals("parametric", precisionVariant(steps, 0, on = false))
    }

    @Test
    fun `the changed count tells each shown option and the version apart from the recommended ones`() {
        val result = CorrectionResult(
            availableOptions = listOf("dip_lift", "future_option"),
            defaultOptions = mapOf("dip_lift" to false, "future_option" to false),
        )

        assertEquals(0, changedAdvanced(result, mapOf("dip_lift" to false, "future_option" to true), "parametric"))
        assertEquals(2, changedAdvanced(result, mapOf("dip_lift" to true), "detailed"))
    }

    @Test
    fun `virtual bass is neither shown nor counted as an advanced setting`() {
        val result = CorrectionResult(
            availableOptions = listOf("dip_lift", "virtual_bass"),
            defaultOptions = mapOf("dip_lift" to false, "virtual_bass" to true),
        )

        assertEquals(listOf("dip_lift"), shownOptions(result))
        assertEquals(0, changedAdvanced(result, mapOf("dip_lift" to false, "virtual_bass" to false), "parametric"))
    }
}
