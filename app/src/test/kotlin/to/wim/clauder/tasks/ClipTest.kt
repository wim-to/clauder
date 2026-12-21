package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Test

class ClipTest {
    @Test
    fun `short text stays whole`() = assertEquals("abc", "abc".clip(3))

    @Test
    fun `long text is cut`() = assertEquals("ab", "abc".clip(2))

    @Test
    fun `an emoji on the edge is left out, not cut in half`() {
        assertEquals("ab", "ab😀c".clip(3))
        assertEquals("ab😀", "ab😀c".clip(4))
    }

    @Test
    fun `nothing fits in zero`() = assertEquals("", "😀".clip(0))
}
