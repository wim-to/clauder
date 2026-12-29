package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.clauder.tasks.CountsBar.Kind
import to.wim.clauder.tasks.CountsBar.Pill

class CountsBarTest {
    // "Waiting on you", "Working", "Ready for review".
    private val english = mapOf(Kind.Waiting to 14, Kind.Working to 7, Kind.Review to 16)

    private fun counts(waiting: Int, working: Int, review: Int) =
        mapOf(Kind.Waiting to waiting, Kind.Working to working, Kind.Review to review)

    @Test
    fun `nothing to count gives no pills`() {
        assertEquals(emptyList<Pill>(), CountsBar.plan(400, counts(0, 0, 0), english))
    }

    @Test
    fun `counts of zero are left out and the order is most urgent first`() {
        val pills = CountsBar.plan(1000, counts(0, 2, 1), english)
        assertEquals(listOf(Kind.Working, Kind.Review), pills.map { it.kind })
        assertEquals(listOf(2, 1), pills.map { it.count })
    }

    @Test
    fun `a narrow widget keeps only the most urgent count, without words`() {
        assertEquals(listOf(Pill(Kind.Waiting, 3, label = false)), CountsBar.plan(94, counts(3, 2, 1), english))
    }

    @Test
    fun `the most urgent count shows even when the widget is too narrow for it`() {
        assertEquals(listOf(Pill(Kind.Working, 12, label = false)), CountsBar.plan(60, counts(0, 12, 4), english))
    }

    @Test
    fun `a single count gets its words when there is room`() {
        assertEquals(listOf(Pill(Kind.Waiting, 2, label = true)), CountsBar.plan(274, counts(2, 0, 0), english))
    }

    @Test
    fun `three counts all show, and words only once the most urgent one has room for them`() {
        val tight = CountsBar.plan(314, counts(2, 1, 3), english)
        assertEquals(listOf(Kind.Waiting, Kind.Working, Kind.Review), tight.map { it.kind })
        // "Working" alone would fit, but not while "Waiting on you" has no words.
        assertEquals(listOf(false, false, false), tight.map { it.label })
        assertEquals(listOf(true, false, false), CountsBar.plan(324, counts(2, 1, 3), english).map { it.label })
    }

    @Test
    fun `a very wide widget shows every count with its words`() {
        assertTrue(CountsBar.plan(700, counts(2, 1, 3), english).all { it.label })
    }

    @Test
    fun `what is shown never is wider than the room, unless it is the one count that must show`() {
        for (width in 100..700 step 10) {
            val pills = CountsBar.plan(width, counts(11, 4, 120), english)
            assertTrue("at $width", pills.size == 1 && !pills[0].label || CountsBar.width(pills, english) <= width - CountsBar.CHROME_DP)
        }
    }

    @Test
    fun `without label lengths no pill gets words`() {
        assertTrue(CountsBar.plan(700, counts(2, 1, 3)).none { it.label })
    }

    @Test
    fun `tiles without words share the room, and with words the most urgent one gets what is left`() {
        val none = CountsBar.plan(250, counts(2, 1, 3), english)
        assertEquals(listOf(true, true, true), CountsBar.stretched(none))
        // Two tiles with words of different lengths: an even share cut "Waiting on you" off.
        val two = CountsBar.plan(400, counts(2, 1, 2), english)
        assertEquals(listOf(true, true, false), two.map { it.label })
        assertEquals(listOf(true, false, false), CountsBar.stretched(two))
    }

    @Test
    fun `a longer number takes more room`() {
        val one = CountsBar.width(listOf(Pill(Kind.Waiting, 9, false)), english)
        val two = CountsBar.width(listOf(Pill(Kind.Waiting, 10, false)), english)
        assertEquals(CountsBar.DIGIT_DP, two - one)
    }

    @Test
    fun `larger text takes more room, so fewer words are shown`() {
        val pills = counts(2, 1, 3)
        assertTrue(CountsBar.plan(700, pills, english, fontScale = 1f).all { it.label })
        assertFalse(CountsBar.plan(700, pills, english, fontScale = 2f).all { it.label })
        val one = listOf(Pill(Kind.Waiting, 9, true))
        assertTrue(CountsBar.width(one, english, 2f) > CountsBar.width(one, english))
    }
}
