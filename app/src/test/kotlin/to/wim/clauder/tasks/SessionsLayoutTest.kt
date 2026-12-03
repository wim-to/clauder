package to.wim.clauder.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import to.wim.clauder.tasks.ThreadStatus.Section

class SessionsLayoutTest {
    private fun list(key: String, status: ThreadStatus, updatedAt: String, step: TaskStatus = TaskStatus.Pending) = TaskList(
        key, key, null, status.state, 1, updatedAt, tasks = listOf(TaskItem("1", "t", step)), status = status,
    )

    @Test
    fun `threads go into their status's section, newest first`() {
        val needsYou = list("needsYou", ThreadStatus.NeedsYou, "2026-12-02T14:00:00Z")
        val action = list("action", ThreadStatus.RequiresAction, "2026-12-02T14:30:00Z")
        val longWait = list("longWait", ThreadStatus.NeedsYou, "2026-11-30T10:00:00Z")
        val running = list("running", ThreadStatus.Working, "2026-12-02T14:50:00Z")
        val review = list("review", ThreadStatus.ReadyForReview, "2026-12-02T12:00:00Z")
        val failed = list("failed", ThreadStatus.Failed, "2026-12-02T10:00:00Z")
        val idle = list("idle", ThreadStatus.Idle, "2026-12-02T11:00:00Z")
        val paused = list("paused", ThreadStatus.Paused, "2026-12-01T11:00:00Z")
        val resolved = list("resolved", ThreadStatus.Resolved, "2026-12-02T09:00:00Z")
        val completed = list("completed", ThreadStatus.Completed, "2026-12-01T20:00:00Z")
        val archived = list("archived", ThreadStatus.Archived, "2026-12-02T14:59:00Z")
        val layout = SessionsLayout.layout(
            listOf(completed, needsYou, running, longWait, resolved, idle, action, review, failed, paused, archived),
        )
        // A long wait stays with the other waits: there is no fold for old threads.
        assertEquals(listOf("action", "needsYou", "longWait"), layout.of(Section.WaitingOnYou).map { it.key })
        assertEquals(listOf("running"), layout.of(Section.Working).map { it.key })
        assertEquals(listOf("review"), layout.of(Section.ReadyForReview).map { it.key })
        assertEquals(listOf("failed"), layout.of(Section.Failed).map { it.key })
        assertEquals(listOf("idle", "paused"), layout.of(Section.Idle).map { it.key })
        assertEquals(listOf("resolved", "completed"), layout.of(Section.Resolved).map { it.key })
        // Archived threads have no section.
        assertTrue(layout.sections.values.flatten().none { it.key == "archived" })
    }

    @Test
    fun `an idle thread stays idle, even with a step in progress`() {
        val between = list("between", ThreadStatus.Idle, "2026-12-02T14:00:00Z", TaskStatus.InProgress)
        val layout = SessionsLayout.layout(listOf(between))
        assertEquals(listOf("between"), layout.of(SessionsLayout.Section.Idle).map { it.key })
        assertTrue(layout.of(SessionsLayout.Section.Working).isEmpty())
    }

    @Test
    fun `a time that can't be read counts as recent`() {
        val unknown = list("unknown", ThreadStatus.Resolved, "soon")
        val older = list("older", ThreadStatus.Resolved, "2026-12-02T14:00:00Z")
        assertEquals(listOf("unknown", "older"), SessionsLayout.layout(listOf(older, unknown)).of(SessionsLayout.Section.Resolved).map { it.key })
    }

    @Test
    fun `rows follow the section order, with a header per section and working in one panel`() {
        val waiting = list("w", ThreadStatus.NeedsYou, "2026-12-02T14:00:00Z")
        val running = list("r", ThreadStatus.Working, "2026-12-02T14:00:00Z")
        val review = list("v", ThreadStatus.ReadyForReview, "2026-12-02T14:00:00Z")
        val done = list("d", ThreadStatus.Resolved, "2026-11-01T10:00:00Z")
        val layout = SessionsLayout.layout(listOf(done, review, waiting, running))
        assertEquals(
            listOf(
                SessionsLayout.Row.Header(Section.WaitingOnYou, 1),
                SessionsLayout.Row.Thread(Section.WaitingOnYou, waiting),
                SessionsLayout.Row.Header(Section.Working, 1),
                SessionsLayout.Row.WorkingPanel(listOf(running)),
                SessionsLayout.Row.Header(Section.ReadyForReview, 1),
                SessionsLayout.Row.Thread(Section.ReadyForReview, review),
                SessionsLayout.Row.Header(Section.Resolved, 1),
                SessionsLayout.Row.Thread(Section.Resolved, done),
            ),
            SessionsLayout.rows(layout),
        )
    }

