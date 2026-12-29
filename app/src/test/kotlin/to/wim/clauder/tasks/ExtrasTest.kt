package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtrasTest {
    @Test
    fun `a notification that was swiped away only comes back for news or when the app took it away`() {
        // A silent redraw leaves a swiped one alone.
        assertFalse(NotificationPlan.posts(alert = false, showing = false, restore = false))
        assertTrue(NotificationPlan.posts(alert = true, showing = false, restore = false))
        assertTrue(NotificationPlan.posts(alert = false, showing = true, restore = false))
        // A Resolved that failed, a mute that was lifted, notifications allowed again.
        assertTrue(NotificationPlan.posts(alert = false, showing = false, restore = true))
    }

    @Test
    fun `a Live Update shows when its steps appear and when its status changes, not for every other change`() {
        val working = session()
        assertTrue(NotificationPlan.newLiveUpdate(null, working))
        assertTrue(NotificationPlan.newLiveUpdate(working.copy(tasks = emptyList(), steps = emptyList()), working))
        assertTrue(NotificationPlan.newLiveUpdate(working, working.copy(state = SessionState.Waiting, status = ThreadStatus.ReadyForReview)))
        // Read in the Claude app, a new one-line status: one that was swiped away stays away.
        assertFalse(NotificationPlan.newLiveUpdate(working, working.copy(unread = true, need = "Something")))
        assertFalse(NotificationPlan.newLiveUpdate(null, working.copy(tasks = emptyList(), steps = emptyList())))
    }

    @Test
    fun `resolving from a notification needs an unlocked phone`() {
        assertTrue(NotificationPlan.RESOLVE_NEEDS_UNLOCK)
    }

    private val now = java.time.Instant.parse("2026-11-22T14:00:00Z").toEpochMilli()

    private fun session(
        key: String = "k",
        state: SessionState = SessionState.Running,
        vararg steps: TaskStatus = arrayOf(TaskStatus.Completed, TaskStatus.Pending),
        pr: PullRequest? = null,
        wakeAt: String? = null,
        helpers: Int = 0,
    ) = TaskList(
        key = key, title = "T $key", url = "https://claude.ai/code/session_$key", state = state, seq = 1,
        updatedAt = "2026-11-22T13:59:00Z", tasks = emptyList(),
        steps = steps.mapIndexed { i, s -> TaskItem("plan:$i", "step $i", s) },
        pr = pr, wakeAt = wakeAt, helpers = helpers,
    )

    private val pr = PullRequest(22, "https://github.com/wimvdon/clauder/pull/22", PrState.Open, CiState.Running)

    @Test
    fun `a working session says what it waits on`() {
        assertEquals(LiveUpdate.Holding.Ci, LiveUpdate.from(session(pr = pr), now)!!.holding)
        val reminder = LiveUpdate.from(session(wakeAt = "2026-11-22T19:00:00Z"), now)!!
        assertEquals(LiveUpdate.Holding.Reminder, reminder.holding)
        assertEquals(java.time.Instant.parse("2026-11-22T19:00:00Z").toEpochMilli(), reminder.wakeAtMillis)
        assertNull(LiveUpdate.from(session(wakeAt = "2026-11-22T10:00:00Z"), now)!!.holding)
        assertEquals(LiveUpdate.Holding.Helpers, LiveUpdate.from(session(helpers = 3), now)!!.holding)
        // A passed CI is nothing to wait on.
        assertNull(LiveUpdate.from(session(pr = pr.copy(ci = CiState.Passed)), now)!!.holding)
        // Waiting for you says so itself.
        assertNull(LiveUpdate.from(session(state = SessionState.Waiting, pr = pr), now)!!.holding)
    }

    @Test
    fun `the notification offers the PR, and finished is silent`() {
        val update = LiveUpdate.from(session(pr = pr), now)!!
        assertEquals("https://github.com/wimvdon/clauder/pull/22", update.prUrl)
        assertEquals(22, update.prNumber)
        assertFalse(update.silent)
        assertTrue(LiveUpdate.from(session("k", SessionState.Done, TaskStatus.Completed), now)!!.silent)
    }

    @Test
    fun `the summary counts working and waiting sessions, waiting first, without muted ones`() {
        val summary = Summary.from(
            listOf(
                session("a"),
                session("b", SessionState.Waiting),
                session("c", SessionState.Idle, TaskStatus.Pending),
                session("d", SessionState.Done, TaskStatus.Completed),
                session("e"),
            ),
            muted = setOf("e"),
            nowMillis = now,
        )
        assertEquals(1, summary.working)
        assertEquals(1, summary.waiting)
        assertEquals(listOf("b", "a"), summary.active.map { it.key })
        assertTrue(Summary.from(listOf(session("c", SessionState.Idle, TaskStatus.Pending)), emptySet(), now).isEmpty)
    }

    @Test
    fun `only a session that needs an answer alerts with a sound`() {
        val waiting = LiveUpdate.Status.Waiting
        assertEquals(NotificationPlan.Kind.Urgent, NotificationPlan.kind(waiting, ThreadStatus.NeedsYou))
        assertEquals(NotificationPlan.Kind.Urgent, NotificationPlan.kind(waiting, ThreadStatus.NeedsInput))
        assertEquals(NotificationPlan.Kind.Progress, NotificationPlan.kind(LiveUpdate.Status.Tasks, ThreadStatus.Working))
    }

    @Test
    fun `every status that notifies has a channel of its own`() {
        val ids = NotificationPlan.CHANNEL_STATUSES.map { NotificationPlan.channelId(it) }
        assertEquals(listOf("needs_you", "needs_input", "failed", "ready_for_review", "working"), ids)
        assertEquals("working", NotificationPlan.channelId(ThreadStatus.Idle))
        assertEquals("working", NotificationPlan.channelId(ThreadStatus.Resolved))
        assertEquals("working", NotificationPlan.channelId(ThreadStatus.Landing))
    }

    @Test
    fun `only the channels where Claude can't go on without the person make a sound`() {
        assertTrue(NotificationPlan.sounds("needs_you"))
        assertTrue(NotificationPlan.sounds("needs_input"))
        assertTrue(NotificationPlan.sounds("failed"))
        listOf("ready_for_review", "working", "pull_requests", "project_chat")
            .forEach { assertFalse(it, NotificationPlan.sounds(it)) }
    }

    @Test
    fun `every notification of an open thread has Check off and Mute, after what there is to open`() {
        val both = listOf(NotificationPlan.Button.CheckOff, NotificationPlan.Button.Mute)
        assertEquals(listOf(NotificationPlan.Button.Answer) + both, NotificationPlan.buttons(asks = true, hasPr = false, open = true))
        assertEquals(listOf(NotificationPlan.Button.Answer) + both, NotificationPlan.buttons(asks = true, hasPr = true, open = true))
        assertEquals(listOf(NotificationPlan.Button.OpenPr) + both, NotificationPlan.buttons(asks = false, hasPr = true, open = true))
        assertEquals(both, NotificationPlan.buttons(asks = false, hasPr = false, open = true))
        // After an error there is nothing to answer.
        assertEquals(listOf(NotificationPlan.Button.Open) + both, NotificationPlan.buttons(asks = true, hasPr = true, open = true, failed = true))
        // A merged pull request of a thread that is already checked off only opens.
        assertEquals(listOf(NotificationPlan.Button.OpenPr), NotificationPlan.buttons(asks = false, hasPr = true, open = false))
    }

    @Test
    fun `a result to review shows quietly`() {
        val waiting = LiveUpdate.Status.Waiting
        assertEquals(NotificationPlan.Kind.Quiet, NotificationPlan.kind(waiting, ThreadStatus.ReadyForReview))
        assertFalse(NotificationPlan.urgent(ThreadStatus.ReadyForReview))
        assertTrue(NotificationPlan.urgent(ThreadStatus.NeedsYou))
    }

    @Test
    fun `usage reads short`() {
        assertEquals("1.2M", Usage.tokens(1_234_567))
        assertEquals("45k", Usage.tokens(45_300))
        assertEquals("900", Usage.tokens(900))
        assertEquals("$4.10", Usage.dollars(4.1))
    }

    @Test
    fun `a waiting thread alerts once, and not again for a new reply`() {
        val asking = session(state = SessionState.Waiting).copy(need = "Which font?")
        val (first, mark) = AlertLedger.decide(session(), asking, null, now)
        assertTrue(first)
        // Claude goes on while the card is open, the summary arrives or it writes again: no second sound.
        assertFalse(AlertLedger.decide(asking, asking.copy(seq = 2, summary = "Fonts ready"), mark, now).first)
        assertFalse(AlertLedger.decide(asking, asking.copy(need = "Which colour?"), mark, now).first)
        assertFalse(AlertLedger.decide(asking, session(), mark, now).first)
    }

    private val release = WorkflowRun("Release", "https://github.com/wimvdon/clauder/actions/runs/500", CiState.Running)

    @Test
    fun `a running release is what the session waits on`() {
        val running = session().copy(run = release)
        assertEquals(LiveUpdate.Holding.Run, LiveUpdate.from(running, now)!!.holding)
        assertEquals("Release", LiveUpdate.from(running, now)!!.runName)
        // CI on its pull request comes first; a finished run is nothing to wait on.
        assertEquals(LiveUpdate.Holding.Ci, LiveUpdate.from(running.copy(pr = pr), now)!!.holding)
        assertNull(LiveUpdate.from(running.copy(run = release.copy(state = CiState.Passed)), now)!!.holding)
    }
}
