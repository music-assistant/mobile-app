package io.music_assistant.client.utils

import kotlin.test.Test
import kotlin.test.assertEquals

class RelativeTimeTest {
    private val now = 1_000_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    private fun ago(elapsed: Long) = RelativeTime.between(now - elapsed, now)

    @Test
    fun picksTheLargestUnitThatFits() {
        assertEquals(RelativeTime(RelativeTime.Unit.JUST_NOW, 0), ago(0))
        assertEquals(RelativeTime(RelativeTime.Unit.JUST_NOW, 0), ago(59 * 1000))
        assertEquals(RelativeTime(RelativeTime.Unit.MINUTES, 1), ago(minute))
        assertEquals(RelativeTime(RelativeTime.Unit.MINUTES, 59), ago(hour - 1))
        assertEquals(RelativeTime(RelativeTime.Unit.HOURS, 2), ago(2 * hour + minute))
        assertEquals(RelativeTime(RelativeTime.Unit.DAYS, 6), ago(6 * day))
        assertEquals(RelativeTime(RelativeTime.Unit.WEEKS, 1), ago(7 * day))
        assertEquals(RelativeTime(RelativeTime.Unit.WEEKS, 4), ago(29 * day))
        assertEquals(RelativeTime(RelativeTime.Unit.MONTHS, 1), ago(30 * day))
        assertEquals(RelativeTime(RelativeTime.Unit.MONTHS, 12), ago(364 * day))
        assertEquals(RelativeTime(RelativeTime.Unit.YEARS, 1), ago(365 * day))
        assertEquals(RelativeTime(RelativeTime.Unit.YEARS, 3), ago(3 * 365 * day + day))
    }

    @Test
    fun aMomentInTheFutureIsJustNow() {
        assertEquals(RelativeTime(RelativeTime.Unit.JUST_NOW, 0), ago(-day))
    }
}