    @Test
    fun `any section folds to its header`() {
        val waiting = list("w", ThreadStatus.NeedsYou, "2026-12-02T14:00:00Z")
        val running = list("r", ThreadStatus.Working, "2026-12-02T14:00:00Z")
        val layout = SessionsLayout.layout(listOf(waiting, running))
        val collapsed = SessionsLayout.toggle(emptySet(), Section.Working)
        assertEquals(
            listOf(
                SessionsLayout.Row.Header(Section.WaitingOnYou, 1),
                SessionsLayout.Row.Thread(Section.WaitingOnYou, waiting),
                SessionsLayout.Row.Header(Section.Working, 1, open = false),
            ),
            SessionsLayout.rows(layout, collapsed),
        )
        assertEquals(emptySet<Section>(), SessionsLayout.toggle(collapsed, Section.Working))
    }

    @Test
    fun `resolved shows its newest five, then show more`() {
        val resolved = (1..8).map { list("d$it", ThreadStatus.Resolved, "2026-12-0${9 - it}T10:00:00Z") }
        val layout = SessionsLayout.layout(resolved.shuffled())
        val rows = SessionsLayout.rows(layout)
        assertEquals(SessionsLayout.Row.Header(Section.Resolved, 8), rows.first())
        assertEquals(listOf("d1", "d2", "d3", "d4", "d5"), SessionsLayout.shownLists(rows).map { it.key })
        assertEquals(SessionsLayout.Row.More(Section.Resolved, 3), rows.last())
        val all = SessionsLayout.rows(layout, allResolved = true)
        assertEquals(8, SessionsLayout.shownLists(all).size)
        assertTrue(all.none { it is SessionsLayout.Row.More })
    }

    @Test
    fun `exactly five resolved threads need no show more`() {
        val resolved = (1..5).map { list("d$it", ThreadStatus.Resolved, "2026-12-0${it}T10:00:00Z") }
        assertTrue(SessionsLayout.rows(SessionsLayout.layout(resolved)).none { it is SessionsLayout.Row.More })
    }

    @Test
    fun `folded sections survive as text`() {
        val collapsed = setOf(Section.Resolved, Section.Working)
        assertEquals(collapsed, SessionsLayout.decode(SessionsLayout.encode(collapsed)))
        assertEquals(emptySet<Section>(), SessionsLayout.decode(""))
        assertEquals(setOf(Section.Idle), SessionsLayout.decode("Idle,Gone"))
    }

    @Test
    fun `keys are unique`() {
        val layout = SessionsLayout.layout(
            listOf(list("a", ThreadStatus.NeedsYou, "2026-12-02T14:00:00Z")) +
                (1..7).map { list("b$it", ThreadStatus.Resolved, "2026-12-02T1$it:00:00Z") },
        )
        val keys = SessionsLayout.rows(layout).map(SessionsLayout::key)
        assertEquals(keys.size, keys.toSet().size)
        assertTrue(SessionsLayout.layout(emptyList()).isEmpty)
    }

    @Test
    fun `select all and section headers pick only the threads shown`() {
        val wait = list("wait", ThreadStatus.NeedsYou, "2026-12-02T14:00:00Z")
        val run1 = list("run1", ThreadStatus.Working, "2026-12-02T14:50:00Z")
        val run2 = list("run2", ThreadStatus.Working, "2026-12-02T14:40:00Z")
        val done = list("done", ThreadStatus.Resolved, "2026-12-02T09:00:00Z")
        val layout = SessionsLayout.layout(listOf(wait, run1, run2, done))
        val folded = SessionsLayout.rows(layout, setOf(Section.Resolved))
        assertEquals(listOf("wait", "run1", "run2"), SessionsLayout.shownLists(folded).map { it.key })
        assertEquals(listOf("run1", "run2"), SessionsLayout.sectionKeys(folded, Section.Working))
        assertEquals(emptyList<String>(), SessionsLayout.sectionKeys(folded, Section.Resolved))
        val open = SessionsLayout.rows(layout)
        assertEquals(listOf("done"), SessionsLayout.sectionKeys(open, Section.Resolved))
        assertEquals(4, SessionsLayout.shownLists(open).size)
    }
}
