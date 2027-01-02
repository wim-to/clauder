package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun `the refresh sign shows for a pull and when the app opens`() {
        assertTrue(ReadState.showsSign(pulled = true, opening = false, needsSignIn = false, hasContent = true))
        assertTrue(ReadState.showsSign(pulled = false, opening = true, needsSignIn = false, hasContent = true))
        assertFalse(ReadState.showsSign(pulled = false, opening = false, needsSignIn = false, hasContent = true))
    }

    @Test
    fun `no refresh sign over placeholders, or at opening with a sign-in that ended`() {
        assertFalse(ReadState.showsSign(pulled = true, opening = true, needsSignIn = false, hasContent = false))
        assertFalse(ReadState.showsSign(pulled = false, opening = true, needsSignIn = true, hasContent = true))
        assertTrue(ReadState.showsSign(pulled = true, opening = false, needsSignIn = true, hasContent = true))
    }
}
