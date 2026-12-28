package to.wim.clauder.ui.tasks

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import to.wim.clauder.R
import to.wim.clauder.links.ClaudeApp
import to.wim.clauder.tasks.Decision
import to.wim.clauder.tasks.OpenList
import to.wim.clauder.tasks.RowAction
import to.wim.clauder.tasks.SessionState
import to.wim.clauder.tasks.TaskList
import to.wim.clauder.tasks.TaskNotifier
import to.wim.clauder.tasks.ThreadStatus
import to.wim.clauder.tasks.externalHost

/**
 * What a row shows once it is unfolded, under its own text: the options of a decision, Claude's
 * last message, the steps, what the thread delivered, then the buttons. Clauder only reads
 * claude.ai, so an answer is given in the Claude app. [content] is the text colour on the row's
 * container.
 */
@Composable
internal fun ThreadDetails(row: OpenList.Row.Thread, now: Long, muted: Boolean, content: Color, ctx: RowContext) {
    val context = LocalContext.current
    val list = row.list
    val quiet = row.part == OpenList.Part.Idle || row.part == OpenList.Part.Checked
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        list.decision?.let { DecisionOptions(it) }
        val about = listOfNotNull(list.summary.takeIf { quiet }, activityLine(list, now))
        if (about.isNotEmpty()) Text(about.joinToString("\n"), style = MaterialTheme.typography.bodyMedium, color = content)
        if (list.items.isNotEmpty()) Block { Steps(list) }
        Delivered(list)
        val line = listOfNotNull(TaskNotifier.modelText(context, list), usageLabel(list))
        if (line.isNotEmpty()) Text(line.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = content)
        // The buttons wrap when large text leaves no room beside each other.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { ClaudeApp.open(context, openUrl(list)) }, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(if (list.apiStatus.section == ThreadStatus.Section.WaitingOnYou) R.string.action_answer_in_claude else R.string.session_open))
            }
            val plain = ButtonDefaults.textButtonColors(contentColor = content)
            // A working thread has no ring to check off, so it is offered here.
            if (row.part == OpenList.Part.Working) {
                TextButton(onClick = { ctx.onAction(list, RowAction.Resolve) }, shapes = ButtonDefaults.shapes(), colors = plain) {
                    Text(stringResource(R.string.action_resolve))
                }
            }
            // Only a thread that can notify offers Mute.
            if (muted || list.state == SessionState.Waiting || list.state == SessionState.Running) {
                TextButton(onClick = { ctx.onMute(list, !muted) }, shapes = ButtonDefaults.shapes(), colors = plain) {
                    Text(stringResource(if (muted) R.string.action_unmute else R.string.action_mute))
                }
            }
        }
    }
}

/** A lighter block on the row's tile. */
@Composable
private fun Block(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth().then(modifier), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

/** Every option of a decision with what it would do, the recommended one marked, as the Claude app
 * shows them. The question itself is the row's own text. */
@Composable
private fun DecisionOptions(decision: Decision) {
    val colors = MaterialTheme.colorScheme
    decision.options.forEachIndexed { index, option ->
        val recommended = index == decision.recommended
        Block(if (recommended) Modifier.border(2.dp, colors.primary, MaterialTheme.shapes.medium) else Modifier) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(option.label, style = MaterialTheme.typography.titleSmall)
                if (recommended) InfoTag(Tag(null, stringResource(R.string.decision_recommended), colors.primary, colors.onPrimary))
            }
            option.consequence?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
        }
    }
}

@Composable
private fun Steps(list: TaskList) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GroupLabel(stringResource(R.string.thread_steps), countsLabel(list))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            list.items.forEach { TaskRow(it) }
        }
        if (list.hasSteps && list.tasks.isNotEmpty()) TaskDetails(list.tasks)
    }
}

/** The pull request, the workflow run and the pages the thread delivered, each a block that opens it. */
@Composable
private fun Delivered(list: TaskList) {
    val context = LocalContext.current
    val rows = buildList<Triple<String, String?, String>> {
        list.pr?.let { pr ->
            val review = pr.review?.let { reviewLabel(it) }
            add(Triple(prLabel(pr), review, pr.url))
        }
        list.run?.let { add(Triple(it.name, TaskNotifier.runText(context, it), it.url)) }
        // A page outside claude.ai says where it leads: its title alone could name another site.
        list.link?.let { add(Triple(list.linkTitle ?: stringResource(R.string.action_open_link), externalHost(it), it)) }
        list.outputs.filter { it.url != list.link }.forEach {
            add(Triple(it.title ?: stringResource(R.string.action_open_link), it.externalHost, it.url))
        }
    }
    rows.forEach { (title, supporting, url) ->
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clickable(role = Role.Button) { ClaudeApp.openAny(context, url) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    supporting?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (failed(list) && url == list.pr?.url) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Icon(
                    painterResource(R.drawable.ic_open_in_new),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp).size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun GroupLabel(text: String, count: String?) {
    Row(Modifier.semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall)
        count?.let {
            Spacer(Modifier.width(8.dp))
            Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
