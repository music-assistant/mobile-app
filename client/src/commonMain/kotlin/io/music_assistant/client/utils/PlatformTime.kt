package io.music_assistant.client.utils

expect fun currentTimeMillis(): Long

/**
 * Monotonic sleep-inclusive milliseconds with an arbitrary origin: only comparable to
 * other readings of this clock in this process — never to wall time, never across the
 * language bridge.
 */
expect fun monotonicMs(): Long

/** [monotonicMs] in microseconds, from the same sleep-inclusive clock. */
expect fun monotonicMicros(): Long

expect fun formatIsoDate(isoDate: String): String

/** [epochSeconds] as a date and time in the device's time zone and locale. */
expect fun formatLocalDateTime(epochSeconds: Double): String

/** Current device locale in a form accepted by the Music Assistant API. */
expect fun platformLocale(): String
