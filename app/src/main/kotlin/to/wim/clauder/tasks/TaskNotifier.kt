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
    /** Claude replied in a project chat: shown without a sound. */
    private const val CHANNEL_PROJECT_CHAT = "project_chat"

    /** A pull request's CI failed or it was merged: also without a sound. */
    private const val CHANNEL_PRS = "pull_requests"

    /** claude.ai ended the sign-in, so nothing else can alert: also without a sound. */
    private const val CHANNEL_SIGN_IN = "sign_in"
    private const val SIGNED_OUT_ID = 0x7c1a0101

    /** Channels of earlier versions, deleted from phones that still have them: workflow runs (only
     * the Worker sent those), project chat replies, the two kinds of alert ("Waiting on you" and the
     * quiet "Updates") and the progress channel that the channels per status replaced, and the one
     * notification for all sessions. Deleting a channel also takes away what it still shows. */
    private val OLD_CHANNELS = listOf("runs", "chat_replies", "waiting", "updates", "task_progress", "all_sessions")

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        // One channel per status, named with the Claude app's own word for it.
        val perStatus = NotificationPlan.CHANNEL_STATUSES.map { status ->
            NotificationChannel(
                NotificationPlan.channelId(status),
                context.getString(statusLabelRes(status)),
                importance(NotificationPlan.channelId(status)),
            ).apply { description = context.getString(channelDescriptionRes(status)) }
        }
        manager.createNotificationChannels(
            perStatus + listOf(
                NotificationChannel(
                    CHANNEL_PROJECT_CHAT,
                    context.getString(R.string.channel_project_chat),
                    importance(CHANNEL_PROJECT_CHAT),
                ).apply { description = context.getString(R.string.channel_project_chat_description) },
                NotificationChannel(
                    CHANNEL_PRS,
                    context.getString(R.string.channel_prs),
                    importance(CHANNEL_PRS),
                ).apply { description = context.getString(R.string.channel_prs_description) },
                NotificationChannel(
                    CHANNEL_SIGN_IN,
                    context.getString(R.string.action_sign_in),
                    importance(CHANNEL_SIGN_IN),
                ).apply { description = context.getString(R.string.sign_in_again_title) },
            ),
        )
        OLD_CHANNELS.forEach { manager.deleteNotificationChannel(it) }
    }

    /** On a phone that already has the channel, Android takes a lower importance over unless the person
     * changed the channel in the system settings. */
    private fun importance(channelId: String): Int =
        if (NotificationPlan.sounds(channelId)) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_LOW

    private fun channelDescriptionRes(status: ThreadStatus): Int = when (status) {
        ThreadStatus.NeedsYou -> R.string.channel_needs_you_description
        ThreadStatus.NeedsInput -> R.string.channel_needs_input_description
        ThreadStatus.Failed -> R.string.channel_failed_description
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
    }

    /** Opens Clauder's notification settings, which list a channel per status (sound, vibration,
     * pop-up). */
    fun channelSettings(context: Context): Intent =
        Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)

    private const val RING_ICON_DP = 48

    /** Shows what [list] changed, or nothing while it is muted. */
    fun apply(context: Context, list: TaskList, muted: Set<String>, alert: Boolean = true, restore: Boolean = false): Boolean {
        if (list.key !in muted) return show(context, list, alert, restore)
        cancel(context, list.key)
        return true
    }

    /** Posts every notification of [board] again without a sound, once notifications are allowed. */
    fun applyAll(context: Context, board: List<TaskList>, muted: Set<String>) =
        // The questions first: Android may not take them all.
        board.sortedByDescending { NotificationPlan.urgent(it.apiStatus) }.forEach { apply(context, it, muted, alert = false, restore = true) }

    /** The status bar chip, which is also what a watch shows of the Live Update in its tray. */
    fun chipText(context: Context, chip: Chip): String = when (chip) {
        is Chip.Status -> context.getString(statusLabelRes(chip.status))
        is Chip.Steps -> context.getString(R.string.notification_short, chip.done, chip.total)
    }

    /** "1 waiting on you · 1 ready for review · 2 working", in the widgets' order. */
    fun summaryText(context: Context, summary: Summary): String {
        val res = context.resources
        val parts = listOfNotNull(
            summary.waiting.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.chip_waiting, it, it) },
            summary.review.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.chip_review, it, it) },
            summary.working.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.chip_working, it, it) },
        )
        return parts.ifEmpty { listOf(context.getString(R.string.summary_nothing)) }.joinToString(" · ")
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
        LiveUpdate.Ask.Failed -> R.string.notify_failed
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

    private fun chatId(projectId: String): Int = "chat:$projectId".hashCode()

    /** Claude replied in a project chat after your latest message there: the project's name and the
     * reply's start. One per project; a later reply replaces it, never alerting
     * again unless [ChatReply.sound]. The channel itself is silent. */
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

    /** Says that claude.ai ended the sign-in and Clauder stopped looking. A tap opens the app, which offers to sign in. */
    fun showSignedOut(context: Context) {
        if (!canNotify(context)) return
        val open = PendingIntent.getActivity(
            context, SIGNED_OUT_ID, Intent(context, to.wim.clauder.MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val body = context.getString(R.string.sign_in_again_body)
        val notification = NotificationCompat.Builder(context, CHANNEL_SIGN_IN)
            .setSmallIcon(R.drawable.ic_stat_clauder)
            .setContentTitle(context.getString(R.string.sign_in_again_title))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(SIGNED_OUT_ID, notification)
        } catch (e: SecurityException) {
            // The permission was taken away between the check and the call.
        }
    }

    /** claude.ai accepts the sign-in after all. */
    fun cancelSignedOut(context: Context) = NotificationManagerCompat.from(context).cancel(SIGNED_OUT_ID)

    private fun prAlertId(prUrl: String): Int = "pr:$prUrl".hashCode()

    /** Takes a pull request's alert away: its thread was checked off or muted. */
    fun cancelPrAlert(context: Context, prUrl: String) = NotificationManagerCompat.from(context).cancel(prAlertId(prUrl))

    /** A pull request's CI failed or it was merged: one alert per pull request. A tap opens the
     * [thread] that works on it, with the same buttons as the thread's own notification; without a
     * thread it opens the pull request. */
    fun showPrAlert(context: Context, alert: to.wim.clauder.claudeai.PullRequests.Alert, thread: TaskList?) {
        val title = thread?.title
        if (!canNotify(context)) return
        val id = prAlertId(alert.pr.url)
        val text = context.getString(
            when (alert.kind) {
                to.wim.clauder.claudeai.PullRequests.Alert.Kind.CiFailed -> R.string.pr_ci_failed
                to.wim.clauder.claudeai.PullRequests.Alert.Kind.Merged -> R.string.pr_merged
            },
            alert.pr.number,
        )
        val openUrl = to.wim.clauder.claudeai.PullRequests.openUrl(alert, thread)
        val open = linkIntent(context, id, openUrl)
        val builder = NotificationCompat.Builder(context, CHANNEL_PRS)
            .setSmallIcon(R.drawable.ic_stat_clauder)
            .setContentTitle(title ?: text)
            .setContentText(if (title != null) text else null)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
        if (thread != null) {
            val buttons = NotificationPlan.buttons(asks = false, hasPr = openUrl != alert.pr.url, open = RowActions.isOpen(thread))
            addButtons(context, builder, buttons, thread.key, open, alert.pr.url, alert.pr.number)
        }
        val notification = builder.build()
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

    /** False when there was no room for it ([NotificationPlan.fits]), so it can still come later. */
    fun show(context: Context, list: TaskList, alert: Boolean = true, restore: Boolean = false): Boolean {
        val manager = NotificationManagerCompat.from(context)
        val update = LiveUpdate.from(list)
        if (update == null) {
            manager.cancel(idFor(list.key))
            return true
        }
        if (!canNotify(context)) return true
        // One the person swiped away stays away until there is something new to say.
        val showing = isShowing(context, idFor(list.key))
        if (!NotificationPlan.posts(alert, showing, restore)) return true
        val kind = NotificationPlan.kind(update.status, update.threadStatus)
        if (!showing && !NotificationPlan.fits(kind, context.getSystemService(NotificationManager::class.java).activeNotifications.size)) return false
        try {
            manager.notify(idFor(list.key), build(context, update, list.key, alert, kind, StatusRing.of(list)))
        } catch (e: SecurityException) {
            // The permission was taken away between the check and the call.
        }
        return true
    }

    /** Adds [buttons] for the thread behind [key]; [answer] opens it in the Claude app, as a tap does. */
    private fun addButtons(
        context: Context,
        builder: NotificationCompat.Builder,
        buttons: List<NotificationPlan.Button>,
        key: String,
        answer: PendingIntent,
        prUrl: String?,
        prNumber: Int?,
    ) {
        val id = idFor(key)
        fun broadcast(code: Int, intent: Intent) =
            PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        buttons.forEach { button ->
            when (button) {
                NotificationPlan.Button.Answer -> builder.addAction(R.drawable.ic_open_in_new, context.getString(R.string.action_answer), answer)
                NotificationPlan.Button.Open -> builder.addAction(R.drawable.ic_open_in_new, context.getString(R.string.session_open), answer)
                NotificationPlan.Button.OpenPr -> prUrl?.let {
                    builder.addAction(R.drawable.ic_open_in_new, context.getString(R.string.action_open_pr, prNumber ?: 0), linkIntent(context, id * 31 + 2, it))
                }
                // It changes the thread on claude.ai, so a locked phone asks to unlock first.
                NotificationPlan.Button.CheckOff -> builder.addAction(
                    NotificationCompat.Action.Builder(
                        R.drawable.ic_check_circle,
                        context.getString(R.string.action_resolve),
                        broadcast(id * 31 + 3, Intent(context, ResolveReceiver::class.java).putExtra(ResolveReceiver.EXTRA_KEY, key)),
                    ).setAuthenticationRequired(NotificationPlan.RESOLVE_NEEDS_UNLOCK).build(),
                )
                NotificationPlan.Button.Mute -> builder.addAction(
                    R.drawable.ic_notifications_off,
                    context.getString(R.string.action_mute),
                    broadcast(id, Intent(context, MuteReceiver::class.java).putExtra(MuteReceiver.EXTRA_KEY, key)),
                )
            }
        }
    }

    /** Whether the notification of the thread behind [key] is there now. */
    fun isShowing(context: Context, key: String): Boolean = isShowing(context, idFor(key))

    private fun isShowing(context: Context, id: Int): Boolean =
        context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == id && it.packageName == context.packageName }

    private fun linkIntent(context: Context, requestCode: Int, url: String): PendingIntent = PendingIntent.getActivity(
        context,
        requestCode,
        ClaudeApp.openIntent(context, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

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
        update.timeoutMs?.let { builder.setTimeoutAfter(it) }
        val buttons = NotificationPlan.buttons(
            asks = ask != null,
            hasPr = update.prUrl != null,
            open = update.status != LiveUpdate.Status.Done,
            failed = update.ask == LiveUpdate.Ask.Failed,
        )
        addButtons(context, builder, buttons, key, open, update.prUrl, update.prNumber)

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
