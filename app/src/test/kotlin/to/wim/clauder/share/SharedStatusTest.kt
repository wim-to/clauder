package to.wim.clauder.share

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import to.wim.clauder.tasks.Summary

class SharedStatusTest {
    @Test
    fun takesTheSummaryCounts() {
        val status = SharedStatus.of(Summary(working = 3, waiting = 2, active = emptyList(), review = 1))
        assertEquals(SharedStatus(waiting = 2, working = 3, review = 1), status)
    }

    @Test
    fun rowMatchesColumns() {
        assertArrayEquals(arrayOf("waiting", "working", "review"), SharedStatus.COLUMNS)
        assertArrayEquals(arrayOf<Any>(2, 3, 1), SharedStatus(2, 3, 1).row())
    }

    @Test
    fun emptyBoardSharesZeros() {
        assertEquals(SharedStatus(0, 0, 0), SharedStatus.of(Summary(0, 0, emptyList())))
    }
}
