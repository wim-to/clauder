package to.wim.clauder.tasks

/**
 * When something last changed, in the Claude app's short form: "now" under a minute, then minutes,
 * hours and days up to a week, then the date ("25 Nov"). The screens turn it into words.
 */
sealed interface ShortTime {
    data object Now : ShortTime
    data class Minutes(val count: Int) : ShortTime
    data class Hours(val count: Int) : ShortTime
    data class Days(val count: Int) : ShortTime
    data class Date(val millis: Long) : ShortTime

    companion object {
        private const val MINUTE = 60_000L
        private const val HOUR = 60 * MINUTE
        private const val DAY = 24 * HOUR
        private const val WEEK = 7 * DAY

        /** [millis] as seen at [nowMillis]. A time in the future counts as now. */
        fun of(millis: Long, nowMillis: Long): ShortTime {
            val ago = (nowMillis - millis).coerceAtLeast(0)
            return when {
                ago < MINUTE -> Now
                ago < HOUR -> Minutes((ago / MINUTE).toInt())
                ago < DAY -> Hours((ago / HOUR).toInt())
                ago < WEEK -> Days((ago / DAY).toInt())
                else -> Date(millis)
            }
        }
    }
}
