package to.wim.clauder.ui.tasks

import androidx.annotation.StringRes
import to.wim.clauder.R
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.tasks.ThreadStatus

/** The word the Claude app shows for [status], shared by the screens, the widgets and the
 * notifications. */
@StringRes
fun statusLabelRes(status: ThreadStatus): Int = when (status) {
    ThreadStatus.NeedsYou -> R.string.status_needs_you
    ThreadStatus.RequiresAction -> R.string.status_requires_action
    ThreadStatus.ReadyForReview -> R.string.status_ready_for_review
    ThreadStatus.Working -> R.string.status_working
    ThreadStatus.Idle -> R.string.status_idle
    ThreadStatus.Paused -> R.string.status_paused
    ThreadStatus.Failed -> R.string.status_failed
    ThreadStatus.Resolved -> R.string.status_resolved
    ThreadStatus.Completed -> R.string.status_completed
    ThreadStatus.Archived -> R.string.status_archived
}

/** The word for a thread's status. */
@StringRes
fun statusLabelRes(list: TaskList): Int = statusLabelRes(list.apiStatus)

/** The title of a Sessions screen section, as the Claude app titles its thread list's sections. */
@StringRes
fun sectionLabelRes(section: ThreadStatus.Section): Int = when (section) {
    ThreadStatus.Section.WaitingOnYou -> R.string.section_waiting_on_you
    ThreadStatus.Section.Working -> R.string.status_working
    ThreadStatus.Section.ReadyForReview -> R.string.status_ready_for_review
    ThreadStatus.Section.Failed -> R.string.status_failed
    ThreadStatus.Section.Idle -> R.string.status_idle
    ThreadStatus.Section.Resolved -> R.string.status_resolved
}
