# Architecture

## This app
Clauder shows what your Claude sessions on claude.ai are doing: which wait for you and which work.
The phone reads everything from claude.ai itself. There is no server of our own, no hooks and no
push service.

- **Data flow:** while signed in to claude.ai (see "Signing in to claude.ai"), the phone reads the
  project thread lists and the Code session list, turns them into rows (`claudeai/RemoteThreads.rows`)
  and shows them on the Sessions screen, in the notifications, the widget and the Quick Settings tile.
  `ClauderApp.board()` is `RemoteThreads.rows(snapshot)`, the last read kept by `claudeai/ClaudeAiSync`.
- **Rows:** only sessions that need attention are rows. That is each project thread that waits for
  you or works, and each plain Code session (not bound to a project thread, not a project's own
  chat or overview) that does. A row's key always starts with `claudeai:` (`claudeai:<thread id>`, or
  `claudeai:session:<session id>` for a plain session). The Sessions screen also lists idle,
  failed, resolved and completed threads (`includeInactive`); archived ones never show.
- **Status** (`tasks/ThreadStatus`): every row carries one status, read literally from one
  claude.ai field and named with the word the Claude app itself shows for that value. The screens,
  the widgets, the status bar chip, the summary, the notification channels and the alerts all read
  their words and grouping from it (`statusLabelRes`, `sectionLabelRes`), so they always agree.
  Clauder has no states of its own: nothing is guessed from silence, the steps, the worker, the
  connection or background tasks (since 3 Dec 2026; before, a worker that required action showed
  as "Requires action", a paused session as "Paused", and a session with a background test run as
  Working although claude.ai called it idle).
  - A **project thread** (the Claude app's thread chips): `thread_status` from the timeline, and
    the `status_bucket` of its `bound_sessions` on the same thread root for the values the thread
    status lacks. In this order: `resolved` is Resolved and `archived` Archived (a bucket can linger
    after those), `failed` (status or bucket) is Failed, `needs_input` or bucket `blocked` is
    Needs you, `working` (status or bucket) is Working, bucket `review_ready` is Ready for review,
    `idle` is Idle. The session list, open decisions and the live-prompt flag don't change it.
  - A **plain Code session** (the Claude app's session filter): `status` archived is Archived, else
    its `status_bucket`: `blocked` is Needs input, `review_ready` Ready for review, `working`
    Working, `completed` Completed, `failed` Failed, and no bucket Idle.
  - Each status has a coarse `SessionState` (who acts next: Waiting, Running, Idle, Done, Ended)
    and a Sessions screen section.
- **Steps, tasks and summary** (`claudeai/RemoteSessions`): for each Code session that is active
  (not completed or archived, an event in the last 24 hours) and whose `last_event_at` changed since
  its last read, the phone reads the newest 100 events (`v1/code/sessions/{id}/events?sort_order=desc`,
  leaving out `stream_event`, `tool_progress` and `keep_alive`), at most 8
  sessions per read. From them it keeps the last `update_progress_checklist` call (a heading, then
  lines starting with a tick, a star or a circle) as the **steps** and the heading as the title, and
  the last `TodoWrite` list as the **tasks**. The session list's `status_line` is the summary. Progress
  counts the steps when there are any, else the tasks (`TaskList.items`). A thread row takes the
  steps, tasks, title and summary of its bound session.
- **What else the events and lists give** (`RemoteSessions.progress`, `RemoteThreads.withDetails`):
  the same event read also keeps the question of the latest decision card
  (`mcp__hearthbot__request_decision`), the start of Claude's latest reply
  (`mcp__hearthbot__post_message`, as plain text) and the first link or published page it attached
  (`attached_outputs`, https only), the model (a `model` field starting with `claude-`) and the
  newest `rate_limit_event` (status `rejected` gives the reset time; any other status lifts it).
  A claude.ai row then shows, while waiting, the thread's open decision (`open_decisions` not
  empty: the decision's question, else the card's) or else the reply's start as its "need"; its
  summary is `status_line`, else the reply; the reply's link becomes the Open button; the model
  shows next to the state; a pause shows as "Paused by a rate limit until 14:30" (a `Doing` of
  kind `RateLimited`) until the reset. **Unread:** Clauder shows no unread state anywhere (no dot,
  no bold title, no Mark as read button; since 4 Dec 2026). It still reads `has_unread` (`unread`)
  so that opening a thread's details page marks it read on claude.ai (below), as the Claude app
  does. A project whose
  `has_unread` changed, or that has an unread thread, has its thread list read again even when its
  activity marks didn't move (`RemoteThreads.keepsThreads`), because reading a thread in the Claude
  app clears its flag without moving them.
  A new thread doesn't move them either: when the session list has a working or waiting session that
  no known thread has, every thread list is read once to find it (`RemoteThreads.newcomers`; the
  `unbound:` mark in `readAt` stops a plain Code session from causing that again). A row counts as changed for its
  notification when anything in it changed, not only its state, so a new question updates the
  alert quietly (whether it sounds is up to `AlertLedger`, see "Waiting alert").
- **Pull requests and outputs** (`claudeai/ClaudeAiExtras`, `claudeai/PullRequests`,
  `claudeai/ThreadOutputs`): after the lists, and only for rows that show (working or waiting), the
  read also asks for each thread's outputs (`v1/code/channels/{id}/threads/{id}/outputs`, again only
  when the thread changed, at most 6 per read), each such project's pull request list
  (`v1/code/channels/{id}/pull_requests?limit=50`, at most every minute) and claude.ai's lookup of each
  linked pull request (`v1/code/github/pull-request?repo=owner/name&number=N`, at most every minute
  while it is open, at most 6 per read). A row's pull request is the one its outputs or the project
  list link to the thread, else the one its session watches (`subscribe_pr_activity`'s input), else
  the last one its replies link to. It fills `TaskList.pr`: the chip "PR #12 · CI failed", the Open PR
  button and the Live Update's "Waiting for CI". The outputs' other https links become extra Open
  buttons (at most 3). Both answers are undocumented: the parsers take the usual GitHub field names
  (`state`, `merged`/`merged_at`, a CI summary such as `ci_status` or `statusCheckRollup`, or a list
  of check runs, `review_decision`) and leave out what they can't read. When a pull request's CI
  turns failed or it is merged between two reads, an alert goes out on the "Pull requests" channel
  (`pull_requests`); it opens the pull request, and a muted row gets none.
- **Fields kept for later:** `TaskList` also has `run`, `wakeAt`, `helpers`, `tokens`,
  `cost`, `work`, `error`, `effort` and `mode`. claude.ai does not give them to the phone yet, so
  they stay empty. The notification, the Sessions screen and the widget
  already know how to show them when they are filled.
- **Reading claude.ai** (`claudeai/ClaudeAiSync`): every `v1/code` call carries `anthropic-version`,
  `anthropic-beta: ccr-byoc-2025-07-29`, `anthropic-client-feature: ccr` and `x-organization-uuid`
  (`ClaudeAi.headers`). A read lists the projects
  (`channels?scope=joined&include_archived=true&limit=200&include_needs_attention_thread_count=true`)
  and keeps those active in the last 7 days and not archived (at most 20), reads each project's
  thread roots (`timeline?limit=200&thread_roots_only=true`) and the open Code sessions
  (`sessions?limit=100&statuses=active&statuses=paused&statuses=failed`), at most once a minute. It runs when the Sessions screen opens or refreshes, from `claudeai/ClaudeAiJob` and from
  `claudeai/LiveSyncService`. A project whose activity mark (`last_activity_at` and
  `last_message_seq`) and unread flag did not change keeps the threads read before, for
  up to 10 minutes after its list was last read (`RemoteSnapshot.readAt`, key `threads:` + project
  id). A failed read keeps the last good one, and `ClaudeAiSync.failedReads` counts how many failed in a row. The read is kept in the `claude_ai_login` DataStore (not backed up,
  forgotten on sign-out), so the widget and the notifications have it after a restart.
- **Background reads** (`claudeai/ClaudeAiJob`): a JobScheduler job reads about every 15 minutes
  (the shortest period Android allows), and again about a minute later while a project chat waits for
  Claude's reply. No new library. Android drops the job when the phone restarts: with the setting
  "Start with the phone" on (`start_with_phone`, off by default), `claudeai/PhoneStartReceiver` is
  enabled and Android wakes the app after a restart or an update (`BOOT_COMPLETED`,
  `MY_PACKAGE_REPLACED`), which plans the job again and asks for a read in about a minute. Without
  it, the reads start again when Clauder is opened.
- **Following live** (`claudeai/LiveSyncService`, `claudeai/LiveFollow`): after a read that shows a
  session working, or waiting for under 2 hours, `ClauderApp.syncClaudeAi` starts a foreground
  service of the data sync type. It keeps claude.ai's own event streams open (`claudeai/LiveStreams`,
  `LiveListener`, at most 4: a project's `messages/stream?from=tail` for its threads, a plain
  session's `events/stream`). On a project stream only `thread_starting`, `thread_session_bound`,
  `channel_message_updated`, `thread_resolved`, `session_activity` and `channel_message` (for the
  project chat alerts) start a read; on a session stream only `session_update`. Reads come at most
  every 4 seconds. A stream that drops is opened again after 2, 4, 8 … up to 60 seconds, and the
  events it sends on connecting start a fresh read. A stream
  that closes as soon as it opens keeps its growing pause (it starts anew only after the stream
  stayed open for 30 seconds, or 5 seconds when it brought an event). A stream line longer than 200,000 characters (a tool's result) is cut, not read whole. While every followed row has an open stream, claude.ai is read
  anyway every 3 minutes in case an event was missed; while one is missing (refused, dropped, or more than 4 wanted), every 15 seconds. It stops by itself once nothing works or waits, on sign-out, once claude.ai couldn't be read (5 reads in a row without an answer and a last answer more than 10 minutes old, or a last answer more than an hour old: `LiveFollow.trusted`, so a "Working" row the phone can no longer check doesn't keep it reading; the 15-minute reads go on and the first one that answers starts it again), once claude.ai no longer accepts the sign-in, or when Android's daily
  limit for this service type ends it (`onTimeout`). While it runs it shows a quiet,
  minimum-importance notification ("Following Claude live", channel `live`) with the number of
  sessions it follows. Android refuses to start it from the background unless the app's battery use
  is Unrestricted; then the 15-minute job is the fallback, and Settings shows a hint whose Allow
  button opens Android's own "always run in background?" popup
  (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`), or the app's settings page on phones without it.
- **Notifications permission:** on Android 13 and later the app asks for the notification
  permission each fresh start while it is missing (`tasks/NotificationAsk`); Settings keeps its own
  Allow button.
- **Signing in to claude.ai:** Settings → claude.ai opens claude.ai's own sign-in page in a WebView
  (`ui/claudeai/ClaudeAiLoginScreen`). As soon as claude.ai sets its `sessionKey` cookie, the app
  keeps an encrypted copy (`claudeai/ClaudeAiLogin`: AES-GCM with a key in the Android Keystore, in
  the DataStore `claude_ai_login`, not backed up) and clears the WebView's cookies and site data.
  **Test** calls the private endpoints the Claude app uses (`claudeai/ClaudeAi`,
  `claudeai/ClaudeAiClient`) and shows a copyable report of HTTP codes, field names, counts and
  status values only (`claudeai/Probe`). The calls run on the phone because claude.ai answers server
  traffic with a Cloudflare bot check. Endpoints and shapes: `docs/spike-claude-ai-api.md`.
- **Changes and notifications:** after each read, `ClauderApp.showRemoteChanges` compares the rows
  with the ones before (`RemoteThreads.changes`) and updates the notification of each session whose
  shown state changed, and cancels the ones that are gone. The first read after signing in is silent.
- **Project chat replies** (`claudeai/ProjectChat`): each read also reads the project chat
  (`timeline`) of every project whose `last_timeline_seq` changed, and alerts on the quiet "Project chat"
  channel (`project_chat`) when Claude posted a top-level message after the person's latest
  one there, newer than anything seen before and at most 2 hours old (cards without text don't
  count). Title: the project's name; text: the reply's start as plain text; tap: the project on
  claude.ai. One alert per project: only the first reply to a message sounds, later ones update it
  quietly, and it goes away once claude.ai reports the chat read (`has_unread` back to false). The
  first look at a chat only remembers where it stands. The phone keeps per project only marks, times
  and message ids (`ChatWatch`), never message text.
- **Notifications:** one per session by default (id from the session key). `tasks/LiveUpdate` works
  out what it shows: one progress segment per step (or task), done ones filled, a point on the
  active one, the current and next one, and the thread's status in the Claude app's words when it
  waits or has finished. A thread that needs you or a session that needs input is titled "Claude
  needs your input", as the Claude app's own notifications are. Android 16 shows it
  as a Live Update (`ProgressStyle`, promoted ongoing); older versions get a standard progress
  notification. A tap opens the session on claude.ai.
  With "One notification for all sessions" (`Settings.summaryNotification`, backed up) the phone
  posts one ongoing summary (`Summary`, `TaskNotifier.showSummary`) and only the sessions that wait
  for you get their own, alerting, notification (`NotificationPlan`). The summary is then the only
  Live Update: those "Waiting on you" notifications are plain ones, not ongoing or promoted, so
  they can be swiped away (`LiveUpdate.from(summaryMode = true)`). They also have no progress bar and
  no status bar chip (`LiveUpdate.plain`), so on Android 16 they don't look like a second Live
  Update. "Alert when Claude waits" (`Settings.waitingAlerts`, backed up, on by default) can be
  turned off for people who rely on the Claude app's own notifications: a session that waits for
  you then stays on its status's channel but makes no sound and gets no tint or Answer button (or, in
  summary mode, shows only in the summary) (`NotifyPrefs`, `NotificationPlan.kind`). On Android 16 the summary's
  progress bar has one block per session (`SummaryBar`), waiting on you or working, each in its own
  colour (`res/values*/colors.xml`), with a dot at how far that session is. Its status bar chip
  (`Chip`) reads "1 waiting on you" when any thread is in Waiting on you, else "1 ready for review",
  else "2 working"; a session's own Live Update chip reads "3/5" while it works, else its status
  ("Needs you", "Ready for review", "Resolved"). A Wear OS watch (Wear OS 7 and later) shows a bridged Live
  Update in its tray as the app name plus this chip, so the chip says what is going on instead of a
  bare count. A Live Update can't be expanded, so its one collapsed line carries what matters: for a
  session, what Claude is on or asks; for the summary, the sessions' projects (else repository, else
  thread title) in the blocks' order, each once with "x2" when it has several sessions (or, with one
  session, what that session is doing), with the steps done as sub text.
- **A channel per status:** every status that gets a notification has its own channel, named with
  the Claude app's word (`NotificationPlan.channelId`, `TaskNotifier.createChannels`): Needs you
  (`needs_you`) and Needs input (`needs_input`) at default importance (sound), Ready for review
  (`ready_for_review`) and Working (`working`, the Live Updates) at low importance (in the shade,
  no sound). Idle, failed, resolved, completed and archived threads get no notification of their
  own, as in the Claude app. Next to those: "All sessions" (`all_sessions`, the summary and the
  shade's bundles), "Project chat" (`project_chat`, low), "Pull requests" and "Live connection".
  Settings has one "Notification channels" row that opens Clauder's notification settings, where
  each channel's sound, vibration and pop-up can be set. Needs-action and FYI also look different
  (`NotificationPlan.Kind`): Needs you and Needs input are titled "Claude needs your input", tinted
  in the "waiting on you" colour and have an Answer button; Ready for review keeps the thread's
  title with "Ready for review" in the header, is tinted grey and has no Answer button. A new reply
  in a thread that is Ready for review (its `last_reply_at` moved, `AlertLedger.newReply`) posts
  its notification again, also after it was swiped away; plain sessions, which have no reply time,
  don't count.
  The channels of earlier versions (`waiting`, `updates`, `task_progress`, `chat_replies`, `runs`)
  are deleted. Whether it
  sounds is decided per thread by `AlertLedger`, which remembers (device-only, `alert_marks` in the
  claude.ai sign-in store) the status each thread last alerted with and since when it works. A
  thread sounds when it first waits on you (Needs you, Needs input or Ready for review), and
  again only after it worked for 2 minutes in one go (a real new turn), when it waits more urgently
  than when it last alerted (a question after a result), after it was resolved, or 6 hours after its last alert. Short
  wakes that go Working and back, idle flaps, a new reply in a waiting thread and a switch between
  waiting statuses update the notification silently. Every other post is silent too
  (`setSilent` unless the ledger said to alert), so a notification posted anew after being swiped
  away or after a working spell never sounds by itself.
- **Screens:** Sessions (`ui/tasks/TasksScreen`), a thread's details (`ui/tasks/ThreadScreen`) and
  Settings (claude.ai sign-in, notifications, appearance; one page of grouped tiles built from
  `ui/theme/SettingsKit.kt` and `ui/theme/Tiles.kt`), with the claude.ai sign-in page as a
  child of Settings. Sessions, Projects and a project's page follow the Claude app's look
  (`ui/theme/Sheet.kt`): a large serif title with round icon buttons on `surfaceContainer`, and the
  content on a `surface` sheet with 28dp top corners under it; the title shrinks to one line while
  the list scrolls. The Sessions screen has the Claude app's own sections, in its order
  (`tasks/SessionsLayout`, `ThreadStatus.Section`): Waiting on you (Needs you and Needs input),
  Working (one panel), Ready for review, Failed, Idle and Resolved (Resolved and Completed). Newest first in each; a time that can't be read counts as recent. Empty sections are
  left out. Every section has a header "Label · count" with a chevron: a tap folds it or opens it
  again (kept while the screen turns). Resolved shows its newest five, then "Show N more".
  Section labels are sans serif; thread titles are serif.
  Every thread shows the status ring (`tasks/StatusRing`, drawn by `ui/tasks/StatusRingGlyph`): the
  app icon's segmented ring with one segment per step (or task), at most eight; longer lists scale
  down, rounded so the ring never looks further along than the list. Done segments are filled, the
  step Claude is on pulses (still when animations are off), and the middle holds a dot when the thread
  waits for you or a check when it is done. An error turns it red; a thread that ended early or went
  quiet is grey. The ring is decorative: the row always says the state in words.
  Rows (`ui/tasks/ThreadRows.kt`, shared by Sessions and a project's page) show the ring (smaller
  for Idle and Resolved), the serif title with its short time at the end ("now", "4m", "2h", "3d",
  then the date; `tasks/ShortTime`), a preview line and tags. The preview is what Claude asks (two
  lines, Waiting on you and Ready for review), "Step x of y · what it does" (Working), why it
  stopped (Failed) or nothing (Idle, Resolved); on Sessions the project's name comes first. Tags show
  the pull request ("#92", coloured by its checks: green when they pass or once merged, red when
  they failed), how many outputs the thread delivered (`tasks/ProjectLibrary.delivered`) and Muted.
  Waiting on you rows sit on `primaryContainer`. Working is one group of cards on `surfaceContainer`
  (20dp outer corners, 2dp gaps); every card has a soft glow in the primary colour drifting across
  it, drawn over the card's own colour so it isn't hidden, and the cards start at different points
  of the loop (`RunningGlow`, `GlowMotion`; still when animations are off). A tap on a row opens its details; the buttons at
  its end resolve it (while open) and open it in the Claude app.
  The details page is a child page with a one-line header: back, the project's icon and name, and
  open in Claude. Then the large ring with the state and time, the serif title and the pull request
  tag; while a decision card is open (claude.ai's `open_decisions`), the question with every option
  and what it would do, the recommended one marked, and "Answer in Claude" (Clauder only reads, so
  the answer is given in the Claude app; the options come from the `request_decision` call in the
  session's events). Other waits get the "Claude asks" card with Answer; else what it is doing or
  its summary. Then the steps (and Claude Code's tasks, folded), "From this thread" (the pull
  request with its CI and review, the workflow run, the pages it delivered), and the model and
  usage, with Mute (while it works or waits) or Unmute. Opening the page marks the thread read on claude.ai (see Row buttons). Under the title sits
  Resolve, which returns to the page the thread was opened from (Sessions or the project's page)
  and resolves the thread through the same Undo snackbar as a row's Resolve.
- **Projects tab** (`ui/projects/ProjectsScreen.kt`): one row per claude.ai project from the
  last read (`claudeai/ProjectOverview`), with the icon and colour picked for it in claude.ai (the
  channel's `icon` and `color`, mapped to one of Clauder's shapes and tints by `tasks/ProjectLook`:
  the words of the icon name pick the shape, unknown ones get a folder; a colour name or hex code
  picks the nearest tint), the serif name, when it last changed, and how many
  threads wait for you (in the primary colour), work and are open. Projects with a waiting thread
  come first, then those with a working one, then by latest activity. claude.ai pins projects
  through its protobuf API, not the JSON one Clauder reads, so there are no Pinned/All groups.
  A tap opens the project's page: its icon and name over three tabs. Threads lists the project's
  threads with the Sessions screen's sections, rows, buttons and selection, and a tap opens the
  thread's details (back returns to the project). Library lists what its threads delivered (pages,
  artifacts, files; newest thread first, each once), Pull requests their pull requests with checks
  and review (`tasks/ProjectLibrary`). A tap opens the item; the arrow at its end opens the thread
  it came from. Every Projects row and the project page's header have an open-in-new button that
  opens the project itself on claude.ai (`ProjectChat.url`, `https://claude.ai/code/project/<id>`;
  the Claude app does not open project pages, so it lands in the browser).
- **Sign-in:** until Clauder is signed in to claude.ai, Sessions and Projects show what it reads,
  the warning about private endpoints and a Sign in button that opens the sign-in page directly.
- **First read and failures:** `ui/ClauderRoot` reads claude.ai whenever the app opens or comes
  back (and right after signing in), whichever page shows. Until that read has finished, Sessions,
  Projects, a project's Threads tab and a thread's details show placeholders when they have
  nothing yet; a read without an answer shows "Couldn't reach claude.ai" with Retry
  (`tasks/ReadState`). A thread only shows "Thread not found" once claude.ai has answered.
- **Sign in again:** when claude.ai's organization list answers a read with 401 or 403
  (`claudeai/SignInCheck`; Cloudflare's HTML bot check doesn't count, and neither does one
  organization refusing its projects), or the stored sign-in can no longer be opened on this phone,
  `ClauderApp.signInRefused` sets a flag in the `claude_ai_login` DataStore
  (`ClaudeAiLogin.needsSignIn`), cancels the 15-minute job and stops the live service. Settings then
  shows "claude.ai signed you out" with Sign in again in place of "Signed in to claude.ai", and
  Sessions shows the same above the rows it last read (or alone when there are none). Nothing is
  read until the person signs in again (a new sign-in clears the flag and starts from nothing) or
  signs out, except a Refresh they tap themselves: if claude.ai answers that, the flag goes and the
  background reads start again. Notifications, the widget and the tile keep what was last read.
- **Sign out** (Settings) asks first, then stops a read that is still running and removes what was
  read with the sign-in: the stored sign-in, thread list and chat marks, the notifications, the widget
  and tile counts, the muted sessions, and the project shortcuts (`ClauderApp.signOutClaudeAi`). A
  project shortcut someone pinned can only be removed by the launcher, so it loses the project's
  name and is greyed out until that project is listed again.
- **One account at a time:** signing in over an earlier sign-in clears the same things (not the
  mutes: it can be the same account again). Three guards keep one account's data from showing
  under another. `ClauderApp.account` is held while signing in or out and while a read stores and
  shows what it found, never during a call to claude.ai. `ClaudeAiSync.generation` counts the
  switches: a read, resolve or mark-as-read that began before one is dropped. And every write to the
  store checks that the sign-in it was read with is still the stored one (`ClaudeAiLogin.editFor`);
  each sign-in gets a new Keystore key.
- **Changes during a read:** what is resolved or marked read here while a read runs is applied
  again to that read's result, which may have been asked for before the change.
- **Answers that can't be trusted:** no network, a server error, "too many requests" or an answer
  that isn't JSON (`CallResult.unanswered`, `readable`) keeps what was read before. Clauder only
  moves to another organization when claude.ai refuses the stored one. Outputs that didn't
  answer are asked again after a minute. A damaged settings file on the phone starts empty instead
  of stopping the app.
- **Refresh:** the Sessions, Projects and project page headers and the widget header have a refresh button
  (pull-to-refresh still works on Sessions). They all go through `claudeai/ClaudeAiRefresh`, which
  reads claude.ai now and shows a spinner while it runs; the widget's button is
  `widget/RefreshAction`.
- **Quick Settings tile** (`tile/ClauderTileService`): shows the same summary line when Quick
  Settings opens, and opens Clauder when tapped. Settings offers to add it on Android 13 and later.
- **Widgets (Glance):** `widget/TasksWidget` shows the Sessions screen's Waiting on you, Working
  and Ready for review sections (`SessionsLayout`), under a bold serif header with the same summary
  line as the tile and a round refresh button. Failed, idle and resolved
  threads stay in the app (only "No sessions right now" when nothing is left). Each section is its
  label and one group of tiles (`TileGroup` in `widget/WidgetParts`: 20dp outer corners, 4dp
  between tiles, 2dp gaps), one tile per thread: its status ring, bold serif title, what Claude
  asks (or the step it is on and "Step x of y") and "project · time". `widget/CountsWidget` is a
  slim status widget (4×1, down to 2×1, `SizeMode.Responsive`): one group of tiles side by side,
  for Waiting on you (needs you, so on the accent's container), Working and Ready for review, each
  with its ring, its number in the serif face and its words when there is room. Muted sessions are left out of its numbers. `tasks/CountsBar` works out which counts fit the width and which get their words. A
  tile opens Sessions. The colours come from the wallpaper (`widget/WidgetColors`,
  `res/values/colors.xml`), not from the app's theme or its Dynamic color setting. A status ring is
  one white picture per colour role (`tasks/RingTone`, `widget/RingBitmap.layer`) that the launcher
  tints, so nothing has to be redrawn when the phone goes dark. A widget column shows at most ten
  children, so long lists are split (`tasks/ChildLimit`). The widget picker shows
  `res/layout/widget_tasks_preview.xml` and `widget_counts_preview.xml`. Both widgets use the
  system widget corner radius and read their data as flows inside their content, so a widget on
  screen follows every change; `widget/Widgets` redraws both after a read, a sign-out or a change
  of mutes (`ClauderApp`). Taps on them and on notifications go through `links/OpenLinkActivity` (not
  exported), which opens only https claude.ai links (`ClaudeApp.safeUrl`).
  Every "Open in Claude" (Sessions row, Thread details, widget, notification) takes its link from
  `LiveUpdate.openUrl`: the thread's own `session_` page, so also for a thread that has no
  notification (idle, no steps). Only a row without a claude.ai link opens Claude Code.
- **Mute:** a session's notification (`tasks/MuteReceiver`) and its details page have a Mute button. A muted session
  stays on the Sessions screen and in the widget, with Unmute on its details page, but gets no notification
  (`tasks/MuteList`). Muted keys are kept in `device_state`.
- **Notification buttons and ring:** a notification that waits for you starts with Answer (opens
  the thread in the Claude app, like a tap), then Mark resolved, then the attached page or pull
  request while there is room (Android shows three; Mute comes last). Alerts and the progress
  notifications on Android 15 and older carry the thread's status ring as their large icon
  (`RingBitmap`, in Clauder's light or dark colours); Live Updates keep their segmented bar.
- **Mark resolved:** a session that waits for you has a Mark resolved button on its notification
  (`tasks/ResolveReceiver`) and on its card on the Sessions screen. It only goes to claude.ai
  (`ClauderApp.resolveThread`, `ClaudeAiSync.resolve`): `PATCH v1/code/channels/{channel}/threads/{thread}`
  with `{"resolved":true}`, the call the Claude app's own Resolve makes. The thread is found in the
  last read (`RemoteThreads.threadFor`) and its row goes away at once. A plain session's row
  (`claudeai:session:<id>`) first asks claude.ai for that session (`v1/code/sessions/{id}`) and
  resolves the thread its `hearth_binding` names (a chan_... project id and a cmsg_... thread id). A
  session with no thread is set aside on the phone only (`RemoteSnapshot.dismissed`: session id and
  its `last_event_at`), and the resolved thread's sessions are set aside the same way, so neither
  comes back as a waiting row until claude.ai reports a newer event. Without an answer from claude.ai
  nothing is set aside: the row and the notification come back.
- **Row buttons and selection (Sessions screen and a project's thread list):** each row has a Resolve
  button (only while it isn't finished) (`tasks/RowActions`, `ui/tasks/RowActionsUi`). A long press starts a selection
  (`tasks/Selection`): checkboxes take the rings' place, a tap selects, a section header (Sessions)
  selects or clears its section, and the top bar shows the count with Select all and Resolve for the
  selected rows it fits. Back or the close button ends it. Screen readers get the
  buttons as custom actions. Resolve hides the rows and shows one snackbar with Undo; the resolve
  calls (above) go out only when it times out, one per thread, so Undo needs no claude.ai call. The
  details page's Resolve uses the same Undo. **Marking read** (`claudeai/ReadMarks`): opening a thread's
  details page while claude.ai says it is unread (`RowActions.marksReadOnOpen`) sends what the
  Claude app sends when a thread is opened, quietly (a failure is tried again on the next open): for a thread, it reads the thread
  (`channels/{ch}/threads/{t}?limit=50`) for its newest message and posts
  `channels/{ch}/mark_read` with `thread_id` and `last_read_message_id`; for a plain session, it
  reads the newest event and posts `sessions/{id}/mark_read` with `event_id`. The bodies are the
  Claude app's own request types (`MarkChannelThreadReadRequest`, `MarkSessionReadRequest`). Both screens share
  `rememberRowActions`; a project page row is `ProjectOverview.Thread.row`, so idle threads can be
  resolved there too.
- **App shortcuts:** a long press on the app icon offers Sessions and the three projects
  that changed last (`shortcuts/AppShortcuts`, dynamic shortcuts with ids starting `v2.`, picked by
  `shortcuts/ShortcutPlan`). They open Clauder's own screens, never the Claude app: each is an
  Intent to `MainActivity` with an action from `shortcuts/AppLaunch`, which `ClauderRoot` opens and
  then clears. The widget buttons use the same intents. `to.wim.clauder.action.ISSUES` went with the
  Issues tab (5 Dec 2026) and now just opens the app. The list is set at start and after a read
  whose latest projects changed (launchers limit how often it may change). Shortcuts pinned by
  versions before 22 Nov 2026 (ids without `v2.`) and a pinned New note (`v2.new_note`, gone
  with notes) are greyed out, since only the launcher can remove them.
- **Old Worker data:** earlier versions used a Worker and push messages. On start,
  `SettingsStore.forgetWorker()` deletes what they left: `worker_url`, `token`,
  `registered_fcm_token` and `sessions_cache`.
- **Stored data:** theme, Dynamic color, the two notification settings, the start screen
  (`start_tab`) , the New issue button (`new_issue_button`) and starting with the phone (`start_with_phone`) in `backed_up_settings`;
  muted sessions in `device_state` (not backed up); the encrypted claude.ai sign-in, the last read,
  the organization and the project chat marks in `claude_ai_login` (not backed up). See
  `settings/SettingsStore.kt` and `claudeai/ClaudeAiLogin.kt`.

## New issue
Notes made way for GitHub issues (4 Dec 2026, Wim's choice): things to follow up on later go in
the project's GitHub issues, which Claude can read too. The Issues tab that came with it was
removed again on 5 Dec 2026; what stays is a New issue button on each Projects row, which can be
turned off under Settings > Appearance. Clauder only links to GitHub; it doesn't read or write
issues itself.

- **Where the repositories come from:** the pull requests a project's threads opened, as Clauder
  already reads them (`tasks/GitHubIssues`): each repository once, the newest thread's first,
  ignoring case. The button goes to the first one. A project whose threads never opened a pull
  request has no repository yet, and no button.
- **Link:** `https://github.com/<owner>/<repo>/issues/new`, opened with `ClaudeApp.openAny` (the GitHub app or the browser).
- **Old notes:** on start, `SettingsStore.forgetNotes()` removes the `notes` key (backed up) and
  `notes_sync` (this phone). The `NOTES.md` files earlier versions wrote to project files stay
  there; Clauder no longer writes to project files.

## Structure
```
app/src/main/kotlin/<package>/
  MainActivity.kt          Entry point. Only sets up the theme and the first screen.
  ui/theme/Theme.kt        Material 3 theme (light/dark, dynamic colour).
  ui/<feature>/            One folder per screen/feature:
    <Feature>Screen.kt       Composables: display state, forward clicks. No logic.
    <Feature>….kt            Plain Kotlin logic (no Android types) → unit tested.
app/src/main/res/
  values/strings.xml       All user-visible text (English, the default).
  values-xx/strings.xml    Dutch, French, German, Spanish and Italian. Every string must exist in every language.
app/src/test/kotlin/       JVM unit tests (mirrors the main package structure).
scripts/                   Release helpers (Python/Java) and the emulator tests
                           (emulator-flows.sh, emulator_ui.py), with their own tests.
.github/workflows/         ci.yml (every PR), emulator.yml (started by hand),
                           release.yml (signed releases).
```

## Conventions
- **Single `app` module.** Split into modules only if the app grows large; record it in `decisions.md`.
- **Logic in plain Kotlin classes** with no `Context`, `View` or Compose types, so it can be
  tested on the JVM. Example: `tasks/LiveUpdate.kt`.
- **UI state**: small screens use `rememberSaveable`. When a screen gets real logic or data,
  add a `ViewModel` (`androidx.lifecycle:lifecycle-viewmodel-compose`) that exposes a
  `StateFlow<UiState>` and calls into the plain-Kotlin logic. Record it in `decisions.md`.
- **Navigation**: two top-level destinations in a bottom `NavigationBar`, Projects and Sessions
  (`ui/ClauderRoot.kt`, a saved tab); the app opens on the start screen picked in Settings
  (`settings/StartTab`, Projects at first). Settings, the claude.ai sign-in and a project's thread list
  are child pages with a back arrow and no navigation bar (saved flags and `BackHandler`; Back on
  another tab returns to the start screen; a thread opened from a project's page goes back to it). Pages change with Material's shared-axis X transition, instantly
  when animations are off. With more screens, use Navigation Compose.
- **Persistence**: Jetpack DataStore (version already in the catalog). Wrap it behind a small
  repository interface so logic tests can use a fake. Decide per value whether it is backed up
  (see "Backup" below).
- **No analytics, crash reporting or ads**, and no network use besides reading claude.ai on the
  phone, unless the owner agreed (see `CLAUDE.md`), in which case update `PRIVACY.md`.
- **Strings** in resources only; plurals via `<plurals>`.
- **Versions** of libraries only in `gradle/libs.versions.toml`.
- **App identity** (`applicationId`/`namespace`) only in `app/build.gradle.kts` (`appId`).

## Backup
Android backs up app data to the user's Google account (if they turned backup on) and copies it
to a new phone during set-up. The app decides which files take part, in
`app/src/main/res/xml/data_extraction_rules.xml` (`cloud-backup` = Google account,
`device-transfer` = new phone). The rule is an **allow list**: only listed files are copied, so a
new file is never backed up by accident.

- **Backed up:** settings the user chose and would want back after a reset or on a new phone
  (theme, layout, toggles, names). Keep them in one DataStore named `backed_up_settings`
  (`preferencesDataStore(name = "backed_up_settings")`), which the rules already list.
- **Not backed up:** sign-in tokens, passwords and API keys (security, and keys encrypted with the
  Android Keystore can't be read on another phone anyway); state that only means something on this
  phone (a running job, notification IDs, "switched on right now"); settings that only work after
  a permission or set-up on this phone; copies of data an online service can download again; caches
  (Android never backs up `cacheDir` and `noBackupFilesDir`). Keep these in another DataStore file.
- Android rules work per **file**, not per key. Moving a value from one file to another in an app
  that is already released needs a `DataMigration` (see Snoozer's `MoveKeysMigration`).
- `BackupRulesTest` checks both sections list exactly the settings file. Change the test together
  with the rules, and update `PRIVACY.md` when what is backed up changes.
- **minSdk below 31:** Android 8-11 ignore `data_extraction_rules.xml` and read
  `android:fullBackupContent` instead. Add `res/xml/backup_rules.xml` with the same `include` lines,
  point `fullBackupContent` at it in the manifest, and let `BackupRulesTest` check it too.
- To test on a phone: change a setting, then open Settings, search for "Backup" and tap **Back up now**. Uninstall the app and install the same APK again: the
  setting comes back. Restore only works for an APK signed with the same key.
