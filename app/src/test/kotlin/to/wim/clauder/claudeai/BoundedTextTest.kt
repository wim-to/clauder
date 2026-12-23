package to.wim.clauder.claudeai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.StringReader

class BoundedTextTest {
    @Test
    fun `an answer within the limit is read whole, a larger one not at all`() {
        assertEquals("", BoundedText.read(StringReader(""), 10))
        assertEquals("0123456789", BoundedText.read(StringReader("0123456789"), 10))
        assertNull(BoundedText.read(StringReader("0123456789x"), 10))
        val large = "é".repeat(20_000)
        assertEquals(large, BoundedText.read(StringReader(large), 20_000))
        assertNull(BoundedText.read(StringReader(large), 19_999))
    }

    @Test
    fun `stream lines are read one by one, and one that is too long is cut without ending the reading`() {
        val reader = StringReader("event: a\r\ndata: {}\n\nlast")
        assertEquals(listOf("event: a", "data: {}", "", "last", null), (1..5).map { BoundedText.line(reader, 100) })
        val long = StringReader("x".repeat(250) + "\nevent: next\n\n")
        assertEquals(listOf("x".repeat(100), "event: next", "", null), (1..4).map { BoundedText.line(long, 100) })
        assertEquals("x".repeat(100), BoundedText.line(StringReader("x".repeat(100) + "\n"), 100))
    }
}
