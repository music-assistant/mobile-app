package io.music_assistant.client.ui.utils

// The two bytes of a UTF-16 byte order mark.
private const val MARK_FE = 0xFE
private const val MARK_FF = 0xFF

/** The text of a file in UTF-16 with a byte order mark, in UTF-8, or else in Latin-1, which older tools write. */
internal fun ByteArray.decodeText(): String = when {
    startsWith(MARK_FF, MARK_FE) -> decodeUtf16(high = 1, low = 0)
    startsWith(MARK_FE, MARK_FF) -> decodeUtf16(high = 0, low = 1)
    else -> runCatching { decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF") }
        .getOrElse { CharArray(size) { byteAt(it).toChar() }.concatToString() }
}

private fun ByteArray.startsWith(first: Int, second: Int) = size >= 2 && byteAt(0) == first && byteAt(1) == second

/** [high] and [low] are the places of the two bytes in each character. The mark at the start is left out. */
private fun ByteArray.decodeUtf16(high: Int, low: Int): String = CharArray(size / 2 - 1) {
    val start = 2 * it + 2
    Char(byteAt(start + high) shl Byte.SIZE_BITS or byteAt(start + low))
}.concatToString()

private fun ByteArray.byteAt(index: Int): Int = this[index].toUByte().toInt()
