package io.music_assistant.client.webrtc

import io.music_assistant.client.webrtc.model.RemoteId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class RemoteCertificateCheckTest {
    @Test
    fun anAnswerWithTheCertificateOfTheRemoteIdIsKept() {
        val sdp = answer(session = "sha-256 $FINGERPRINT", media = "sha-256 $FINGERPRINT")

        assertEquals(sdp, checkAnswerCertificate(sdp, REMOTE_ID))
    }

    @Test
    fun oneFingerprintIsEnoughAtEitherLevel() {
        listOf(
            answer(session = "sha-256 $FINGERPRINT"),
            answer(media = "sha-256 $FINGERPRINT"),
        ).forEach { sdp -> assertEquals(sdp, checkAnswerCertificate(sdp, REMOTE_ID)) }
    }

    @Test
    fun fingerprintsOfOtherAlgorithmsAreRemoved() {
        val checked = answer(session = "sha-256 $FINGERPRINT", media = "sha-256 $FINGERPRINT")
        val received = checked
            .replace("t=0 0\r\n", "t=0 0\r\na=fingerprint:sha-384 $OTHER_FINGERPRINT\r\n")
            .replace("a=mid:0\r\n", "a=mid:0\r\na=fingerprint:SHA-512 $OTHER_FINGERPRINT\r\n") +
            "a=fingerprint:sha-1 $OTHER_FINGERPRINT\r\n"

        assertEquals(checked, checkAnswerCertificate(received, REMOTE_ID))
    }

    @Test
    fun aDifferentCertificateAtSessionLevelIsRefused() {
        assertRefused(DIFFERENT, answer(session = "sha-256 $OTHER_FINGERPRINT", media = "sha-256 $FINGERPRINT"))
    }

    @Test
    fun aDifferentCertificateAtMediaLevelIsRefused() {
        assertRefused(DIFFERENT, answer(session = "sha-256 $FINGERPRINT", media = "sha-256 $OTHER_FINGERPRINT"))
    }

    @Test
    fun allSixteenBytesOfTheRemoteIdAreCompared() {
        val lastByteDiffers = FINGERPRINT.replaceRange(45, 47, "3D")

        assertRefused(DIFFERENT, answer(session = "sha-256 $lastByteDiffers"))
    }

    @Test
    fun aFingerprintWithoutAValueIsRefused() {
        assertRefused(DIFFERENT, answer(session = "sha-256 $FINGERPRINT", media = "sha-256"))
    }

    @Test
    fun anAnswerWithoutAFingerprintIsRefused() {
        assertRefused(MISSING, answer())
    }

    @Test
    fun anAnswerWithOnlyAnotherAlgorithmIsRefused() {
        // The value is the one of the Remote ID, so only the algorithm refuses it.
        assertRefused(MISSING, answer(session = "sha-384 $FINGERPRINT"))
    }

    @Test
    fun anEmptyAnswerIsRefused() {
        assertRefused(MISSING, "")
    }

    @Test
    fun upperAndLowerCaseAreTheSame() {
        listOf(
            answer(session = "sha-256 ${FINGERPRINT.lowercase()}"),
            answer(session = "SHA-256 ${FINGERPRINT.uppercase()}"),
        ).forEach { sdp -> assertEquals(sdp, checkAnswerCertificate(sdp, REMOTE_ID)) }
    }

    @Test
    fun lineEndsWithoutACarriageReturnAreAccepted() {
        val checked = answer(session = "sha-256 $FINGERPRINT").replace("\r\n", "\n")
        val received = checked + "a=fingerprint:sha-384 $OTHER_FINGERPRINT\n"

        assertEquals(checked, checkAnswerCertificate(received, REMOTE_ID))
        assertRefused(DIFFERENT, checked + "a=fingerprint:sha-256 $OTHER_FINGERPRINT\n")
    }

    @Test
    fun aNineInTheRemoteIdStandsForATwo() {
        val sdp = answer(
            session = "sha-256 F9:74:2B:2C:73:0D:F9:E3:07:BB:D0:0B:AC:51:48:BD:" +
                "E1:0F:60:EC:FB:2C:50:3E:1A:44:3C:DA:2C:9E:20:7D",
        )

        assertEquals(sdp, checkAnswerCertificate(sdp, RemoteId("7F9CWLDTBX46GB539AF9YUKIXU")))
    }

    @Test
    fun aRemoteIdOutsideTheAlphabetIsRefused() {
        val remoteId = RemoteId(REMOTE_ID.rawId.replaceRange(0, 1, "0"))
        val error = assertFailsWith<IllegalArgumentException> {
            checkAnswerCertificate(answer(session = "sha-256 $FINGERPRINT"), remoteId)
        }

        assertEquals("The Remote ID is not valid", error.message)
    }

    @Test
    fun base32DecodesTheVectorsOfRfc4648() {
        mapOf(
            "" to "",
            "MY" to "f",
            "MZXQ" to "fo",
            "MZXW6" to "foo",
            "MZXW6YQ" to "foob",
            "MZXW6YTB" to "fooba",
            "MZXW6YTBOI" to "foobar",
        ).forEach { (encoded, decoded) ->
            assertContentEquals(decoded.encodeToByteArray(), decodeBase32(encoded), encoded)
        }
        assertNull(decodeBase32("MZXW1"))
    }

    private fun assertRefused(message: String, sdp: String) {
        val error = assertFailsWith<IllegalArgumentException> { checkAnswerCertificate(sdp, REMOTE_ID) }
        assertEquals(message, error.message)
    }

    /** An answer with a fingerprint line for each level that has a value. */
    private fun answer(session: String? = null, media: String? = null): String = listOfNotNull(
        "v=0",
        "o=- 1 0 IN IP4 127.0.0.1",
        "s=-",
        "t=0 0",
        session?.let { "a=fingerprint:$it" },
        "m=application 9 UDP/DTLS/SCTP webrtc-datachannel",
        "c=IN IP4 0.0.0.0",
        "a=mid:0",
        media?.let { "a=fingerprint:$it" },
        "a=sctp-port:5000",
    ).joinToString("") { "$it\r\n" }

    private companion object {
        const val DIFFERENT = "The certificate of the server does not belong to this Remote ID"
        const val MISSING = "The answer of the server has no SHA-256 certificate fingerprint"

        const val FINGERPRINT =
            "CF:BF:55:B5:46:E1:9F:94:FF:8D:4C:D9:DC:9B:60:3C:24:94:31:2A:D7:8A:53:D6:A3:B0:1E:6D:8E:BF:AB:4F"
        const val OTHER_FINGERPRINT =
            "E7:29:9F:2B:A6:25:DC:A7:19:B9:94:39:C1:0A:11:20:4A:79:7F:41:F4:76:1E:A1:15:9B:7B:9F:6D:F7:B5:2B"

        // Has no 9, so only the test of that rule depends on it.
        val REMOTE_ID = RemoteId("Z67VLNKG4GPZJ74NJTM5ZG3AHQ")
    }
}
