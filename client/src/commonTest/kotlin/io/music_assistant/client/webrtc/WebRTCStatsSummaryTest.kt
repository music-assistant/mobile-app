package io.music_assistant.client.webrtc

import io.ktor.client.webrtc.WebRtc
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebRTCStatsSummaryTest {
    private fun report(
        timestampUs: Long,
        bytesReceived: Long,
        requestsSent: Long,
        responsesReceived: Long,
        pairId: String = "CP1",
        selectedBy: String = "transport",
    ) = listOfNotNull(
        WebRtc.Stats("T1", "transport", timestampUs, mapOf("selectedCandidatePairId" to pairId))
            .takeIf { selectedBy == "transport" },
        WebRtc.Stats(
            id = pairId,
            type = "candidate-pair",
            timestamp = timestampUs,
            props = mapOf(
                "localCandidateId" to "L1",
                "remoteCandidateId" to "R1",
                "state" to "succeeded",
                "nominated" to (selectedBy == "nominated"),
                "currentRoundTripTime" to 0.084,
                "availableOutgoingBitrate" to 1_500_000.0,
                "bytesReceived" to bytesReceived,
                "bytesSent" to 1_000L,
                "requestsSent" to requestsSent,
                "responsesReceived" to responsesReceived,
            ),
        ),
        WebRtc.Stats(
            id = "L1",
            type = "local-candidate",
            timestamp = timestampUs,
            props = mapOf(
                "candidateType" to "relay",
                "protocol" to "udp",
                "relayProtocol" to "tls",
                "address" to "203.0.113.9",
            ),
        ),
        WebRtc.Stats(
            id = "R1",
            type = "remote-candidate",
            timestamp = timestampUs,
            props = mapOf("candidateType" to "srflx", "protocol" to "udp"),
        ),
    )

    @Test
    fun theFirstSummaryNamesThePathWithoutRates() {
        val summary = assertNotNull(summarizeStats(report(0, 0, 0, 0), previous = null))
        assertEquals(
            "path=relay/srflx proto=udp relayProto=tls rttMs=84 outKbps=1500 pairChanged=false",
            summary.line,
        )
    }

    @Test
    fun aLaterSummaryOnTheSamePairGivesRatesAndAnsweredChecks() {
        val first = assertNotNull(summarizeStats(report(0, 0, 10, 10), previous = null))
        // 250 000 bytes in 2 s is 1000 kbit/s; 4 checks sent, 1 answered.
        val second = assertNotNull(summarizeStats(report(2_000_000, 250_000, 14, 11), first.sample))
        assertTrue("rxKbps=1000" in second.line, second.line)
        assertTrue("txKbps=0" in second.line, second.line)
        assertTrue("stunAnswered=1/4" in second.line, second.line)
        assertTrue("pairChanged=false" in second.line, second.line)
    }

    @Test
    fun aNewPairIsReportedAndGivesNoRates() {
        val first = assertNotNull(summarizeStats(report(0, 0, 0, 0), previous = null))
        val second = assertNotNull(summarizeStats(report(2_000_000, 9_000, 4, 4, pairId = "CP2"), first.sample))
        assertTrue("pairChanged=true" in second.line, second.line)
        assertFalse("rxKbps" in second.line, second.line)
    }

    @Test
    fun theNominatedSucceededPairIsTheFallbackWithoutATransportEntry() {
        val summary = assertNotNull(summarizeStats(report(0, 0, 0, 0, selectedBy = "nominated"), previous = null))
        assertTrue(summary.line.startsWith("path=relay/srflx"), summary.line)
    }

    @Test
    fun noAddressOrIdLeavesTheReport() {
        val line = assertNotNull(summarizeStats(report(0, 0, 0, 0), previous = null)).line
        listOf("203.0.113.9", "CP1", "L1", "R1").forEach { assertFalse(it in line, "$it in $line") }
    }

    @Test
    fun aPeerWithoutASelectedPairGivesNoSummary() {
        assertNull(summarizeStats(emptyList(), previous = null))
    }
}
