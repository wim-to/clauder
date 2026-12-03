package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadStateTest {
    @Test
    fun `placeholders show until the first read has finished`() {
        assertEquals(ReadState.Loading, ReadState.of(hasSnapshot = false, firstReadDone = false, refreshing = false))
    }

    @Test
    fun `a first read without an answer is a failure, not endless placeholders`() {
        assertEquals(ReadState.Failed, ReadState.of(hasSnapshot = false, firstReadDone = true, refreshing = false))
    }

    @Test
    fun `retrying after a failure shows placeholders again`() {
        assertEquals(ReadState.Loading, ReadState.of(hasSnapshot = false, firstReadDone = true, refreshing = true))
    }

    @Test
    fun `an answer without rows is empty, also while a refresh runs`() {
        assertEquals(ReadState.Empty, ReadState.of(hasSnapshot = true, firstReadDone = false, refreshing = false))
        assertEquals(ReadState.Empty, ReadState.of(hasSnapshot = true, firstReadDone = true, refreshing = true))
    }
}
