package to.wim.clauder.tasks

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import to.wim.clauder.R
import to.wim.clauder.links.ClaudeApp
import to.wim.clauder.ui.tasks.statusLabelRes

/** Shows one notification per Claude session: a Live Update on Android 16, an ongoing progress
 * notification on older versions. */
object TaskNotifier {
    /** The one notification for all sessions and the shade's bundles. */
    private const val CHANNEL_SUMMARY = NotificationPlan.SUMMARY_CHANNEL

    /** Claude replied in a project chat: shown without a sound. */
    private const val CHANNEL_PROJECT_CHAT = "project_chat"
    private const val CHANNEL_PRS = "pull_requests"

    /** Channels of earlier versions, deleted from phones that still have them: workflow runs (only
     * the Worker sent those), project chat replies, and the two kinds of alert ("Waiting on you" and
     * the quiet "Updates") and the progress channel that the channels per status replaced. */
    private val OLD_CHANNELS = listOf("runs", "chat_replies", "waiting", "updates", "task_progress")

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        // One channel per status, named with the Claude app's own word for it.
        val perStatus = NotificationPlan.CHANNEL_STATUSES.map { status ->
            NotificationChannel(
                NotificationPlan.channelId(status),
                context.getString(statusLabelRes(status)),
                if (NotificationPlan.urgent(status)) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_LOW,
            ).apply { description = context.getString(channelDescriptionRes(status)) }
        }
        manager.createNotificationChannels(
            perStatus + listOf(
                NotificationChannel(
                    CHANNEL_SUMMARY,
                    context.getString(R.string.channel_summary),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { description = context.getString(R.string.channel_summary_description) },
                NotificationChannel(
                    CHANNEL_PROJECT_CHAT,
                    context.getString(R.string.channel_project_chat),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { description = context.getString(R.string.channel_project_chat_description) },
                NotificationChannel(
                    CHANNEL_PRS,
                    context.getString(R.string.channel_prs),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = context.getString(R.string.channel_prs_description) },
            ),
        )
        OLD_CHANNELS.forEach { manager.deleteNotificationChannel(it) }
    }

    private fun channelDescriptionRes(status: ThreadStatus): Int = when (status) {
        ThreadStatus.NeedsYou -> R.string.channel_needs_you_description
        ThreadStatus.NeedsInput -> R.string.channel_needs_input_description
        ThreadStatus.ReadyForReview -> R.string.channel_ready_for_review_description
        else -> R.string.channel_working_description
    }

    /** Android 13 and later ask for the notification permission; Android 12 has a plain
     * on/off switch per app. */
    fun canNotify(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

    private fun idFor(key: String): Int = key.hashCode()

    fun cancel(context: Context, key: String) {
        NotificationManagerCompat.from(context).cancel(idFor(key))
        refreshBundles(context)
    }

    /** Opens Clauder's notification settings, which list a channel per status (sound, vibration,
     * pop-up). */
    fun channelSettings(context: Context): Intent =
        Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)

    private const val SUMMARY_ID = 0x5c1a0de

    /** Android shows at most three buttons on a notification. */
    private const val MAX_BUTTONS = 3
    private const val RING_ICON_DP = 48

    /**
     * Shows what [list] changed, and keeps the summary up to date in summary mode. [board] is every
     * session the phone knows, [list] included.
     */
    fun apply(context: Context, list: TaskList, board: List<TaskList>, muted: Set<String>, prefs: NotifyPrefs, alert: Boolean = true, restore: Boolean = false) {
        val now = System.currentTimeMillis()
        if (NotificationPlan.individual(list, muted, prefs, now)) show(context, list, alert, prefs, restore) else cancel(context, list.key)
        showSummary(context, board, muted, prefs.summary, now)
    }

    /** Redraws every notification after a notification setting changed, without alerting again.
     * [restore]: alerts the person swiped away come back too (see [NotificationPlan.restores]). */
    fun applyAll(context: Context, board: List<TaskList>, muted: Set<String>, prefs: NotifyPrefs, restore: Boolean) {
        val now = System.currentTimeMillis()
        board.forEach {
            if (NotificationPlan.individual(it, muted, prefs, now)) show(context, it, alert = false, prefs = prefs, restore = restore) else cancel(context, it.key)
        }
        showSummary(context, board, muted, prefs.summary, now)
    }

    /** Brings the one notification for all sessions up to date with [board], or takes it away. */
    fun summary(context: Context, board: List<TaskList>, muted: Set<String>, prefs: NotifyPrefs) =
        showSummary(context, board, muted, prefs.summary, System.currentTimeMillis())

    /** One ongoing notification for everything that is working or waiting. It never alerts: the
     * sessions that wait for you are posted on their own, on their status's channel. */
    private fun showSummary(context: Context, board: List<TaskList>, muted: Set<String>, summaryMode: Boolean, now: Long) {
        val manager = NotificationManagerCompat.from(context)
        val summary = Summary.from(board, muted, now)
        if (!summaryMode || summary.isEmpty || !canNotify(context)) {
            manager.cancel(SUMMARY_ID)
            return
        }
        val title = summaryText(context, summary)
        val lines = summary.active.map { sessionLine(context, it, now) }
        val open = PendingIntent.getActivity(
            context,
            SUMMARY_ID,
            Intent(context, to.wim.clauder.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_SUMMARY)
            .setSmallIcon(R.drawable.ic_stat_clauder)
            .setContentTitle(title)
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setShortCriticalText(chipText(context, Chip.forSummary(summary)))
            .setRequestPromotedOngoing(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            // One block per session, coloured by state, with a dot at how far each one is. The
            // bar is full, so every block keeps its colour.
            val bar = SummaryBar.from(summary, now)
            val style = NotificationCompat.ProgressStyle()
                .setStyledByProgress(false)
                .setProgressSegments(bar.blocks.map { NotificationCompat.ProgressStyle.Segment(SummaryBar.BLOCK).setColor(blockColor(context, it)) })
                .setProgressPoints(bar.points.map { NotificationCompat.ProgressStyle.Point(it).setColor(context.getColor(R.color.summary_point)) })
                .setProgress(bar.max)
            // Collapsed is all a Live Update shows: the projects by name, in the blocks' order, and
            // the steps done across them. A single session says what it is doing instead, which is
            // also what a watch shows when the Live Update is opened there.
            notification.setStyle(style)
                .setContentText(if (summary.active.size == 1) lines.first() else summary.names.joinToString(" · "))
            // Sessions without steps have nothing to count.
            if (summary.total > 0) notification.setSubText(context.resources.getQuantityString(R.plurals.step_counts, summary.total, summary.done, summary.total))
        }
        try {
            manager.notify(SUMMARY_ID, notification.build())
        } catch (e: SecurityException) {
            // The permission was taken away between the check and the call.
        }
    }

    /** The status bar chip, which is also what a watch shows of the Live Update in its tray. */
    fun chipText(context: Context, chip: Chip): String = when (chip) {
        is Chip.WaitingOnYou -> context.resources.getQuantityString(R.plurals.chip_waiting, chip.count, chip.count)
        is Chip.ReadyForReview -> context.resources.getQuantityString(R.plurals.chip_review, chip.count, chip.count)
        is Chip.Working -> context.resources.getQuantityString(R.plurals.chip_working, chip.count, chip.count)
        is Chip.Status -> context.getString(statusLabelRes(chip.status))
        is Chip.Steps -> context.getString(R.string.notification_short, chip.done, chip.total)
    }

    private fun blockColor(context: Context, kind: SummaryBar.Kind): Int = context.getColor(
        when (kind) {
            SummaryBar.Kind.Waiting -> R.color.summary_waiting
            SummaryBar.Kind.Working -> R.color.summary_working
            SummaryBar.Kind.Holding -> R.color.summary_holding
        },
    )

    /** "1 waiting on you · 1 ready for review · 2 working", in the Sessions screen's order. */
    fun summaryText(context: Context, summary: Summary): String {
        val res = context.resources
        val parts = listOfNotNull(
            summary.waiting.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.chip_waiting, it, it) },
            summary.review.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.chip_review, it, it) },
            summary.working.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.chip_working, it, it) },
        )
        return parts.ifEmpty { listOf(context.getString(R.string.summary_nothing)) }.joinToString(" · ")
    }

    /** "Title: Now: step" or "Title: Needs you: question". */
    private fun sessionLine(context: Context, list: TaskList, now: Long): String {
        val update = LiveUpdate.from(list, now) ?: return list.title
        return context.getString(R.string.summary_line, update.title, statusText(context, update, counts(context, update)))
    }

    private fun counts(context: Context, update: LiveUpdate): String = context.resources.getQuantityString(
        if (update.steps) R.plurals.step_counts else R.plurals.notification_counts,
        update.total,
        update.done,
        update.total,
    )

    /** What a session's notification says it is doing now: claude.ai's status in the Claude
     * app's word, with what Claude asks when it waits for the person. */
    private fun statusText(context: Context, update: LiveUpdate, counts: String): String = when (update.status) {
        LiveUpdate.Status.Done -> update.headline ?: context.getString(statusLabelRes(update.threadStatus))
        LiveUpdate.Status.Waiting -> {
            val status = context.getString(statusLabelRes(update.threadStatus))
            (update.need ?: update.headline)?.let { context.getString(R.string.summary_line, status, it) } ?: status
        }
        LiveUpdate.Status.Idle -> update.headline ?: context.getString(statusLabelRes(update.threadStatus))
        LiveUpdate.Status.Tasks -> update.headline
            ?: update.currentTask?.let { context.getString(R.string.notification_now, it) }
            ?: update.holding?.let { holdingText(context, update) }
            ?: counts
    }

    /** The Claude app's notification title for a thread that waits on the person, or null. */
    fun askTitleRes(update: LiveUpdate): Int? = when (update.ask) {
        LiveUpdate.Ask.Input -> R.string.notify_needs_input
        null -> null
    }

    /** "Waiting on CI for PR #22", "Back at 20:00", "3 helpers working". */
    fun holdingText(context: Context, update: LiveUpdate): String? = when (update.holding) {
        LiveUpdate.Holding.Ci -> context.getString(R.string.holding_ci, update.prNumber ?: 0)
        LiveUpdate.Holding.Run -> context.getString(R.string.run_running, update.runName.orEmpty())
        LiveUpdate.Holding.Reminder -> update.wakeAtMillis?.let {
            context.getString(R.string.holding_reminder, android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(it)))
        }
        LiveUpdate.Holding.Helpers -> context.resources.getQuantityString(R.plurals.holding_helpers, update.helpers, update.helpers)
        null -> null
    }

    /** "Editing TaskList.kt", "Shell: Run the unit tests", "Paused by a rate limit until 14:30". */
    fun activityText(context: Context, doing: Doing): String = doing.untilMillis?.let {
        context.getString(R.string.activity_rate_limited, android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(it)))
    } ?: context.getString(
        when (doing.kind) {
            Doing.Kind.Shell -> R.string.activity_shell
            Doing.Kind.Edit -> R.string.activity_edit
            Doing.Kind.Read -> R.string.activity_read
            Doing.Kind.Search -> R.string.activity_search
            Doing.Kind.Fetch -> R.string.activity_fetch
            Doing.Kind.WebSearch -> R.string.activity_web_search
            Doing.Kind.Helper -> R.string.activity_helper
            Doing.Kind.Other -> R.string.activity_tool
            Doing.Kind.Blocked -> if (doing.detail == null) R.string.activity_blocked_plain else R.string.activity_blocked
            Doing.Kind.Compacting -> R.string.activity_compacting
            Doing.Kind.PushFailed -> R.string.activity_push_failed
            Doing.Kind.RateLimited -> R.string.activity_rate_limited_plain
        },
        doing.subject,
    )

    /** "Opus 5.5 · high effort · Plan mode": the model and how it works, when the hooks said. */
    fun modelText(context: Context, list: TaskList): String? = listOfNotNull(
        list.model?.let { ModelName.readable(it) },
        list.effort?.let { context.getString(R.string.model_effort, it) },
        list.mode?.takeIf { it == "plan" }?.let { context.getString(R.string.model_plan_mode) },
    ).takeIf { it.isNotEmpty() }?.joinToString(" · ")

    /** "12 min · 3 files · +120 −30": how long since the person's message, and what changed. */
    fun receiptText(context: Context, receipt: WorkReceipt): String? {
        val res = context.resources
        val time = receipt.minutes?.let { minutes ->
            when {
                minutes < 1 -> context.getString(R.string.receipt_under_minute)
                minutes < 60 -> res.getQuantityString(R.plurals.receipt_minutes, minutes.toInt(), minutes.toInt())
                else -> context.getString(R.string.receipt_hours, (minutes / 60).toInt(), (minutes % 60).toInt())
            }
        }
        val files = receipt.files.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.receipt_files, it, it) }
        val lines = context.getString(R.string.receipt_lines, receipt.added, receipt.removed).takeIf { receipt.files > 0 }
        return listOfNotNull(time, files, lines).takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /** The line for a workflow run Claude started, such as "Release passed". */
    fun runText(context: Context, run: WorkflowRun): String = context.getString(
        when (run.state) {
            CiState.Running -> R.string.run_running
            CiState.Passed -> R.string.run_passed
            CiState.Failed -> R.string.run_failed
        },
        run.name,
    )

    private fun chatId(projectId: String): Int = "chat:$projectId".hashCode()

    /** Claude replied in a project chat after your latest message there: the project's name and the
     * reply's start. One per project; a later reply replaces it, quietly unless [ChatReply.sound]. */
    fun showChatReply(context: Context, reply: to.wim.clauder.claudeai.ChatReply) {
        if (!canNotify(context)) return
        val id = chatId(reply.projectId)
        val notification = NotificationCompat.Builder(context, CHANNEL_PROJECT_CHAT)
            .setSmallIcon(R.drawable.ic_stat_clauder)
            .setContentTitle(reply.projectName)
            .setContentText(reply.text)
            .setSubText(context.getString(R.string.chat_reply_label))
            .setColor(context.getColor(R.color.summary_holding))
            .setStyle(NotificationCompat.BigTextStyle().bigText(reply.text))
            .setContentIntent(linkIntent(context, id, to.wim.clauder.claudeai.ProjectChat.url(reply.projectId)))
            .setOnlyAlertOnce(!reply.sound)
            .setSilent(!reply.sound)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            // The permission was taken away between the check and the call.
        }
    }

    /** A pull request's CI failed or it was merged: one alert per pull request. A tap opens the
     * [thread] that works on it, with an Open PR button; without a thread it opens the pull request. */
    fun showPrAlert(context: Context, alert: to.wim.clauder.claudeai.PullRequests.Alert, thread: TaskList?) {
        val title = thread?.title
        if (!canNotify(context)) return
        val id = "pr:${alert.pr.url}".hashCode()
        val text = context.getString(
            when (alert.kind) {
                to.wim.clauder.claudeai.PullRequests.Alert.Kind.CiFailed -> R.string.pr_ci_failed
                to.wim.clauder.claudeai.PullRequests.Alert.Kind.Merged -> R.string.pr_merged
            },
            alert.pr.number,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_PRS)
            .setSmallIcon(R.drawable.ic_stat_clauder)
            .setContentTitle(title ?: text)
            .setContentText(if (title != null) text else null)
            .setContentIntent(linkIntent(context, id, to.wim.clauder.claudeai.PullRequests.openUrl(alert, thread)))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .apply {
                if (to.wim.clauder.claudeai.PullRequests.openUrl(alert, thread) != alert.pr.url) {
                    addAction(R.drawable.ic_open_in_new, context.getString(R.string.action_open_pr, alert.pr.number), linkIntent(context, id * 31 + 2, alert.pr.url))
                }
            }
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            // The permission was taken away between the check and the call.
        }
    }

    /** Takes a project chat's reply alert away, once the chat was read in the Claude app. */
    fun cancelChatReply(context: Context, projectId: String) {
        NotificationManagerCompat.from(context).cancel(chatId(projectId))
    }

    fun show(context: Context, list: TaskList, alert: Boolean = true, prefs: NotifyPrefs = NotifyPrefs(), restore: Boolean = false) {
        val manager = NotificationManagerCompat.from(context)
        val update = LiveUpdate.from(list, summaryMode = prefs.summary)
        if (update == null) {
            manager.cancel(idFor(list.key))
            refreshBundles(context)
            return
        }
        if (!canNotify(context)) return
        // A plain alert the person swiped away stays away until there is something new to say.
        if (!NotificationPlan.posts(alert, update.plain, showing = !update.plain || isShowing(context, idFor(list.key)), restore = restore)) return
        try {
            manager.notify(idFor(list.key), build(context, update, list.key, alert, NotificationPlan.kind(update.status, update.threadStatus, prefs), StatusRing.of(list)))
            refreshBundles(context)
        } catch (e: SecurityException) {
            // The permission was taken away between the check and the call.
        }
    }

    private fun isShowing(context: Context, id: Int): Boolean =
        context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == id && it.packageName == context.packageName }

    private fun linkIntent(context: Context, requestCode: Int, url: String): PendingIntent = PendingIntent.getActivity(
        context,
        requestCode,
        ClaudeApp.openIntent(context, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun summaryId(bundle: String): Int = "summary:$bundle".hashCode()

    /** Keeps one summary per bundle of idle and finished sessions, so the shade shows each
     * project's inactive sessions as one group that folds open and shut. A summary goes away
     * with the last session in it. */
    private fun refreshBundles(context: Context) {
        val manager = NotificationManagerCompat.from(context)
        val active = context.getSystemService(NotificationManager::class.java).activeNotifications
        val children = active
            .filter { it.packageName == context.packageName && it.notification.group?.startsWith(LiveUpdate.BUNDLE_PREFIX) == true }
            .filter { it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY == 0 }
            .groupBy { it.notification.group }
        active
            .filter { it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY != 0 && it.notification.group !in children }
            .forEach { manager.cancel(it.id) }
        if (!canNotify(context)) return
        children.forEach { (bundle, members) ->
            val name = bundle.removePrefix(LiveUpdate.BUNDLE_PREFIX).ifEmpty { context.getString(R.string.app_name) }
            val text = context.resources.getQuantityString(R.plurals.notification_inactive, members.size, members.size)
            val summary = NotificationCompat.Builder(context, CHANNEL_SUMMARY)
                .setSmallIcon(R.drawable.ic_stat_clauder)
                .setContentTitle(name)
                .setContentText(text)
                .setSubText(name)
                .setGroup(bundle)
                .setGroupSummary(true)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                .setSortKey(name)
                .setShowWhen(false)
                .setSilent(true)
                .build()
            try {
                manager.notify(summaryId(bundle), summary)
            } catch (e: SecurityException) {
                return
            }
        }
    }

    private fun build(context: Context, update: LiveUpdate, key: String, alert: Boolean, plan: NotificationPlan.Kind, ring: StatusRing): android.app.Notification {
        val id = idFor(key)
        val counts = counts(context, update)
        // A thread that waits on the person says so as the Claude app's own notifications do
        // ("Claude needs your input"), with the thread and what it asks as the text.
        val ask = askTitleRes(update)
        val text = if (ask != null) {
            (update.need ?: update.headline)?.let { context.getString(R.string.summary_line, update.title, it) } ?: update.title
        } else {
            statusText(context, update, counts)
        }
        // While Claude is on a step, what it also waits on (CI, a reminder) or else the tool it runs
        // goes on its own line; a finished session shows what Claude changed there.
        val holding = (
            holdingText(context, update)
                ?: update.doing?.let { activityText(context, it) }
                ?: update.receipt?.let { receiptText(context, it) }
            )?.takeIf { it != text }
        val next = update.nextTask
            ?.takeIf { update.status != LiveUpdate.Status.Done }
            ?.let { context.getString(R.string.notification_next, it) }
        // Expanded: what Claude is on, what it waits on, the task after it and the count.
        val expanded = listOfNotNull(text, holding, next, counts.takeIf { it != text && update.total > 0 }).joinToString("\n")
        val open = PendingIntent.getActivity(
            context,
            id,
            ClaudeApp.openIntent(context, update.openUrl).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Every status has a channel of its own; how it sounds and looks follows its kind.
        val channel = NotificationPlan.channelId(update.threadStatus)
        val alerting = plan != NotificationPlan.Kind.Progress
        val fyi = plan == NotificationPlan.Kind.Quiet
        // The header says which kind it is: "Ready for review" for a result, beside the project.
        val header = listOfNotNull(
            context.getString(statusLabelRes(update.threadStatus)).takeIf { fyi },
            update.group,
        ).takeIf { it.isNotEmpty() }?.joinToString(" · ")
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_clauder)
            .setContentTitle(ask?.let { context.getString(it) } ?: update.title)
            .setContentText(text)
            .setContentIntent(open)
            .setOnlyAlertOnce(!alert || !alerting)
            // Only a decided alert makes a sound: a redraw that posts the notification anew (after
            // it was swiped away, or the thread went working and came back) stays quiet.
            .setSilent(update.silent || !alert || !alerting)
            .setOngoing(update.ongoing)
            .setAutoCancel(!update.ongoing)
            .setShowWhen(false)
            .setCategory(if (update.plain) NotificationCompat.CATEGORY_REMINDER else NotificationCompat.CATEGORY_PROGRESS)
            .setRequestPromotedOngoing(update.requestPromotion)
        // So needs-action and FYI look different at a glance, not only by sound: the app's "waiting
        // on you" colour for a question, its quiet grey for a result to review.
        when (plan) {
            NotificationPlan.Kind.Urgent -> builder.setColor(context.getColor(R.color.summary_waiting))
            NotificationPlan.Kind.Quiet -> builder.setColor(context.getColor(R.color.summary_holding))
            NotificationPlan.Kind.Progress -> Unit
        }
        if (!update.plain) {
            builder.setShortCriticalText(chipText(context, Chip.forSession(update)))
        }
        update.group?.let { builder.setSortKey(it) }
        update.bundle?.let { builder.setGroup(it) }
        update.timeoutMs?.let { builder.setTimeoutAfter(it) }
        val waiting = update.status == LiveUpdate.Status.Waiting
        // Android shows three buttons at most, so the ones that matter come first.
        var buttons = 0
        // Answer opens the thread in the Claude app (as a tap does, but says so). Only a thread that
        // needs an answer has it; a result to review is opened with a tap.
        if (waiting && !fyi) {
            builder.addAction(R.drawable.ic_open_in_new, context.getString(R.string.action_answer), open)
            buttons++
        }
        // A thread that waits for you can be resolved from here, on claude.ai.
        if (waiting) {
            val resolve = PendingIntent.getBroadcast(
                context,
                id * 31 + 3,
                Intent(context, ResolveReceiver::class.java).putExtra(ResolveReceiver.EXTRA_KEY, key),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            // It changes the thread on claude.ai, so a locked phone asks to unlock first.
            builder.addAction(
                NotificationCompat.Action.Builder(R.drawable.ic_check_circle, context.getString(R.string.action_resolve), resolve)
                    .setAuthenticationRequired(NotificationPlan.RESOLVE_NEEDS_UNLOCK)
                    .build(),
            )
            buttons++
        }
        val mute = PendingIntent.getBroadcast(
            context,
            id,
            Intent(context, MuteReceiver::class.java).putExtra(MuteReceiver.EXTRA_KEY, key),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // A plain alert is swiped away instead of muted.
        val muteButton = update.status != LiveUpdate.Status.Done && !update.plain
        if (muteButton && !waiting) {
            builder.addAction(R.drawable.ic_notifications_off, context.getString(R.string.action_mute), mute)
            buttons++
        }
        // Then the page Claude attached and its pull request, while there is room.
        update.linkUrl?.takeIf { buttons < MAX_BUTTONS }?.let { url ->
            // Outside claude.ai the button names the site, not the title Claude gave the page.
            val title = (externalHost(url) ?: update.linkTitle)?.let { context.getString(R.string.action_open_named, it) } ?: context.getString(R.string.action_open_link)
            builder.addAction(R.drawable.ic_open_in_new, title, linkIntent(context, id * 31 + 1, url))
            buttons++
        }
        update.prUrl?.takeIf { buttons < MAX_BUTTONS }?.let { url ->
            builder.addAction(R.drawable.ic_open_in_new, context.getString(R.string.action_open_pr, update.prNumber ?: 0), linkIntent(context, id * 31 + 2, url))
            buttons++
        }
        if (muteButton && waiting && buttons < MAX_BUTTONS) builder.addAction(R.drawable.ic_notifications_off, context.getString(R.string.action_mute), mute)

        if (update.plain || Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) {
            // The app's status ring beside the text, where there is no segmented bar to show it.
            val px = (RING_ICON_DP * context.resources.displayMetrics.density).toInt()
            builder.setLargeIcon(to.wim.clauder.widget.RingBitmap.draw(ring, px, to.wim.clauder.widget.RingColors.app(context)))
        }
        if (update.plain) {
            // Not a Live Update: no progress bar and no status bar chip, just what Claude needs.
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(expanded))
            header?.let { builder.setSubText(it) }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            val style = NotificationCompat.ProgressStyle()
                .setStyledByProgress(true)
                .setProgressSegments(List(update.segmentCount) { NotificationCompat.ProgressStyle.Segment(LiveUpdate.SEGMENT_LENGTH) })
                .setProgress(update.progress)
            update.pointPosition?.let { style.addProgressPoint(NotificationCompat.ProgressStyle.Point(it)) }
            // A Live Update can't be expanded, so what matters fits on the one collapsed line: what
            // Claude is on (or asks), then what it also waits on.
            builder.setStyle(style).setSubText(update.group?.let { "$it · $counts" } ?: counts)
                .setContentText(listOfNotNull(text, holding).joinToString(" · "))
        } else {
            header?.let { builder.setSubText(it) }
            builder.setProgress(update.max, update.progress, false)
                .setStyle(NotificationCompat.BigTextStyle().bigText(expanded))
        }
        return builder.build()
    }
}
