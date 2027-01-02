# Architecture

## This app
Clauder shows what your Claude sessions on claude.ai are doing: which wait for you and which work.
The phone reads everything from claude.ai itself. There is no server of our own, no hooks and no
push service.

- **Data flow:** while signed in to claude.ai (see "Signing in to claude.ai"), the phone reads the
  project thread lists and the Code session list, turns them into rows (`claudeai/RemoteThreads.rows`)
  and shows them in the app's list, in the notifications, the widget and the Quick Settings tile.
  `ClauderApp.board()` is `RemoteThreads.rows(snapshot)`, the last read kept by `claudeai/ClaudeAiSync`.
- **Rows:** only sessions that need attention are rows. That is each project thread that waits for
  you or works, and each plain Code session (not bound to a project thread, not a project's own
  chat or overview) that does. A thread that failed waits for you. A row's key always starts with `claudeai:` (`claudeai:<thread id>`, or
  `claudeai:session:<session id>` for a plain session). The app's list also has idle,
  landing, resolved and completed threads (`includeInactive`); archived ones never show.
- **Status** (`tasks/ThreadStatus`): every row carries one status, read literally from one
  claude.ai field and named with the word the Claude app itself shows for that value. The screens,
  the widgets, the status bar chip, the summary, the notification channels and the alerts all read
  their words and grouping from it (`statusLabelRes`), so they always agree.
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
  - **Landing** is the one status that needs a second answer: a thread or session that would be Ready
    for review or Idle, while its pull request is in the merge queue, or approved with auto-merge on
    (`PullRequest.landing`). That is how the Claude app groups it. The field names for auto-merge and
    the queue are GitHub's and not yet seen in claude.ai's answer: without them nothing is ever landing.
  - The groups are those of a project's Overview in the Claude app
    ([documented here](https://code.claude.com/docs/en/claude-projects)): Waiting on you (a question, an
    approval or an error), Working, Ready for review, Landing, Idle and Resolved.
  - Each status has a coarse `SessionState` (who acts next: Waiting, Running, Idle, Done, Ended)
    and a section (`ThreadStatus.Section`).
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
  (`mcp__hearthbot__post_message`, as plain text), the model (a `model` field starting with `claude-`) and the
  newest `rate_limit_event` (status `rejected` gives the reset time; any other status lifts it).
  A claude.ai row then shows, while waiting, the thread's open decision (`open_decisions` not
  empty: the decision's question, else the card's) or else the reply's start as its "need"; its
  summary is `status_line`, else the reply; the model
  shows next to the state; a pause shows as "Paused by a rate limit until 14:30" (a `Doing` of
  kind `RateLimited`) until the reset. **Unread:** Clauder shows no unread state anywhere (no dot,
  no bold title, no Mark as read button; since 4 Dec 2026). It still reads `has_unread` (`unread`)
  so that opening a thread's details marks it read on claude.ai (below), as the Claude app
  does. A project whose
  `has_unread` changed, or that has an unread thread, has its thread list read again even when its
  activity marks didn't move (`RemoteThreads.keepsThreads`), because reading a thread in the Claude
  app clears its flag without moving them. The same goes for a project with a thread whose session
  changed status, came or went (`RemoteThreads.sessionsMoved`). When a project leaves the list, the sessions of its threads are
  remembered (`RemoteSnapshot.left`), so they don't come back as plain Code sessions. Any other session that fits no
  thread is asked once which project it belongs to (`RemoteThreads.unlooked`, `looked:` in `readAt`; 20 per read): after
  a new sign-in nothing is remembered yet. One of a project that isn't listed is left out, and one of a project whose
  threads couldn't be read waits for the next read. An organization without projects is used but not remembered, so the
  next read looks at the account's others again; a remembered one without projects or sessions gives way to one with projects. Opening the app and a refresh read every list again.
  A new thread doesn't move them either: when the session list has a working or waiting session that
  no known thread has, every thread list is read once to find it (`RemoteThreads.newcomers`; the
  `unbound:` mark in `readAt` stops a plain Code session from causing that again). A row counts as changed for its
  notification when anything in it changed, not only its state, so a new question updates the
  alert quietly (whether it sounds is up to `AlertLedger`, see "Waiting alert").
