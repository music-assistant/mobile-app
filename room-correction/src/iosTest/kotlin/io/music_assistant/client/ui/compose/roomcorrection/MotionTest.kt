package io.music_assistant.client.ui.compose.roomcorrection

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Core Motion readings in g along gravity, as an iPhone reports them held each way. */
class MotionTest {
    private fun degrees(x: Double, y: Double, z: Double): Int? =
        accelerometerSample(x, y, z).let { orientationDegrees(it.x, it.y, it.z) }

    @Test
    fun uprightReadsLikeAndroid() {
        assertEquals(9.81f, accelerometerSample(0.0, -1.0, 0.0).y, 0.01f)
        assertEquals(0, degrees(0.0, -1.0, 0.0))
    }

    @Test
    fun faceUpReadsLikeAndroid() {
        assertEquals(9.81f, accelerometerSample(0.0, 0.0, -1.0).z, 0.01f)
        assertNull(degrees(0.0, 0.0, -1.0))
    }

    @Test
    fun upsideDownIsHalfATurn() {
        assertEquals(180, degrees(0.0, 1.0, 0.0))
    }

    @Test
    fun leftSideUpIsAQuarterTurn() {
        assertEquals(90, degrees(1.0, 0.0, 0.0))
    }
}
