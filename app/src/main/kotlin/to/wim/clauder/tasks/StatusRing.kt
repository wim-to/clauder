package to.wim.clauder.tasks

/**
 * The status glyph every thread shows: the app icon's segmented ring. Filled segments are steps
 * (or tasks) done, the [active] one is the step Claude is on now, and the middle says the rest: a
 * dot when it waits for you, a check when it is done. Worked out without Android types so it can
 * be unit tested; `StatusRingGlyph` draws it.
 */
data class StatusRing(val segments: Int, val done: Int, val active: Int?, val kind: Kind) {
    enum class Kind { YourTurn, Working, Done, Idle, Error }

    companion object {
        /** More segments than this get too thin to tell apart at row size, so longer lists scale. */
        const val MAX_SEGMENTS = 8

        fun of(list: TaskList): StatusRing {
            val kind = when {
                list.stoppedByError || list.apiStatus == ThreadStatus.Failed -> Kind.Error
                list.state == SessionState.Ended -> if (list.endedEarly) Kind.Idle else Kind.Done
                else -> kindOf(list.state)
            }
            val total = list.items.size
            // A thread only claude.ai knows has no steps: one whole ring.
            if (total == 0) return whole(kind)
            val segments = minOf(total, MAX_SEGMENTS)
            val done = if (kind == Kind.Done) segments else scale(list.doneCount, total, segments)
            val active = if (kind != Kind.Working) {
                null
            } else {
                val index = list.items.indexOfFirst { it.status == TaskStatus.InProgress }.takeIf { it >= 0 } ?: list.doneCount
                if (index >= total) null else minOf(scale(index, total, segments), segments - 1)
            }
            return StatusRing(segments, done, active, kind)
        }

        /** A thread known only by its status, such as a row on a project's page: one whole ring. */
        fun forStatus(status: ThreadStatus): StatusRing = whole(if (status == ThreadStatus.Failed) Kind.Error else kindOf(status.state))

        /**
         * A project: one segment per open thread (at most eight), filled for the ones that wait for
         * you or are being worked on. The middle has a dot while any thread waits for you; a
         * project with nothing open is one quiet ring.
         */
        fun forProject(waiting: Int, working: Int, open: Int): StatusRing {
            val kind = when {
                waiting > 0 -> Kind.YourTurn
                working > 0 -> Kind.Working
                else -> Kind.Idle
            }
            if (open <= 0) return StatusRing(1, 0, null, kind)
            val segments = minOf(open, MAX_SEGMENTS)
            val busy = minOf(waiting + working, open)
            return StatusRing(segments, scaleUp(busy, open, segments), null, kind)
        }

        private fun kindOf(state: SessionState): Kind = when (state) {
            SessionState.Waiting -> Kind.YourTurn
            SessionState.Running -> Kind.Working
            SessionState.Done, SessionState.Ended -> Kind.Done
            SessionState.Idle -> Kind.Idle
        }

        private fun whole(kind: Kind) = StatusRing(1, if (kind == Kind.Done) 1 else 0, if (kind == Kind.Working) 0 else null, kind)

        /** Like [scale], but one busy thread always shows as at least one segment. */
        private fun scaleUp(count: Int, total: Int, segments: Int): Int =
            if (count == 0) 0 else maxOf(1, scale(count, total, segments))

        /** [count] out of [total], as a whole number of [segments], rounded down so a ring never
         * looks further along than the list is. */
        private fun scale(count: Int, total: Int, segments: Int): Int =
            if (total <= segments) count else count * segments / total
    }
}
