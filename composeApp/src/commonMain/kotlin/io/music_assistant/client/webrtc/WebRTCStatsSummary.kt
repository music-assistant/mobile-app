package io.music_assistant.client.webrtc

import io.ktor.client.webrtc.WebRtc
import kotlin.math.roundToInt

/** Counters of the selected candidate pair, kept between two summaries to give rates. */
internal data class PairSample(
    val pairId: String,
    val timestampUs: Long,
    val bytesReceived: Double?,
    val bytesSent: Double?,
    val requestsSent: Double?,
    val responsesReceived: Double?,
)

internal class StatsSummary(val line: String, val sample: PairSample)

/**
 * One log line about the path the peer uses: the candidate types, the transport, the RTT,
 * the estimated outgoing bitrate and, against [previous] on the same pair, the receive and
 * send rates and the STUN checks (consent) answered. No address, port or candidate id goes
 * into the line. Null when the peer has no selected pair.
 */
internal fun summarizeStats(stats: List<WebRtc.Stats>, previous: PairSample?): StatsSummary? {
    val byId = stats.associateBy { it.id }
    val pair = stats.firstOrNull { it.type == "transport" }?.text("selectedCandidatePairId")?.let(byId::get)
        ?: stats.firstOrNull { it.type == "candidate-pair" && it.flag("nominated") && it.text("state") == "succeeded" }
        ?: return null
    val local = pair.text("localCandidateId")?.let(byId::get)
    val remote = pair.text("remoteCandidateId")?.let(byId::get)
    val sample = PairSample(
        pairId = pair.id,
        timestampUs = pair.timestamp,
        bytesReceived = pair.number("bytesReceived"),
        bytesSent = pair.number("bytesSent"),
        requestsSent = pair.number("requestsSent"),
        responsesReceived = pair.number("responsesReceived"),
    )
    val samePair = previous?.takeIf { it.pairId == pair.id }
    val seconds = samePair?.let { (sample.timestampUs - it.timestampUs) / MICROS_PER_SECOND }?.takeIf { it > 0 }
    fun kbps(now: Double?, before: Double?): Int? =
        seconds?.let { s -> delta(now, before)?.let { (it * BITS_PER_BYTE / s / BITS_PER_KILOBIT).roundToInt() } }

    val fields = listOfNotNull(
        "path=${local.candidateType()}/${remote.candidateType()}",
        "proto=${known(local?.text("protocol"), TRANSPORTS)}",
        local?.text("relayProtocol")?.let { "relayProto=${known(it, RELAY_TRANSPORTS)}" },
        pair.number("currentRoundTripTime")?.let { "rttMs=${(it * MILLIS_PER_SECOND).roundToInt()}" },
        pair.number("availableOutgoingBitrate")?.let { "outKbps=${(it / BITS_PER_KILOBIT).roundToInt()}" },
        kbps(sample.bytesReceived, samePair?.bytesReceived)?.let { "rxKbps=$it" },
        kbps(sample.bytesSent, samePair?.bytesSent)?.let { "txKbps=$it" },
        samePair?.let { before ->
            val answered = delta(sample.responsesReceived, before.responsesReceived)?.roundToInt()
            val sent = delta(sample.requestsSent, before.requestsSent)?.roundToInt()
            if (answered != null && sent != null) "stunAnswered=$answered/$sent" else null
        },
        "pairChanged=${previous != null && samePair == null}",
    )
    return StatsSummary(fields.joinToString(" "), sample)
}

private fun delta(now: Double?, before: Double?): Double? =
    if (now != null && before != null) (now - before).coerceAtLeast(0.0) else null

/** Android gives boxed numbers and strings; iOS gives NSNumber and NSString. Both print the value. */
private fun WebRtc.Stats.text(key: String): String? = props[key]?.toString()

private fun WebRtc.Stats.number(key: String): Double? = text(key)?.toDoubleOrNull()

/** iOS prints a boolean NSNumber as 1. */
private fun WebRtc.Stats.flag(key: String): Boolean = text(key).let { it == "true" || it == "1" }

private fun WebRtc.Stats?.candidateType(): String = known(this?.text("candidateType"), CANDIDATE_TYPES)

private fun known(value: String?, allowed: Set<String>): String = when (value) {
    null -> "unknown"
    in allowed -> value
    else -> "other"
}

private val CANDIDATE_TYPES = setOf("host", "srflx", "prflx", "relay")
private val TRANSPORTS = setOf("udp", "tcp")
private val RELAY_TRANSPORTS = setOf("udp", "tcp", "tls")
private const val MICROS_PER_SECOND = 1_000_000.0
private const val MILLIS_PER_SECOND = 1_000
private const val BITS_PER_BYTE = 8
private const val BITS_PER_KILOBIT = 1_000.0
