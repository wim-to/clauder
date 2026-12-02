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
                list.stoppedByError -> Kind.Error
                list.state == SessionState.Waiting -> Kind.YourTurn
                list.state == SessionState.Running -> Kind.Working
                list.state == SessionState.Done -> Kind.Done
                list.state == SessionState.Ended -> if (list.endedEarly) Kind.Idle else Kind.Done
                else -> Kind.Idle
            }
            val total = list.items.size
            // A thread only claude.ai knows has no steps: one whole ring.
            if (total == 0) return StatusRing(1, if (kind == Kind.Done) 1 else 0, if (kind == Kind.Working) 0 else null, kind)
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

        /** [count] out of [total], as a whole number of [segments], rounded down so a ring never
         * looks further along than the list is. */
        private fun scale(count: Int, total: Int, segments: Int): Int =
            if (total <= segments) count else count * segments / total
    }
}
