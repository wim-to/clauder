package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChildLimitTest {
    @Test
    fun `a list that fits stays one group`() {
        assertEquals(listOf((1..10).toList()), ChildLimit.groups((1..10).toList()))
        assertEquals(listOf(emptyList<Int>()), ChildLimit.groups(emptyList<Int>()))
    }

    @Test
    fun `eleven rows become two groups, so the eleventh is not dropped`() {
        val groups = ChildLimit.groups((1..11).toList())
        assertEquals(listOf(10, 1), groups.map { it.size })
        assertEquals((1..11).toList(), groups.flatten())
    }

    @Test
    fun `there are never more groups than fit, and the order is kept`() {
        for (count in 0..1200 step 7) {
            val items = (0 until count).toList()
            val groups = ChildLimit.groups(items)
            assertTrue("count $count", groups.size <= ChildLimit.MAX)
            assertEquals(items, groups.flatten())
        }
    }

    @Test
    fun `splitting again ends with every group small enough`() {
        fun depth(items: List<Int>): Int = ChildLimit.groups(items).let { g -> if (g.size == 1) 1 else 1 + g.maxOf { depth(it) } }
        assertEquals(1, depth((1..10).toList()))
        assertEquals(2, depth((1..100).toList()))
        assertEquals(3, depth((1..101).toList()))
    }
}
