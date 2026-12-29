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
    fun `a resolved thread alerts again when it is reopened`() {
        val result = sounds(working to 0, review to 5 * minute, row(ThreadStatus.Resolved) to 6 * minute, review to 7 * minute)
        assertEquals(listOf(false, true, false, true), result)
    }

    @Test
    fun `a thread resolved on the phone alerts again when it waits again soon after`() {
        // The board only holds working and waiting rows, so a resolved one is never passed to decide:
        // its row just leaves.
        val (_, alerted) = AlertLedger.decide(null, review, null, 0)
        val resolved = AlertLedger.left(alerted, SessionState.Done, 0)
        assertTrue(AlertLedger.decide(null, review, resolved, 10 * minute).first)
        // Gone from claude.ai's list altogether counts the same; one that only went idle does not.
        assertTrue(AlertLedger.decide(null, review, AlertLedger.left(alerted, null, 0), 10 * minute).first)
        assertFalse(AlertLedger.decide(null, review, AlertLedger.left(alerted, SessionState.Idle, 0), 10 * minute).first)
        assertNull(AlertLedger.left(null, SessionState.Done, 0))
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
            "c" to AlertMark(ThreadStatus.NeedsYou, 0L, question = 42, shown = -7),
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

    /** Runs [rows] through [AlertLedger.show] as reads do; [swiped] are the steps before which the person swiped
     * the notification away. Returns whether the notification is there after each. */
    private fun there(vararg rows: TaskList, swiped: Set<Int> = emptySet()): List<Boolean> {
        var previous: TaskList? = null
        var mark = AlertMark()
        var showing = false
        return rows.mapIndexed { i, row ->
            if (i in swiped) showing = false
            val show = AlertLedger.show(previous, row, mark, showing)
            mark = show.mark
            // Without steps a working or idle thread has no notification: Clauder takes it away.
            showing = row.state == SessionState.Waiting && (showing || show.shown)
            previous = row
            showing
        }
    }

    private val laterReview = review.copy(updatedAt = "2026-12-03T10:05:00Z")
    private val idle = row(ThreadStatus.Idle)

    @Test
    fun `a reply already read while the thread still worked shows once it is ready for review`() {
        val ending = working.copy(updatedAt = laterReview.updatedAt)
        assertEquals(listOf(true, false, true), there(review, ending, laterReview))
        assertEquals(listOf(true, false, true), there(review, ending, laterReview, swiped = setOf(1)))
    }

    @Test
    fun `a notification Clauder took away for a moment comes back, one the person swiped away does not`() {
        assertEquals(listOf(true, false, true), there(review, working, review))
        assertEquals(listOf(true, false, true), there(review, idle, review))
        assertEquals(listOf(true, false, false), there(review, working, review, swiped = setOf(1)))
        assertEquals(listOf(true, false, false), there(review, idle, review, swiped = setOf(1)))
        assertEquals(listOf(true, false, false, true), there(review, review, review, laterReview, swiped = setOf(1)))
    }

    @Test
    fun `a new question or error always shows, the same one only again after another turn`() {
        val question = row(ThreadStatus.NeedsYou, "Which one?")
        val failed = row(ThreadStatus.Failed)
        assertEquals(listOf(true, false, true), there(question, question, question.copy(need = "And which size?"), swiped = setOf(1)))
        assertEquals(listOf(true, false, true), there(question, working, question, swiped = setOf(1)))
        assertEquals(listOf(true, false, true), there(question, question, failed, swiped = setOf(1)))
        assertEquals(listOf(true, false, true), there(failed, failed, failed.copy(updatedAt = "2026-12-03T10:05:00Z"), swiped = setOf(1)))
    }

    @Test
    fun `a plain session's result shows after every turn, and not for a later event alone`() {
        val plain = "claudeai:session:s1"
        val result = review.copy(key = plain)
        assertEquals(listOf(true, false, true), there(result, working.copy(key = plain), result, swiped = setOf(1)))
        assertEquals(listOf(true, false), there(result, laterReview.copy(key = plain), swiped = setOf(1)))
    }

    @Test
    fun `only a next reply to review counts as news`() {
        val first = AlertLedger.show(working, review, AlertMark(), showing = false)
        assertFalse(first.news)
        assertTrue(AlertLedger.show(review, laterReview, first.mark, showing = true).news)
        // Taken away and put back: the same reply.
        val away = AlertLedger.show(review, working, first.mark, showing = true).mark
        assertFalse(AlertLedger.show(working, review, away, showing = false).news)
        assertFalse(AlertLedger.show(review, row(ThreadStatus.NeedsYou, "Which one?"), first.mark, showing = true).news)
    }

    @Test
    fun `a long turn that ended idle still makes the next question sound`() {
        val question = row(ThreadStatus.NeedsYou, "Which one?")
        val asked = AlertLedger.decide(null, question, null, 0).second
        val busy = AlertLedger.decide(question, working, asked, minute).second
        val rested = AlertLedger.left(busy, SessionState.Idle, 60 * minute)
        val again = AlertLedger.decide(idle, working, rested, 61 * minute).second
        assertTrue(AlertLedger.decide(working, question, again, 61 * minute + 20_000).first)
        // A short one doesn't.
        val short = AlertLedger.left(busy, SessionState.Idle, 2 * minute)
        assertFalse(AlertLedger.decide(idle, question, short, 3 * minute).first)
    }

    private fun blocked(asked: Long) = row(ThreadStatus.NeedsInput).copy(key = "claudeai:session:s1", asked = asked)

    @Test
    fun `a second question shows and sounds although no read saw Claude work in between`() {
        assertEquals(listOf(true, false, true), there(blocked(0), blocked(0), blocked(5), swiped = setOf(1)))
        assertEquals(listOf(true, false, true, false), sounds(blocked(0) to minute, blocked(0) to 2 * minute, blocked(5) to 6 * minute, blocked(5) to 7 * minute))
        // Within half a minute of the last sound it only shows.
        assertEquals(listOf(true, false), sounds(blocked(0) to 0, blocked(1) to 20_000))
        assertEquals(listOf(true, true), sounds(blocked(0) to 0, blocked(1) to minute))
    }

    @Test
    fun `a question after a quick result sounds again`() {
        val result = review.copy(key = "claudeai:session:s1")
        assertEquals(
            listOf(true, false, false, false, true),
            sounds(blocked(0) to 0, working to minute, result to 2 * minute, working to 3 * minute, blocked(4) to 4 * minute),
        )
    }

    @Test
    fun `a thread still listed keeps its mark however old`() {
        val marks = mapOf("a" to AlertMark(ThreadStatus.ReadyForReview, 0L, shown = 3, asked = 9L), "b" to AlertMark(ThreadStatus.ReadyForReview, 0L))
        assertEquals(marks, AlertLedger.fromJson(AlertLedger.toJson(marks)))
        assertEquals(setOf("a"), AlertLedger.prune(marks, 2 * AlertLedger.FORGET_MS, listed = setOf("a")).keys)
    }

    @Test
    fun `the last places for notifications are kept for questions`() {
        assertTrue(NotificationPlan.fits(NotificationPlan.Kind.Quiet, 17))
        assertFalse(NotificationPlan.fits(NotificationPlan.Kind.Quiet, 18))
        assertTrue(NotificationPlan.fits(NotificationPlan.Kind.Urgent, 24))
    }
}
