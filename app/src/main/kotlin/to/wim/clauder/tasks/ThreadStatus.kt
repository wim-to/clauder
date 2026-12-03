package to.wim.clauder.tasks

/**
 * A thread's or session's status as claude.ai's endpoints report it, one value per word the Claude
 * app itself shows for it. Every label, section and notification in Clauder comes from this, so
 * the app speaks the endpoints' language and has no states of its own.
 *
 * - [NeedsYou]: `thread_status` needs_input, or `status_bucket` blocked ("Needs you").
 * - [RequiresAction]: `worker_status` requires_action, such as a permission ("Requires action").
 * - [ReadyForReview]: `status_bucket` review_ready ("Ready for review").
 * - [Working]: `thread_status` or `status_bucket` working, or `worker_status` running ("Working").
 * - [Idle]: `thread_status` idle, or `worker_status` idle ("Idle").
 * - [Paused]: session `status` paused ("Paused").
 * - [Failed]: `status_bucket` failed, or session `status` failed ("Failed").
 * - [Resolved]: `thread_status` resolved ("Resolved").
 * - [Completed]: a plain session's `status_bucket` completed ("Completed").
 * - [Archived]: `thread_status` or session `status` archived ("Archived").
 *
 * [state] is the coarse state the rest of the app works with (who acts next).
 */
enum class ThreadStatus(val state: SessionState, val section: Section?) {
    NeedsYou(SessionState.Waiting, Section.WaitingOnYou),
    RequiresAction(SessionState.Waiting, Section.WaitingOnYou),
    ReadyForReview(SessionState.Waiting, Section.ReadyForReview),
    Working(SessionState.Running, Section.Working),
    Idle(SessionState.Idle, Section.Idle),
    Paused(SessionState.Idle, Section.Idle),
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
