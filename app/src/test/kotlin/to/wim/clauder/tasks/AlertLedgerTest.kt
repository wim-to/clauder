package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertLedgerTest {
    private fun row(status: ThreadStatus, need: String? = null) = TaskList(
        key = "claudeai:t1", title = "Fix export", url = null, state = status.state, status = status, seq = 1,
        updatedAt = "2026-12-03T10:00:00Z", tasks = emptyList(), need = need,
    )

    private val working = row(ThreadStatus.Working)
    private val review = row(ThreadStatus.ReadyForReview, need = "Done, PR opened")
    private val minute = 60_000L

    /** Runs [steps] (row, time) through the ledger and returns which ones made a sound. */
    private fun sounds(vararg steps: Pair<TaskList?, Long>): List<Boolean> {
        var previous: TaskList? = null
        var mark: AlertMark? = null
        return steps.map { (row, at) ->
            if (row == null) {
                // The row left the list (idle): the app forgets its working clock.
                mark = mark?.copy(workingSince = null)
                previous = null
                false
            } else {
                val (sound, next) = AlertLedger.decide(previous, row, mark, at)
                mark = next
                previous = row
                sound
            }
        }
    }

    @Test
    fun `the first hand-over alerts`() {
        assertEquals(listOf(false, true), sounds(working to 0, review to 5 * minute))
    }

    @Test
    fun `short wakes that go working and back do not alert again`() {
        val result = sounds(
            working to 0,
            review to 5 * minute,
            working to 6 * minute,
            review to 6 * minute + 20_000,
            working to 10 * minute,
            review to 11 * minute,
        )
        assertEquals(listOf(false, true, false, false, false, false), result)
    }

    @Test
    fun `a real new turn alerts again`() {
        val result = sounds(working to 0, review to 5 * minute, working to 20 * minute, review to 30 * minute)
        assertEquals(listOf(false, true, false, true), result)
    }

    @Test
    fun `an idle flap does not alert again`() {
        val result = sounds(working to 0, review to 5 * minute, null to 6 * minute, review to 7 * minute)
        assertEquals(listOf(false, true, false, false), result)
    }

    @Test
    fun `a wait alerts again only when it gets more urgent`() {
        val result = sounds(
            working to 0,
            review to 5 * minute,
            row(ThreadStatus.NeedsYou, "Which one?") to 6 * minute,
            row(ThreadStatus.NeedsYou, "Which one?") to 7 * minute,
            review to 8 * minute,
            row(ThreadStatus.NeedsYou, "Which one?") to 9 * minute,
        )
        assertEquals(listOf(false, true, true, false, false, false), result)
    }

    @Test
    fun `a question after a result alerts even though the result already did`() {
        val result = sounds(working to 0, review to 5 * minute, working to 6 * minute, row(ThreadStatus.NeedsYou, "Which one?") to 6 * minute + 20_000)
        assertEquals(listOf(false, true, false, true), result)
    }

    @Test
    fun `an error after a question alerts, and a question after an error, but neither twice`() {
        val question = row(ThreadStatus.NeedsYou, "Which one?")
        val failed = row(ThreadStatus.Failed)
        val result = sounds(
            question to 0,
            working to minute,
            failed to minute + 20_000,
            failed to 2 * minute,
            working to 3 * minute,
            failed to 3 * minute + 20_000,
            working to 4 * minute,
            question to 4 * minute + 20_000,
        )
        assertEquals(listOf(true, false, true, false, false, false, false, true), result)
    }

    @Test
    fun `a new reply to review is one with a later reply time`() {
        val later = review.copy(updatedAt = "2026-12-03T10:05:00Z")
        assertTrue(AlertLedger.newReply(review, later))
        assertTrue(AlertLedger.newReply(working, later))
        assertFalse(AlertLedger.newReply(review, review))
        assertFalse(AlertLedger.newReply(null, later))
        // Only a result to review: a question is the urgent channel's, decided by decide().
        assertFalse(AlertLedger.newReply(review, row(ThreadStatus.NeedsYou).copy(updatedAt = "2026-12-03T10:05:00Z")))
        // A plain session's time is its last event, not a reply.
        val session = later.copy(key = "claudeai:session:s1")
        assertFalse(AlertLedger.newReply(review.copy(key = "claudeai:session:s1"), session))
    }

    @Test
    fun `a resolved thread alerts again when it is reopened`() {
        val result = sounds(working to 0, review to 5 * minute, row(ThreadStatus.Resolved) to 6 * minute, review to 7 * minute)
        assertEquals(listOf(false, true, false, true), result)
    }

    @Test
    fun `a thread resolved on the phone alerts again when it waits again soon after`() {
        // The board only holds working and waiting rows, so a resolved one is never passed to decide:
        // its row just leaves.
        val (_, alerted) = AlertLedger.decide(null, review, null, 0)
        val resolved = AlertLedger.left(alerted, SessionState.Done)
        assertTrue(AlertLedger.decide(null, review, resolved, 10 * minute).first)
        // Gone from claude.ai's list altogether counts the same; one that only went idle does not.
        assertTrue(AlertLedger.decide(null, review, AlertLedger.left(alerted, null), 10 * minute).first)
        assertFalse(AlertLedger.decide(null, review, AlertLedger.left(alerted, SessionState.Idle), 10 * minute).first)
        assertNull(AlertLedger.left(null, SessionState.Done))
    }

    @Test
    fun `a thread that waits again hours later alerts again`() {
        val result = sounds(review to 0, working to AlertLedger.RENOTIFY_MS, review to AlertLedger.RENOTIFY_MS + minute)
        assertEquals(listOf(true, false, true), result)
    }

    @Test
    fun `marks survive a restart and old ones are forgotten`() {
        val marks = mapOf(
            "a" to AlertMark(ThreadStatus.ReadyForReview, 3_000L),
            "b" to AlertMark(null, 0L, workingSince = 2_000L),
            "c" to AlertMark(ThreadStatus.NeedsYou, 0L, question = 42),
        )
        val back = AlertLedger.fromJson(AlertLedger.toJson(marks))
        assertEquals(marks, back)
        val kept = AlertLedger.prune(back, AlertLedger.FORGET_MS + 1_500L)
        assertEquals(setOf("a", "b"), kept.keys)
        assertNull(AlertLedger.prune(mapOf("d" to AlertMark()), 0L)["d"])
        assertTrue(AlertLedger.fromJson("not json").isEmpty())
        assertFalse(AlertLedger.fromJson(null).isNotEmpty())
    }

    private fun asks(text: String) = row(ThreadStatus.NeedsYou, text).copy(decision = Decision(text, emptyList()))

    @Test
    fun `another decision card alerts again, however soon, and the same one never does`() {
        val result = sounds(
            asks("Which color?") to 0,
            working to 20_000,
            asks("Which color?") to 40_000,
            working to 60_000,
            asks("Which size?") to 80_000,
            asks("Which size?") to 90_000,
            asks("Merge now?") to 100_000,
        )
        assertEquals(listOf(true, false, false, false, true, false, true), result)
    }

    @Test
    fun `a card read after the alert about it does not sound for it a second time`() {
        val result = sounds(row(ThreadStatus.NeedsYou) to 0, asks("Which color?") to minute, asks("Which size?") to 2 * minute)
        assertEquals(listOf(true, false, true), result)
    }

    @Test
    fun `a thread that newly waits for the person always shows its notification`() {
        val question = row(ThreadStatus.NeedsYou, "Which one?")
        assertTrue(AlertLedger.newWait(working, question))
        assertTrue(AlertLedger.newWait(null, question))
        assertTrue(AlertLedger.newWait(question, question.copy(need = "And which size?")))
        assertTrue(AlertLedger.newWait(question, row(ThreadStatus.Failed)))
        // The same error once more, after another turn.
        val failed = row(ThreadStatus.Failed)
        assertTrue(AlertLedger.newWait(failed, failed.copy(updatedAt = "2026-12-03T10:05:00Z")))
        // Nothing new: one swiped away stays away.
        assertFalse(AlertLedger.newWait(question, question))
        assertFalse(AlertLedger.newWait(failed, failed))
        // A result to review waits for its next reply.
        assertFalse(AlertLedger.newWait(working, review))
        // A plain session has no reply time: its result shows again after a turn.
        val plain = "claudeai:session:s1"
        assertTrue(AlertLedger.newWait(working.copy(key = plain), review.copy(key = plain)))
        assertFalse(AlertLedger.newWait(review.copy(key = plain), review.copy(key = plain)))
        assertFalse(AlertLedger.newWait(null, review.copy(key = plain)))
    }
}
