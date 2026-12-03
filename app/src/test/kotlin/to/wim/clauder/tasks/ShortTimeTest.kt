package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Test

class ShortTimeTest {
    private val now = 1_800_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    @Test
    fun `under a minute is now, also for a time in the future`() {
        assertEquals(ShortTime.Now, ShortTime.of(now, now))
        assertEquals(ShortTime.Now, ShortTime.of(now - 59_000, now))
        assertEquals(ShortTime.Now, ShortTime.of(now + hour, now))
    }

    @Test
    fun `minutes, hours and days up to a week, rounded down`() {
        assertEquals(ShortTime.Minutes(1), ShortTime.of(now - minute, now))
        assertEquals(ShortTime.Minutes(59), ShortTime.of(now - hour + 1, now))
        assertEquals(ShortTime.Hours(1), ShortTime.of(now - hour, now))
        assertEquals(ShortTime.Hours(23), ShortTime.of(now - day + 1, now))
        assertEquals(ShortTime.Days(1), ShortTime.of(now - day, now))
        assertEquals(ShortTime.Days(6), ShortTime.of(now - 7 * day + 1, now))
    }

    @Test
    fun `a week or more shows the date`() {
        assertEquals(ShortTime.Date(now - 7 * day), ShortTime.of(now - 7 * day, now))
        assertEquals(ShortTime.Date(now - 40 * day), ShortTime.of(now - 40 * day, now))
    }
}
