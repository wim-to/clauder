package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtrasTest {
    @Test
    fun `a plain alert that was swiped away only comes back for news or when the app took it away`() {
        // A silent redraw leaves a swiped plain alert alone.
        assertFalse(NotificationPlan.posts(alert = false, plain = true, showing = false, restore = false))
        assertTrue(NotificationPlan.posts(alert = true, plain = true, showing = false, restore = false))
        assertTrue(NotificationPlan.posts(alert = false, plain = true, showing = true, restore = false))
        // A Resolved that failed, a mute that was lifted, alerts switched back on.
        assertTrue(NotificationPlan.posts(alert = false, plain = true, showing = false, restore = true))
        // A Live Update is always kept up to date.
        assertTrue(NotificationPlan.posts(alert = false, plain = false, showing = false, restore = false))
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
        assertEquals(2, summary.done)
        assertEquals(4, summary.total)
        assertTrue(Summary.from(listOf(session("c", SessionState.Idle, TaskStatus.Pending)), emptySet(), now).isEmpty)
    }

    @Test
    fun `in summary mode only a session that waits for you gets its own notification`() {
        assertTrue(NotificationPlan.individual(session(), emptySet(), NotifyPrefs(summary = false), nowMillis = now))
        assertFalse(NotificationPlan.individual(session(), emptySet(), NotifyPrefs(summary = true), nowMillis = now))
        assertTrue(NotificationPlan.individual(session(state = SessionState.Waiting), emptySet(), NotifyPrefs(summary = true), nowMillis = now))
        assertFalse(NotificationPlan.individual(session(state = SessionState.Waiting), setOf("k"), NotifyPrefs(summary = true), nowMillis = now))
    }

    @Test
    fun `with the waiting alerts off, the summary alone shows a session that waits for you`() {
        val quiet = NotifyPrefs(summary = true, waitingAlerts = false)
        assertFalse(NotificationPlan.individual(session(state = SessionState.Waiting), emptySet(), quiet, nowMillis = now))
        // One notification per session stays as it is, only without the alert.
        assertTrue(NotificationPlan.individual(session(state = SessionState.Waiting), emptySet(), NotifyPrefs(waitingAlerts = false), nowMillis = now))
    }

    @Test
    fun `only a session that needs an answer alerts with a sound`() {
        val waiting = LiveUpdate.Status.Waiting
        assertEquals(NotificationPlan.Kind.Urgent, NotificationPlan.kind(waiting, ThreadStatus.NeedsYou, NotifyPrefs()))
        assertEquals(NotificationPlan.Kind.Urgent, NotificationPlan.kind(waiting, ThreadStatus.NeedsInput, NotifyPrefs()))
        assertEquals(NotificationPlan.Kind.Progress, NotificationPlan.kind(waiting, ThreadStatus.NeedsYou, NotifyPrefs(waitingAlerts = false)))
        assertEquals(NotificationPlan.Kind.Progress, NotificationPlan.kind(LiveUpdate.Status.Tasks, ThreadStatus.Working, NotifyPrefs()))
    }

    @Test
    fun `every status that notifies has a channel of its own`() {
        val ids = NotificationPlan.CHANNEL_STATUSES.map { NotificationPlan.channelId(it) }
        assertEquals(listOf("needs_you", "needs_input", "ready_for_review", "working"), ids)
        assertEquals(NotificationPlan.SUMMARY_CHANNEL, NotificationPlan.channelId(ThreadStatus.Idle))
        assertEquals(NotificationPlan.SUMMARY_CHANNEL, NotificationPlan.channelId(ThreadStatus.Resolved))
    }

    @Test
    fun `only the channels where Claude waits for an answer make a sound`() {
        assertTrue(NotificationPlan.sounds("needs_you"))
        assertTrue(NotificationPlan.sounds("needs_input"))
        listOf("ready_for_review", "working", "pull_requests", "project_chat", NotificationPlan.SUMMARY_CHANNEL)
            .forEach { assertFalse(it, NotificationPlan.sounds(it)) }
    }

    @Test
    fun `every notification of an open thread has Check off and Mute, after what there is to open`() {
        val both = listOf(NotificationPlan.Button.CheckOff, NotificationPlan.Button.Mute)
        assertEquals(listOf(NotificationPlan.Button.Answer) + both, NotificationPlan.buttons(asks = true, hasPr = false, open = true))
        assertEquals(listOf(NotificationPlan.Button.Answer) + both, NotificationPlan.buttons(asks = true, hasPr = true, open = true))
        assertEquals(listOf(NotificationPlan.Button.OpenPr) + both, NotificationPlan.buttons(asks = false, hasPr = true, open = true))
        assertEquals(both, NotificationPlan.buttons(asks = false, hasPr = false, open = true))
        // A merged pull request of a thread that is already checked off only opens.
        assertEquals(listOf(NotificationPlan.Button.OpenPr), NotificationPlan.buttons(asks = false, hasPr = true, open = false))
    }

    @Test
    fun `a result to review shows quietly`() {
        val waiting = LiveUpdate.Status.Waiting
        assertEquals(NotificationPlan.Kind.Quiet, NotificationPlan.kind(waiting, ThreadStatus.ReadyForReview, NotifyPrefs()))
        assertEquals(NotificationPlan.Kind.Progress, NotificationPlan.kind(waiting, ThreadStatus.ReadyForReview, NotifyPrefs(waitingAlerts = false)))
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
    fun `the summary bar has one block per session, coloured by state, with a dot at its progress`() {
        val summary = Summary.from(
            listOf(
                session("a", SessionState.Running, TaskStatus.Completed, TaskStatus.Completed, TaskStatus.InProgress, TaskStatus.Pending),
                session("b", SessionState.Waiting, TaskStatus.Completed, TaskStatus.Pending),
                session("c", SessionState.Running, TaskStatus.Completed, TaskStatus.Pending, pr = pr),
            ),
            muted = emptySet(),
            nowMillis = now,
        )
        val bar = SummaryBar.from(summary, now)
        assertEquals(listOf(SummaryBar.Kind.Waiting, SummaryBar.Kind.Working, SummaryBar.Kind.Holding), bar.blocks)
        assertEquals(listOf(50, 150, 250), bar.points)
        assertEquals(300, bar.max)
    }

    @Test
    fun `a dot at the start or end of a session stays inside its block`() {
        val summary = Summary.from(
            listOf(
                session("a", SessionState.Running, TaskStatus.InProgress, TaskStatus.Pending),
                session("b", SessionState.Running, TaskStatus.Completed, TaskStatus.Completed),
            ),
            muted = emptySet(),
            nowMillis = now,
        )
        assertEquals(listOf(10, 190), SummaryBar.from(summary, now).points)
    }

    @Test
    fun `the summary names the sessions in the bar's order, short enough to share one line`() {
        val summary = Summary.from(
            listOf(
                session("a").copy(title = "Redesign app icons as a cohesive set"),
                session("b", SessionState.Waiting).copy(title = "Icons"),
            ),
            muted = emptySet(),
            nowMillis = now,
        )
        assertEquals(listOf("Icons", "Redesign app icons…"), summary.names)
    }

    @Test
    fun `the summary names each project once, in the bar's order, with how many sessions it has`() {
        val summary = Summary.from(
            listOf(
                session("a").copy(project = "Clauder", repo = "clauder"),
                session("b", SessionState.Waiting).copy(project = "Snoozer"),
                session("c").copy(repo = "rss-reader"),
                session("d", SessionState.Waiting).copy(project = "Clauder"),
                session("e").copy(title = "Loose thread"),
            ),
            muted = emptySet(),
            nowMillis = now,
        )
        assertEquals(listOf("Snoozer", "Clauder ×2", "rss-reader", "Loose thread"), summary.names)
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


    @Test
    fun `swiped alerts only come back when a setting change makes them due`() {
        val perSession = NotifyPrefs(summary = false, waitingAlerts = true)
        assertTrue(NotificationPlan.restores(perSession.copy(waitingAlerts = false), perSession))
        assertTrue(NotificationPlan.restores(perSession.copy(summary = true), perSession))
        assertFalse(NotificationPlan.restores(perSession, perSession.copy(waitingAlerts = false)))
        assertFalse(NotificationPlan.restores(perSession, perSession.copy(summary = true)))
    }
}
