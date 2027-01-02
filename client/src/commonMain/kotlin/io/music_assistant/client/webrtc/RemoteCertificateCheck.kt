package io.music_assistant.client.webrtc

import io.music_assistant.client.webrtc.model.RemoteId

private const val FINGERPRINT_ATTRIBUTE = "a=fingerprint:"
private const val CHECKED_ALGORITHM = "sha-256"

private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
private const val BITS_PER_CHAR = 5
private const val BYTE_MASK = 0xFF

/**
 * Checks that the server certificate named in an SDP answer belongs to [remoteId].
 *
 * @param sdp SDP of the answer, as received
 * @return the SDP to apply, which names the certificate by its SHA-256 fingerprint only
 * @throws IllegalArgumentException if the certificate is missing or belongs to a different Remote ID.
 *   The message has no part of the SDP, so it is safe to log and to show.
 */
internal fun checkAnswerCertificate(sdp: String, remoteId: RemoteId): String {
    // Only SHA-256 can be compared with the Remote ID, so WebRTC must not see another algorithm.
    val lines = sdp.split('\n').filter { it.fingerprint()?.isChecked() ?: true }
    val fingerprints = lines.mapNotNull { it.fingerprint() }
    require(fingerprints.isNotEmpty()) { "The answer of the server has no SHA-256 certificate fingerprint" }

    val expected = requireNotNull(decodeBase32(remoteId.rawId.replace('9', '2'))) { "The Remote ID is not valid" }
        .toHexString(HexFormat { bytes.byteSeparator = ":" })
    // A media section can name its own certificate, which then replaces the one of the session.
    require(fingerprints.all { it.value.startsWith(expected, ignoreCase = true) }) {
        "The certificate of the server does not belong to this Remote ID"
    }
    return lines.joinToString("\n")
}

/** Decodes unpadded RFC 4648 base32. Null if [text] has a character outside the alphabet. */
internal fun decodeBase32(text: String): ByteArray? {
    val bytes = mutableListOf<Byte>()
    var buffer = 0
    var bits = 0
    for (char in text) {
        val value = BASE32_ALPHABET.indexOf(char)
        if (value < 0) return null
        buffer = (buffer shl BITS_PER_CHAR) or value
        bits += BITS_PER_CHAR
        if (bits >= Byte.SIZE_BITS) {
            bits -= Byte.SIZE_BITS
            bytes += ((buffer shr bits) and BYTE_MASK).toByte()
        }
    }
    return bytes.toByteArray()
}

private class Fingerprint(val algorithm: String, val value: String) {
    fun isChecked() = algorithm.equals(CHECKED_ALGORITHM, ignoreCase = true)
}

private fun String.fingerprint(): Fingerprint? =
    takeIf { it.startsWith(FINGERPRINT_ATTRIBUTE, ignoreCase = true) }
        ?.substring(FINGERPRINT_ATTRIBUTE.length)
        ?.trim()
        ?.let { Fingerprint(algorithm = it.substringBefore(' '), value = it.substringAfter(' ').trim()) }
