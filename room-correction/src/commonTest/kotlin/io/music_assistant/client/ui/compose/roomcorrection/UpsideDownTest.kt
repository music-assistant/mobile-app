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

    @Test
    fun `a phone stays turned over once its screen turned with it`() {
        val turned = PhoneHold().at(180, screenRotation = 0, firstScreenRotation = 0)
        assertEquals(PhoneHold(turnedOver = true, upsideDownOnScreen = true), turned)

        assertEquals(
            PhoneHold(turnedOver = true, upsideDownOnScreen = false),
            turned.at(180, screenRotation = 180, firstScreenRotation = 0),
        )
    }

    @Test
    fun `a phone whose screen stays in landscape is turned over with its bottom up`() {
        val landscape = PhoneHold().at(270, screenRotation = 90, firstScreenRotation = 90)
        assertEquals(PhoneHold(), landscape)

        assertEquals(true, landscape.at(180, screenRotation = 90, firstScreenRotation = 90).turnedOver)
    }

    @Test
    fun `a tablet held in landscape is turned over at the other landscape`() {
        assertEquals(
            PhoneHold(turnedOver = true, upsideDownOnScreen = false),
            PhoneHold().at(90, screenRotation = 270, firstScreenRotation = 90),
        )
    }
}
