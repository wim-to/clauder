package to.wim.clauder.ui.tasks

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import to.wim.clauder.R
import to.wim.clauder.tasks.CiState
import to.wim.clauder.tasks.LiveUpdate
import to.wim.clauder.tasks.PrState
import to.wim.clauder.tasks.PullRequest
import to.wim.clauder.tasks.Review
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskItem
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.tasks.TaskNotifier
import to.wim.clauder.tasks.TaskStatus
import to.wim.clauder.tasks.Usage

/* Pieces the Sessions screen and the Thread details page share. */

/** Where "Open in Claude" goes for [list]: its thread, or Claude Code when the link isn't Claude's. */
internal fun openUrl(list: TaskList): String = LiveUpdate.from(list)?.openUrl ?: LiveUpdate.CODE_URL

/** Thread titles in rows: the serif face at Title Medium's size, like the app's other titles. */
internal val rowTitleStyle: TextStyle
    @Composable @ReadOnlyComposable
    get() = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif)

/** "12 min. ago" for when [list] last changed, in the phone's language; null when the time can't be read. */
internal fun relativeTime(list: TaskList, nowMillis: Long): String? = list.updatedMillis()?.let {
    DateUtils.getRelativeTimeSpanString(minOf(it, nowMillis), nowMillis, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
}

/** "Step 3 of 5" for the step Claude is on, or the next open one; null without steps. */
@Composable
internal fun stepLabel(list: TaskList): String? {
    if (list.items.isEmpty()) return null
    val index = list.items.indexOfFirst { it.status == TaskStatus.InProgress }.takeIf { it >= 0 } ?: list.doneCount
    return stringResource(R.string.step_of, minOf(index + 1, list.items.size), list.items.size)
}

@Composable
internal fun reviewLabel(review: Review): String = stringResource(
    when (review) {
        Review.Approved -> R.string.pr_review_approved
        Review.ChangesRequested -> R.string.pr_review_changes
    },
)

@Composable
internal fun prLabel(pr: PullRequest): String = when {
    pr.state == PrState.Merged -> stringResource(R.string.pr_merged, pr.number)
    pr.state == PrState.Closed -> stringResource(R.string.pr_closed, pr.number)
    pr.ci == CiState.Running -> stringResource(R.string.pr_ci_running, pr.number)
    pr.ci == CiState.Passed -> stringResource(R.string.pr_ci_passed, pr.number)
    pr.ci == CiState.Failed -> stringResource(R.string.pr_ci_failed, pr.number)
    else -> stringResource(R.string.pr_open, pr.number)
}

@Composable
internal fun usageLabel(list: TaskList): String? =
    if (list.tokens > 0) stringResource(R.string.usage_line, Usage.tokens(list.tokens), Usage.dollars(list.cost)) else null

@Composable
internal fun countsLabel(list: TaskList): String? = if (list.items.isEmpty()) {
    null // a thread only claude.ai reports: Clauder doesn't know its steps
} else {
    pluralStringResource(
        if (list.hasSteps) R.plurals.step_counts else R.plurals.notification_counts,
        list.items.size,
        list.doneCount,
        list.items.size,
    )
}

/** True when the pull request's checks or the workflow run failed, so the line shows in the error colour. */
internal fun failed(list: TaskList): Boolean = list.pr?.ci == CiState.Failed || list.run?.state == CiState.Failed

/** What goes on around the thread in one line: the reminder, the tool Claude runs or what it
 * changed, and the model. Pull requests, runs and usage have their own place. */
@Composable
internal fun activityLine(list: TaskList, nowMillis: Long): String? {
    val context = LocalContext.current
    val update = LiveUpdate.from(list, nowMillis)
    return listOfNotNull(
        update?.holding?.takeIf { it != LiveUpdate.Holding.Ci && it != LiveUpdate.Holding.Run }?.let { TaskNotifier.holdingText(context, update) },
        list.doing?.takeIf { list.state == SessionState.Running }?.let { TaskNotifier.activityText(context, it) },
        list.work?.takeIf { list.state != SessionState.Running }?.let { TaskNotifier.receiptText(context, it) },
    ).joinToString(" · ").ifEmpty { null }
}

/** claude.ai's "not read yet": a small dot in the primary colour after the title. */
@Composable
internal fun UnreadDot(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.unread_marker)
    Box(
        modifier
            .size(8.dp)
            .background(MaterialTheme.colorScheme.primary, CircleShape)
            .semantics { contentDescription = label },
    )
}

/** Claude Code's own tasks under a project thread's steps, folded away by default. */
@Composable
internal fun TaskDetails(tasks: List<TaskItem>) {
    var open by rememberSaveable { mutableStateOf(false) }
    val done = tasks.count { it.status == TaskStatus.Completed }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { open = !open }, contentPadding = PaddingValues(horizontal = 0.dp)) {
            Text(stringResource(R.string.tasks_toggle, done, tasks.size))
            Spacer(Modifier.width(4.dp))
            Icon(
                painterResource(R.drawable.ic_expand_more),
                contentDescription = stringResource(if (open) R.string.section_expanded else R.string.section_collapsed),
                modifier = Modifier.size(18.dp).rotate(if (open) 180f else 0f),
            )
        }
        if (open) tasks.forEach { TaskRow(it) }
    }
}

/** One step or task with its check, active or open marker. */
@Composable
internal fun TaskRow(task: TaskItem) {
    val (icon, label, tint) = when (task.status) {
        TaskStatus.Completed -> Triple(R.drawable.ic_check_circle, R.string.task_done, MaterialTheme.colorScheme.primary)
        TaskStatus.InProgress -> Triple(R.drawable.ic_circle_active, R.string.task_in_progress, MaterialTheme.colorScheme.primary)
        TaskStatus.Pending -> Triple(R.drawable.ic_circle_outline, R.string.task_pending, MaterialTheme.colorScheme.outline)
    }
    Row(verticalAlignment = Alignment.Top) {
        Icon(painterResource(icon), contentDescription = stringResource(label), tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            task.subject,
            style = MaterialTheme.typography.bodyMedium,
            color = if (task.status == TaskStatus.Completed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}
