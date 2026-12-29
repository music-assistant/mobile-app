package io.music_assistant.client.ui.utils

import kotlin.test.Test
import kotlin.test.assertEquals

class TextDecodingTest {
    @Test
    fun `reads UTF-8 with and without a byte order mark`() {
        assertEquals("20 \u00B0", "20 \u00B0".encodeToByteArray().decodeText())
        assertEquals("20 0.5", "\uFEFF20 0.5".encodeToByteArray().decodeText())
    }

    @Test
    fun `reads UTF-16 in both byte orders`() {
        assertEquals("2\u00B0", bytes(0xFF, 0xFE, 0x32, 0x00, 0xB0, 0x00).decodeText())
        assertEquals("2\u00B0", bytes(0xFE, 0xFF, 0x00, 0x32, 0x00, 0xB0).decodeText())
    }

    @Test
    fun `reads a file that is not UTF-8 as Latin-1`() {
        assertEquals("2\u00B0", bytes(0x32, 0xB0).decodeText())
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
}