- **Pull requests** (`claudeai/ClaudeAiExtras`, `claudeai/PullRequests`,
  `claudeai/ThreadOutputs`): after the lists, and only for rows that show (working or waiting), the
  read also asks for each thread's outputs (`v1/code/channels/{id}/threads/{id}/outputs`, again only
  when the thread changed, at most 6 per read), each such project's pull request list
  (`v1/code/channels/{id}/pull_requests?limit=50`, at most every minute) and claude.ai's lookup of each
  linked pull request (`v1/code/github/pull-request?repo=owner/name&number=N`, at most every minute
  while it is open, at most 6 per read). A row's pull request is the one its outputs or the project
  list link to the thread, else the one its session watches (`subscribe_pr_activity`'s input), else
  the last one its replies link to. It fills `TaskList.pr`: the chip "PR #12 · CI failed", the Open PR
  button and the Live Update's "Waiting for CI". The pages and files in the outputs are left alone: the Claude app shows those. Both answers are undocumented: the parsers take the usual GitHub field names
  (`state`, `merged`/`merged_at`, a CI summary such as `ci_status` or `statusCheckRollup`, or a list
  of check runs, `review_decision`) and leave out what they can't read. When a pull request's CI
  turns failed or it is merged between two reads, an alert goes out on the "Pull requests" channel
  (`pull_requests`, no sound); it opens the thread, with the same buttons as the thread's own
  notification, or without a thread the pull request. A muted thread gets none, and checking off or
  muting the
  thread takes it away, as do resolving it in the Claude app and checks that no longer fail (a fix runs or passed). A landing pull
  request is followed to its merge, also under an idle thread or a plain session. "Closed" in the
  project's list is only believed once the lookup says it wasn't merged.
- **Fields kept for later:** `TaskList` also has `run`, `wakeAt`, `helpers`, `tokens`,
  `cost`, `work`, `error`, `effort` and `mode`. claude.ai does not give them to the phone yet, so
  they stay empty. The notification, the app's list and the widget
  already know how to show them when they are filled.
- **Reading claude.ai** (`claudeai/ClaudeAiSync`): every `v1/code` call carries `anthropic-version`,
  `anthropic-beta: ccr-byoc-2025-07-29`, `anthropic-client-feature: ccr` and `x-organization-uuid`
  (`ClaudeAi.headers`). A read lists the projects
  (`channels?scope=joined&include_archived=true&limit=200&include_needs_attention_thread_count=true`)
  and keeps those active in the last 7 days and not archived (at most 20), reads each project's
  thread roots (`timeline?limit=200&thread_roots_only=true`) and the open Code sessions
  (`sessions?limit=100&statuses=active&statuses=paused&statuses=failed`), at most once a minute in the background. It always runs when the app opens, comes back or refreshes (`claudeai/ReadReason`), and from `claudeai/ClaudeAiJob` and from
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
  every 4 seconds, and with the phone's screen off at most every 10 seconds (`LiveStreams.minGap`), as a
  working thread sends events all the time and each read is several calls. A stream that drops is opened again after 2, 4, 8 … up to 60 seconds, and the
  events it sends on connecting start a fresh read. A stream
  that closes as soon as it opens keeps its growing pause (it starts anew only after the stream
  stayed open for 30 seconds, or 5 seconds when it brought an event). A stream line longer than 200,000 characters (a tool's result) is cut, not read whole. While every followed row has an open stream, claude.ai is read
  anyway every 3 minutes in case an event was missed; while one is missing (refused, dropped, or more than 4 wanted), every 15 seconds, or every minute with the screen off. It stops by itself once nothing works or waits, on sign-out, once claude.ai couldn't be read (5 reads in a row without an answer and a last answer more than 10 minutes old, or a last answer more than an hour old: `LiveFollow.trusted`, so a "Working" row the phone can no longer check doesn't keep it reading; the 15-minute reads go on and the first one that answers starts it again), once claude.ai no longer accepts the sign-in, or when Android's daily
  limit for this service type ends it (`onTimeout`). While it runs it shows a quiet,
  minimum-importance notification ("Following Claude live", channel `live`) with the number of
  sessions it follows. Android refuses to start it from the background unless the app's battery use
  is Unrestricted; then the 15-minute job is the fallback, and Settings shows a hint whose Allow
  button opens Android's own "always run in background?" popup
  (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`), or the app's settings page on phones without it.
- **On and off** (`SettingsStore.on`, `ClauderApp.setOn`): the switch in the title bar and the Quick Settings tile
  change the same value, and so does Settings > Background service, which explains it (`ui/settings/BackgroundSection`). Off cancels the 15-minute job, stops the live service and takes every notification away.
  `LiveFollow.allowed` (on, signed in, sign-in still accepted) guards everything Clauder does by itself: the job, the
  live service and the start with the phone; every notification checks the switch too. Opening the app and Refresh still read, without
  notifications, and keep `AlertLedger`'s marks up to date. Turning it on reads claude.ai and shows what waits without a sound
  (`catchingUp`). The widgets show "Clauder is off".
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
  shown state changed, and cancels the ones that are gone. The first read after
  signing in shows what waits without a sound. A question, error or result that is new always shows
  its notification (`AlertLedger.show`), also when the ledger keeps it silent. Android
  takes all notifications away at a restart and an update; at the next start of the app they come
  back without a sound (`ClauderApp.restoreClearedNotifications`), and so they do when notifications are
  allowed again. One that was swiped away stays away until the thread changes status or has something
  new to say (`NotificationPlan.posts`, `newLiveUpdate`).
- **Project chat replies** (`claudeai/ProjectChat`): each read also reads the project chat
  (`timeline`) of every project whose `last_timeline_seq` changed, and alerts on the quiet "Project chat"
  channel (`project_chat`) when Claude posted a top-level message after the person's latest
  one there, newer than anything seen before and at most 2 hours old (cards without text don't
  count). Title: the project's name; text: the reply's start as plain text; tap: the project on
  claude.ai. One alert per project: the channel has no sound; where someone gives it one, only the
  first reply to a message uses it and later ones update it quietly. It goes away once claude.ai reports the chat read (`has_unread` back to false). The
  first look at a chat only remembers where it stands. The phone keeps per project only marks, times
  and message ids (`ChatWatch`), never message text.
- **Notifications:** one per session (id from the session key). `tasks/LiveUpdate` works
  out what it shows: one progress segment per step (or task), done ones filled, a point on the
  active one, the current and next one, and the thread's status in the Claude app's words when it
  waits or has finished. A thread that needs you or a session that needs input is titled "Claude
  needs your input", as the Claude app's own notifications are. Android 16 shows it
  as a Live Update (`ProgressStyle`, promoted ongoing); older versions get a standard progress
  notification. A tap opens the session on claude.ai.
  A thread without steps that waits for you gets a plain notification instead (`LiveUpdate.plain`): no
  progress bar, no status bar chip, and it can be swiped away. Clauder has no notification settings
  of its own: what may alert, and how, is set per channel (below). The status bar chip (`Chip`) of a
  Live Update reads "3/5" while the session works, else its status ("Needs you", "Ready for review").
  A Wear OS watch (Wear OS 7 and later) shows a bridged Live
  Update in its tray as the app name plus this chip, so the chip says what is going on instead of a
  bare count. A Live Update can't be expanded, so its one collapsed line carries what matters: what
  Claude is on or asks.
- **A channel per status:** every status that gets a notification has its own channel, named with
  the Claude app's word (`NotificationPlan.channelId`, `TaskNotifier.createChannels`): Needs you
  (`needs_you`), Needs input (`needs_input`) and Failed (`failed`) at default importance (sound), Ready for review
  (`ready_for_review`) and Working (`working`, the Live Updates) at low importance (in the shade,
  no sound). Idle, landing, resolved, completed and archived threads get no notification of their
  own, as in the Claude app. Next to those, all without a sound: "Project chat" (`project_chat`), "Pull requests" (`pull_requests`) and "Live
  connection" (minimum importance). **The rule** (`NotificationPlan.sounds`): a channel sounds only when
  Claude can't go on without the person. A finished result, a reply, a merge and a failed CI are news;
  Claude works on a failed CI itself and asks when it can't. A phone that already had "Pull requests"
  with a sound takes the lower importance over, unless its owner changed that channel.
  Settings has one "Notification channels" row that opens Clauder's notification settings, where
  each channel's sound, vibration and pop-up can be set. Needs-action and FYI also look different
  (`NotificationPlan.Kind`): Needs you and Needs input are titled "Claude needs your input", tinted
  in the "waiting on you" colour and have an Answer button; Failed is titled "Claude ran into an error", in the same colour, with an Open
  button; Ready for review keeps the thread's
  title with "Ready for review" in the header, is tinted grey and has no Answer button. What a thread's
  notification last told is remembered too (`AlertMark.shown`, `AlertLedger.show`): something new (the next
  reply to review by its `last_reply_at`, another question or error) always shows it again, and so does
  a wait after Clauder took it away itself because the thread worked or went idle for a moment. One that
  was swiped away or opened stays away until then. Plain sessions have no reply time; their result shows
  again after each turn Clauder saw them work. Their questions, and permission prompts in a project thread, have no
  text to compare: there the `sequence_num` of what asks counts (`TaskList.asked`): the latest decision card while one is open, the
  tool call that waits for a permission (of several the first open one), or else the latest message Claude posted, added up
  over the thread's sessions. Only a higher number is a new question; a lower one is an earlier question that still stands. Other events don't, such as the person's own or
  a wake that posts nothing. It is null while the latest events of a session
  that is still going weren't read. At most 8 sessions have their events read at once: the waiting ones first, then those read longest ago.
  Android refuses more than 25 notifications per app: from 18 on, only questions and errors get a new one, and the
  most urgent of a read are posted first.
  The channels of earlier versions (`waiting`, `updates`, `task_progress`, `chat_replies`, `runs`, `all_sessions`)
  are deleted. Whether it
  sounds is decided per thread by `AlertLedger`, which remembers (device-only, `alert_marks` in the
  claude.ai sign-in store) the status each thread last alerted with and since when it works. A
  thread alerts when it first waits (Needs you, Needs input or Failed, which sound; Ready for review alerts on
  its silent channel), and again only after it worked for 2 minutes in one go (a real new turn), when it waits more urgently
  than when it last alerted (a question after a result), when it fails after a question or asks after an error, when its decision card asks another question, when it asks again at least half a minute after its last alert (Claude may have worked between two reads), after it was resolved, or 6 hours after its last alert. Short
  wakes that go Working and back, idle flaps, a new reply in a waiting thread and a switch between
  waiting statuses update the notification silently. Every other post is silent too
  (`setSilent` unless the ledger said to alert), so a notification posted anew after being swiped
  away or after a working spell never sounds by itself.
- **Screens:** one list (`ui/tasks/TaskListScreen`) and Settings (claude.ai sign-in, background service, notifications, appearance;
  one page of grouped tiles built from `ui/theme/SettingsKit.kt` and `ui/theme/Tiles.kt`), with the
  claude.ai sign-in page as a child of Settings. The list follows the Claude app's
  look (`ui/theme/Sheet.kt`): a one-line bar with the app's name and round icon buttons on `surfaceContainer`, and
  the content on a `surface` sheet with 28dp top corners under it.
- **The list** (`tasks/OpenList`, all of it plain Kotlin): what is still open comes first, without
  headers: Waiting on you (threads that failed included), then Ready for review, newest first in each. Then Idle,
  Claude is working, Landing, and Checked off (Resolved and Completed), which is folded until it is tapped
  (`OpenList.Part.folds`) and shows its first few rows, then "Show N more". Empty parts are left out. What is open is counted on the filters
  ("All · 7"): waiting, ready for review and idle threads, not the working or landing
  ones, as there is nothing to do for those yet. "All checked off" shows in the list only when nothing is open, working or landing, and "No threads right now" when there never was a thread. When the read at opening the app fails, a message at the bottom says so, as after Refresh.
  `TaskListContent` only shows what it is given and forwards the taps, so the debug build's
  `demo/DemoActivity` can show it with made-up threads (see `docs/testing.md`).
- **Filters** (`OpenList.groups`): under the title, "All" and one chip per claude.ai project with its
  icon and how many of its threads are open, then one per repository of plain Code sessions. The
  one that changed last comes first; how much is open doesn't move them. Tapping the chosen chip
  again, "All" or Back clears the filter. A tap on the
  project's label on a row filters on it too; the whole list keeps its place for when one comes back.
  With a project chosen, up to two buttons
  sit under the chips: Open project opens it on claude.ai (`ProjectChat.url`,
  `https://claude.ai/code/project/<id>`; the Claude app does not open project pages, so it lands in
  the browser), and New issue makes a GitHub issue (see "New issue").
- **Project looks:** projects come from the last read (`claudeai/ProjectOverview`),
  with the icon and colour picked for them in claude.ai (the channel's `icon` and `color`, mapped to
  one of Clauder's shapes and tints by `tasks/ProjectLook`: the words of the icon name pick the
  shape, unknown ones get a folder; a colour name or hex code picks the nearest tint).
  A working thread, the widgets and the notifications show the status ring (`tasks/StatusRing`, drawn by `ui/tasks/StatusRingGlyph`): the
  app icon's segmented ring with one segment per step (or task), at most eight; longer lists scale
  down, rounded so the ring never looks further along than the list. Done segments are filled, the
  step Claude is on pulses (still when animations are off), and the middle holds a dot when the thread
  waits for you or a check when it is done. An error turns it red; a thread that ended early or went
  quiet is grey. The ring is decorative: the row always says the state in words.
  Rows (`ui/tasks/ThreadRows.kt`) start with a ring to tap that checks the thread off (a working
  thread shows its status ring there, a checked-off one a filled check that puts it back), then the
  serif title, the status in words with its short time ("now", "4m", "2h", "3d", then the date;
  `tasks/ShortTime`) (and Muted), what Claude asks, why it stopped or the step it is on, and labels to
  tap: the project with its icon on its colour, and its pull request with checks and review
  (`ui/tasks/RowLabels.kt`), also while it is unfolded or checked off.
  Working rows have a soft glow in the primary colour
  drifting across them (`RunningGlow`, `GlowMotion`; still when animations are off, and not running at all while no
  working row is in view). A tap opens the
  thread in the Claude app. The arrow at the end unfolds the details in place
  (`ui/tasks/ThreadDetails.kt`): while a decision card is open (claude.ai's `open_decisions`), the
  question with every option and what it would do, the recommended one marked, and "Answer in Claude"
  (Clauder only reads, so the answer is given in the Claude app; the options come from the
  `request_decision` call in the session's events); else what Claude asks or its summary. Then the
  steps, the model and usage, and the thread's actions (see "Actions"). Unfolding a thread marks it read on claude.ai (see "Checking off").
- **Sign-in:** until Clauder is signed in to claude.ai, the list shows what it reads,
  the warning about private endpoints and a Sign in button that opens the sign-in page directly.
- **First read and failures:** `ui/ClauderRoot` always reads claude.ai in full when the app opens or comes
  back, however short ago the last read was (and right after signing in), whichever page shows. Until that read has finished, the list
  shows placeholders when it has nothing yet; a read without an answer shows "Couldn't reach claude.ai" with Retry
  (`tasks/ReadState`). Over a list that is there, the refresh sign shows while it runs, as after a pull.
- **Sign in again:** when claude.ai's organization list answers a read with 401 or 403
  (`claudeai/SignInCheck`; Cloudflare's HTML bot check doesn't count, and neither does one
  organization refusing its projects), or the stored sign-in can no longer be opened on this phone,
  `ClauderApp.signInRefused` sets a flag in the `claude_ai_login` DataStore
  (`ClaudeAiLogin.needsSignIn`), cancels the 15-minute job and stops the live service. Settings then
  shows "claude.ai signed you out" with Sign in again in place of "Signed in to claude.ai", and
  the list shows the same above the rows it last read (or alone when there are none). Nothing is
  read until the person signs in again (a new sign-in clears the flag and starts from nothing) or
  signs out, except a refresh they ask for themselves: if claude.ai answers that, the flag goes and the
  background reads start again. The widget, the tile and the
  notifications of waiting threads keep what was last read; Live Updates of working threads go, and
  one notification ("claude.ai signed you out", channel `sign_in`, no sound) says so.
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
  that isn't JSON or lacks its
  list (`CallResult.unanswered`, `readable`, `hasList`) keeps what was read before. Clauder only
  moves to another organization when claude.ai refuses the stored one. Outputs that didn't
  answer are asked again after a minute. A damaged settings file on the phone starts empty instead
  of stopping the app.
- **Refresh:** pulling the list down, and the refresh button in the widget's header (a widget can't be
  pulled). Both go through `claudeai/ClaudeAiRefresh`, which
  reads claude.ai now and shows a spinner while it runs; the widget's button is
  `widget/RefreshAction`.
- **Quick Settings tile** (`tile/ClauderTileService`, `tasks/TileLook`): turns Clauder on and off with a tap. Lit with the
  summary line while on, "Off" while off. A long press opens Clauder (`QS_TILE_PREFERENCES` on `MainActivity`),
  and so does a tap while signed out.
- **Widgets (Glance):** `widget/TasksWidget` shows the sections Waiting on you, Working
  and Ready for review sections (`SessionsLayout`), under a bold serif header with the same summary
  line as the tile and a round refresh button. Idle, landing and resolved
  threads stay in the app (only "No sessions right now" when nothing is left). Each section is its
  label and one group of tiles (`TileGroup` in `widget/WidgetParts`: 20dp outer corners, 4dp
  between tiles, 2dp gaps), one tile per thread: its status ring, bold serif title, what Claude
  asks (or the step it is on and "Step x of y") and "project · time". `widget/CountsWidget` is a
  slim status widget (4×1, down to 2×1, `SizeMode.Responsive`): one group of tiles side by side,
  for Waiting on you (needs you, so on the accent's container), Working and Ready for review, each
  with its ring, its number in the serif face and its words when there is room. Muted sessions are left out of its numbers. `tasks/CountsBar` works out which counts fit the width and which get their words. A
  tile opens the list. The colours come from the wallpaper (`widget/WidgetColors`,
  `res/values/colors.xml`), not from the app's theme or its Dynamic color setting. A status ring is
  one white picture per colour role (`tasks/RingTone`, `widget/RingBitmap.layer`) that the launcher
  tints, so nothing has to be redrawn when the phone goes dark. A widget column shows at most ten
  children, so long lists are split (`tasks/ChildLimit`). The widget picker shows
  `res/layout/widget_tasks_preview.xml` and `widget_counts_preview.xml`. Both widgets use the
  system widget corner radius and read their data as flows inside their content, so a widget on
  screen follows every change; `widget/Widgets` redraws both after a read, a sign-out or a change
  of mutes (`ClauderApp`). Taps on them and on notifications go through `links/OpenLinkActivity` (not
  exported), which opens only https claude.ai links (`ClaudeApp.safeUrl`).
  Every "Open in Claude" (a tap on a row, its details, widget, notification) takes its link from
  `LiveUpdate.openUrl`: the thread's own `session_` page, so also for a thread that has no
  notification (idle, no steps). Only a row without a claude.ai link opens Claude Code.
- **Actions** (`tasks/RowActions`): one rule says what can be done with a thread, and every place
  follows it: the details, a screen reader's custom actions, the selection bar and the notifications.
  Every open thread, whatever its status, has Check off and Mute, in that order; a muted one has Unmute;
  a checked-off project thread has Put back. The ring in front of a row is a shortcut for Check off or
  Put back (a working thread shows its progress there instead). Widgets only open threads.
- **Mute:** a muted session
  stays in the list and in the widget, but gets no notification
  (`tasks/MuteList`). Muted keys are kept in `device_state`.
- **Notification buttons and ring:** every notification of an open thread ends with Check
  off and Mute (`NotificationPlan.buttons`), also a Live Update, a plain alert and a pull request's
  alert. Before those comes what there is to open: Answer when Claude asks something (opens the thread
  in the Claude app, like a tap), else Open PR when there is one. That is three at most, all Android
  shows. Alerts and the progress
  notifications on Android 15 and older carry the thread's status ring as their large icon
  (`RingBitmap`, in Clauder's light or dark colours); Live Updates keep their segmented bar.
- **Check off:** checking a thread off resolves it on claude.ai. From a
  notification it goes through `tasks/ResolveReceiver`. It only goes to claude.ai
  (`ClauderApp.resolveThread`, `ClaudeAiSync.resolve`): `PATCH v1/code/channels/{channel}/threads/{thread}`
  with `{"resolved":true}`, the call the Claude app's own Resolve makes. The thread is found in the
  last read (`RemoteThreads.threadFor`) and its row goes away at once. A plain session's row
  (`claudeai:session:<id>`) first asks claude.ai for that session (`v1/code/sessions/{id}`) and
  resolves the thread its `hearth_binding` names (a chan_... project id and a cmsg_... thread id). A
  session with no thread is set aside on the phone only (`RemoteSnapshot.dismissed`: session id and
  its `last_event_at`), and the resolved thread's sessions are set aside the same way, so neither
  comes back as a waiting row until claude.ai reports a newer event. Without an answer from claude.ai
  nothing is set aside: the row and the notification come back.
- **Checking off, putting back and selection** (`tasks/RowActions`, `ui/tasks/RowActionsUi`): the
  ring hides the row and shows a snackbar with Undo for 10 seconds. The resolve calls (above) go out only when the snackbar times out, one per thread, so
  Undo needs no claude.ai call. **Putting back** a checked-off thread (`ClaudeAiSync.reopen`) sends
  the same call with `{"resolved":false}`. That body is a guess after the one that resolves: it has
  not been seen from the Claude app. If claude.ai refuses it, the row stays checked off and the app
  says so. Only project threads can be put back. A long press starts a selection
  (`tasks/Selection`): checkboxes take the rings' place, a tap selects, and the top bar shows the
  count with Select all, Check off and Mute (Unmute once all of the selection is muted) for the selected rows they fit. Back or the close button ends
  it. Screen readers get the buttons as custom actions.
  **Marking read** (`claudeai/ReadMarks`): unfolding a thread's details while claude.ai
  says it is unread (`RowActions.marksReadOnOpen`) sends what the Claude app sends when a thread is
  opened, quietly (a failure is tried again on the next open): for a thread, it reads the thread
  (`channels/{ch}/threads/{t}?limit=50`) for its newest message and posts
  `channels/{ch}/mark_read` with `thread_id` and `last_read_message_id`; for a plain session, it
  reads the newest event and posts `sessions/{id}/mark_read` with `event_id`. The bodies are the
  Claude app's own request types (`MarkChannelThreadReadRequest`, `MarkSessionReadRequest`).
- **App shortcuts:** a long press on the app icon offers the whole list (Open tasks) and the three projects
  that changed last (`shortcuts/AppShortcuts`, dynamic shortcuts with ids starting `v2.`, picked by
  `shortcuts/ShortcutPlan`). They open Clauder's own list, filtered on the project, never the Claude app: each is an
  Intent to `MainActivity` with an action from `shortcuts/AppLaunch`, which `ClauderRoot` opens and
  then clears. The widget buttons use the same intents. `to.wim.clauder.action.ISSUES` went with the
  Issues tab (5 Dec 2026) and now just opens the app. The list is set at start and after a read
  whose latest projects changed (launchers limit how often it may change). Shortcuts pinned by
  versions before 22 Nov 2026 (ids without `v2.`) and a pinned New note (`v2.new_note`, gone
  with notes) are greyed out, since only the launcher can remove them.
- **Old Worker data:** earlier versions used a Worker and push messages. On start,
  `SettingsStore.forgetWorker()` deletes what they left: `worker_url`, `token`,
  `registered_fcm_token` and `sessions_cache`.
- **Stored data:** theme, Dynamic color, the two notification settings, the New issue button (`new_issue_button`) and starting with the phone (`start_with_phone`) in `backed_up_settings`;
  whether Clauder is on (`on`) and the muted sessions in `device_state` (not backed up); the encrypted claude.ai sign-in, the last read,
  the organization and the project chat marks in `claude_ai_login` (not backed up). See
  `settings/SettingsStore.kt` and `claudeai/ClaudeAiLogin.kt`.

## New issue
Notes made way for GitHub issues (4 Dec 2026, Wim's choice): things to follow up on later go in
the project's GitHub issues, which Claude can read too. The Issues tab that came with it was
removed again on 5 Dec 2026; what stays is an Issue button under the filters when a project is chosen, which can be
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
app/src/debug/             Debug build only: the list with made-up threads, for the emulator tests.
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
- **Navigation**: one top-level screen, the list (`ui/ClauderRoot.kt`), so no navigation bar.
  Settings and the claude.ai sign-in are child pages with a back arrow (saved
  flags and `BackHandler`); Back on a filtered list clears the filter first. Pages change with
  Material's shared-axis X transition, instantly when animations are off. With more screens, use
  Navigation Compose.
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
