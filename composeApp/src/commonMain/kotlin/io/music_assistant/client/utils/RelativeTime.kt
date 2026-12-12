package io.music_assistant.client.utils

/** How long ago a moment was, in the largest unit that fits, like "2 hours ago". */
data class RelativeTime(val unit: Unit, val count: Int) {
    enum class Unit { JUST_NOW, MINUTES, HOURS, DAYS, WEEKS, MONTHS, YEARS }

    companion object {
        private const val MINUTE_MS = 60_000L
        private const val HOUR_MS = 60 * MINUTE_MS
        private const val DAY_MS = 24 * HOUR_MS
        private const val WEEK_MS = 7 * DAY_MS
        private const val MONTH_MS = 30 * DAY_MS
        private const val YEAR_MS = 365 * DAY_MS

        /** A [then] in the future, or under a minute ago, is "just now". */
        fun between(then: Long, now: Long): RelativeTime {
            val elapsed = now - then
            return when {
                elapsed < MINUTE_MS -> RelativeTime(Unit.JUST_NOW, 0)
                elapsed < HOUR_MS -> RelativeTime(Unit.MINUTES, (elapsed / MINUTE_MS).toInt())
                elapsed < DAY_MS -> RelativeTime(Unit.HOURS, (elapsed / HOUR_MS).toInt())
                elapsed < WEEK_MS -> RelativeTime(Unit.DAYS, (elapsed / DAY_MS).toInt())
                elapsed < MONTH_MS -> RelativeTime(Unit.WEEKS, (elapsed / WEEK_MS).toInt())
                elapsed < YEAR_MS -> RelativeTime(Unit.MONTHS, (elapsed / MONTH_MS).toInt())
                else -> RelativeTime(Unit.YEARS, (elapsed / YEAR_MS).toInt())
            }
        }
    }
}
