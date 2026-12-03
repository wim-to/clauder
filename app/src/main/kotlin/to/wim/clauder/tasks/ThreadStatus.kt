package to.wim.clauder.tasks

/**
 * A thread's or session's status, read literally from one claude.ai field and named with the word
 * the Claude app itself shows for that value. Clauder has no states of its own: nothing is guessed
 * from silence, events or background work. Every label, section, notification channel and alert
 * comes from this.
 *
 * A project thread (the Claude app's thread chips):
 * - [NeedsYou] "Needs you": `thread_status` needs_input, or a bound session's `status_bucket`
 *   blocked.
 * - [Working] "Working": `thread_status` working, or a bound session's bucket working.
 * - [ReadyForReview] "Ready for review": a bound session's bucket review_ready.
 * - [Idle] "Idle": `thread_status` idle.
 * - [Failed] "Failed": `thread_status` failed, or a bound session's bucket failed.
 * - [Resolved] "Resolved": `thread_status` resolved.
 * - [Archived] "Archived": `thread_status` archived.
 *
 * A plain Code session (the Claude app's session filter), from its `status_bucket`:
 * - [NeedsInput] "Needs input": blocked.
 * - [ReadyForReview] "Ready for review": review_ready.
 * - [Working] "Working": working.
 * - [Completed] "Completed": completed.
 * - [Failed] "Failed": failed.
 * - [Archived] "Archived": session `status` archived.
 * - [Idle] "Idle": no bucket.
 *
 * [state] is the coarse state the rest of the app works with (who acts next).
 */
enum class ThreadStatus(val state: SessionState, val section: Section?) {
    NeedsYou(SessionState.Waiting, Section.WaitingOnYou),
    NeedsInput(SessionState.Waiting, Section.WaitingOnYou),
    ReadyForReview(SessionState.Waiting, Section.ReadyForReview),
    Working(SessionState.Running, Section.Working),
    Idle(SessionState.Idle, Section.Idle),
    Failed(SessionState.Ended, Section.Failed),
    Resolved(SessionState.Done, Section.Resolved),
    Completed(SessionState.Done, Section.Resolved),

    /** Not shown on the Sessions screen, as in the Claude app's own lists. */
    Archived(SessionState.Ended, null),
    ;

    /**
     * The Sessions screen's sections, top to bottom, named as the Claude app names its thread
     * list's sections: Waiting on you, Working, Ready for review, Failed, Idle and Resolved.
     */
    enum class Section { WaitingOnYou, Working, ReadyForReview, Failed, Idle, Resolved }

    companion object {
        /** The status for a row that only says its coarse [state] (one made before claude.ai's own
         * values were kept, or in a test). */
        fun of(state: SessionState): ThreadStatus = when (state) {
            SessionState.Waiting -> NeedsYou
            SessionState.Running -> Working
            SessionState.Idle -> Idle
            SessionState.Done -> Resolved
            SessionState.Ended -> Archived
        }
    }
}
