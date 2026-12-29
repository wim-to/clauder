# Findings: Clauder (head 4dd0a00)

| id | area | title | sev | status | file:line |
|---|---|---|---|---|---|
| CL-01 | Functional / security | A sign-in that claude.ai no longer accepts is never noticed: app stays "Connected" and shows old rows forever | Medium | CONFIRMED | ui/tasks/TasksScreen.kt:132, claudeai/ClaudeAiSync.kt:100, claudeai/ClaudeAiClient.kt |
| CL-02 | Functional | Live follow service polls every 15 s for hours on a stale "Working" snapshot (offline or expired sign-in) | Medium | CONFIRMED (code path) | claudeai/LiveFollow.kt:21, claudeai/LiveSyncService.kt:50-63 |
| CL-03 | Functional / data loss | Notes upload silently overwrites a project's own `NOTES.md` | Medium | SUSPECTED | claudeai/NotesUpload.kt:44, notes/Notes.kt (NotesFile.PATH) |
| CL-04 | Functional | Background job is not persisted: no background reads or notifications after a reboot until the app process starts again | Medium | SUSPECTED | claudeai/ClaudeAiJob.kt:46-50 |
| CL-05 | Functional / data loss | Note saves are unordered coroutines; an older text can be written last (and a delete can be undone) | Medium | SUSPECTED | ui/notes/NoteScreen.kt:124,210, notes/Notes.kt:77 |
| CL-06 | Security (account separation) | Pinned project shortcuts keep the previous account's project names after sign-out | Low | SUSPECTED | shortcuts/AppShortcuts.kt:87-90, shortcuts/AppLaunch.kt:67 |
| CL-07 | Functional | Notification "Resolved" button does up to three 10-15 s network calls inside `goAsync` (ANR window about 10 s) | Low | SUSPECTED | tasks/ResolveReceiver.kt:17-28, claudeai/ClaudeAiClient.kt |
| CL-08 | Account separation | Notes of the old account are tried against the new account on every start; `device_state` (mute list, notes sync errors) survives sign-out | Low | CONFIRMED | ClauderApp.kt:119-130, claudeai/ClaudeAiLogin.kt:96-104 |
| CL-09 | Docs | PRIVACY.md differs from the code on sessions read, stored decision options, and the notes file overwrite | Low | CONFIRMED | PRIVACY.md:15-18, claudeai/ClaudeAi.kt (`sessions`), claudeai/RemoteSessions.kt:358 |
| CL-10 | Visual / functional | Sign-in WebView restarts the login page on rotation; WebView is never destroyed; its HTTP cache is not cleared | Low | SUSPECTED | ui/claudeai/ClaudeAiLoginScreen.kt:92,121-135, claudeai/ClaudeAiLogin.kt:138 |
| CL-11 | Account separation | An in-flight Resolve / Mark as read can save the old account's snapshot into a new sign-in | Low | SUSPECTED | claudeai/ClaudeAiLogin.kt:73-75, ClauderApp.kt:78-98 |
| CL-12 | Functional | One failed project call can move the saved organization to another organization | Low | SUSPECTED | claudeai/ClaudeAiSync.kt:202-212 |

Count: 0 Critical, 0 High, 5 Medium, 7 Low.

## CL-01 Sign-in expiry is invisible (Medium, CONFIRMED)
What happens: nothing in the app looks at HTTP 401/403 (grep for `401|403|Unauthorized` finds only the Cloudflare comment in Probe). A failed read returns null and "keeps the last good snapshot" (`ClaudeAiSync.read` returns null at projectList; `ClauderApp.readClaudeAi` returns). The Sessions screen shows rows whenever any are kept (`if (sessions.isNotEmpty()) null else ReadState.of(...)`, TasksScreen.kt:132); the error state appears only when the list is empty. Settings keeps saying "Connected" and offers no Sign in; the only hint is the folded Test button. Responses' `Set-Cookie` (claude.ai may rotate `sessionKey`) is not read either, so the stored key only ages.
How reached: sessionKey expires, is revoked ("sign out of all devices"), or the Keystore key is lost (`SealedText.open` returns null, `isConnected` still true).
Evidence: code above; no test covers a 401 path.
Fix: treat 401/403 on `api/organizations` or `channels` as "signed out": keep a flag in `claude_ai_login`, show a notice with "Sign in again" on Sessions and Settings, cancel the notifications and stop the live service. Read `Set-Cookie: sessionKey` if claude.ai sends one.

## CL-02 Live service never ends on a stale Working row (Medium, CONFIRMED by code)
What happens: `LiveFollow.followed` returns every row whose state is Running with no age limit (LiveFollow.kt:21). In `LiveSyncService` the loop breaks only when `sessionKey == null` or `followed` is empty (line 54). When reads fail (airplane mode, tunnel, CL-01) the snapshot never changes, so the loop runs `syncClaudeAi`, opens streams that fail (backoff), and waits 15 s (`readEvery(false)`), again and again. It stops only on Android's data-sync time limit (about 6 h a day), then `ensure()` starts it again on the next read. The "Following Claude live" notification and radio wake-ups continue meanwhile.
How reached: a session shows Working, then the phone goes offline or the sign-in dies.
Fix: stop following when the last successful read (`fetchedAtMillis`) is older than a few minutes, or after N consecutive failed reads; tests in `LiveFollowTest`-style for the cut-off.

## CL-03 NOTES.md overwrite (Medium, SUSPECTED)
What happens: upload step 2 sends `overwrite_existing: true` for the path `NOTES.md` (NotesUpload.kt:44, `NotesFile.PATH`), and `files:write` writes it to the project's files. A project that already has a file named `NOTES.md` (a common name for Claude Code projects) loses it with no warning, and the file is rewritten at every note change. PRIVACY.md says it writes a file named `NOTES.md` but not that it replaces one.
Could not check claude.ai's behaviour (production host, forbidden); this relies on the request shape in the code comments.
Fix: use a Clauder-specific name (for example `CLAUDER-NOTES.md`), or look the file up first and refuse to overwrite one Clauder did not write (first line marker). Mention it in PRIVACY.md.

## CL-04 Job lost after reboot (Medium, SUSPECTED)
What happens: `JobInfo.Builder(...).setPeriodic(...)` has no `setPersisted(true)` (the permission RECEIVE_BOOT_COMPLETED is not requested). JobScheduler drops non-persisted jobs on reboot. `ClauderApp.onCreate` re-schedules, but that runs only when something starts the process (opening the app, a widget update, the tile). A phone that is restarted and not opened gets no 15-minute reads and no notifications; the README promises background notifications.
Fix: schedule from a trusted trigger that exists without a new permission, or add RECEIVE_BOOT_COMPLETED after asking the owner (CLAUDE.md: permissions need asking). The home widget's APPWIDGET_UPDATE after boot probably masks this when a widget is placed; not verifiable here.

## CL-05 Unordered note saves (Medium, SUSPECTED)
What happens: every keystroke runs `app.scope.launch { updateNotes { Notes.save(it, note) } }` (NoteScreen.kt:124) on `Dispatchers.IO` (multi-threaded). DataStore serialises the edits but not in launch order, and `Notes.save` does not compare `updatedMillis`, so a slower earlier coroutine can overwrite a later text, with the last characters lost. The same applies to Delete (line 210) racing a pending save: the note comes back.
Fix: keep one `Mutex`/channel for note writes, or have `Notes.save` ignore a note whose `updatedMillis` is older than the stored one; add a unit test for the older-write case.

## CL-06 Pinned shortcuts survive sign-out (Low, SUSPECTED)
What happens: sign-out calls `AppShortcuts.update(this, null)`, which replaces dynamic shortcuts only. A launcher shortcut the user pinned for a project (`v2.project.<id>`) stays on the home screen with the old project name; `ShortcutPlan.retired` only disables ids that do not start with `v2.`. Tapping it opens Clauder on a project the new account does not have.
Fix: on sign-out and sign-in, `disableShortcuts` for pinned ids starting with `v2.project.` that are not in the new list.

## CL-07 ResolveReceiver can run past the receiver time limit (Low, SUSPECTED)
`ResolveReceiver` holds `goAsync()` while `resolveThread` makes up to three calls (session lookup, PATCH, maybe archive), each with a 10 s connect and 15 s read timeout. Notification button broadcasts are foreground broadcasts with about a 10 s limit. On a slow network the process can be reported as not responding. Fix: do the work in a short expedited job/service, or cap the total time with `withTimeout(8_000)` and bring the notification back.

## CL-08 Old account's notes and device state after account change (Low, CONFIRMED)
By decision (#106) notes stay. Side effects: `uploadNotes()` runs at every start and every note change and calls beginUpload for the old account's project ids with the new account's cookie (NotesSync.plan uses all notes), which fails with an HTTP error shown as "Failed" on the Notes tab each time (no text is sent because beginUpload fails first). `notes_sync` (error text up to 120 characters from claude.ai) and `muted` live in `device_state`, which `ClaudeAiLogin.clear()` does not touch. If both accounts are members of the same project, the old account's notes are written into that project's NOTES.md under the new account.
Fix: remember which organization a note's project belongs to and only upload projects the signed-in account lists; clear `notes_sync` on sign-out.

## CL-09 PRIVACY.md drift (Low, CONFIRMED)
- "30 most recent Code sessions": the call is `limit=100&statuses=active|paused|failed`.
- It says only "the question of Claude's latest decision card" is kept; `RemoteSessions` also stores every option label and its consequence text (up to 300 characters) in the snapshot (RemoteSessions.kt:208-213, 358).
- Does not say that `NOTES.md` replaces an existing file (CL-03).
Fix: align the text (the policy is also served from the Play listing).

## CL-10 Sign-in WebView details (Low, SUSPECTED)
The activity is recreated on rotation (no `configChanges`), and the `AndroidView` factory loads `LOGIN_URL` again, so a half-finished login (email entered, waiting for the code) restarts; the code comment says rotation "must not throw away a sign-in", which holds for cookies only. The WebView is never `destroy()`ed, and `forgetWebLogin` clears cookies and WebStorage but not the HTTP cache or form data. No `addJavascriptInterface`, no file access, default SSL error handling, no mixed content: sound.

## CL-11 Late write from the old account (Low, SUSPECTED)
`resolveThread` and `markRead` read the key, call claude.ai, then `saveSnapshot`, which only checks that some sign-in exists (`editWhileSignedIn`), not that it is the same one, and they do not take `claudeAiSyncing`. Sign out and sign in as another account while one of these calls is on the wire (up to about 40 s) and the old account's snapshot is saved, and `ClaudeAiSync` memory is not touched again. Very narrow. Fix: a sign-in generation id stored with the key and checked in `editWhileSignedIn`.

## CL-12 Organization can flip (Low, SUSPECTED)
`projectList` tries the saved organization; if that call fails for any reason (timeout, 5xx, 429) it reads `api/organizations` and uses the first other organization that answers, and `refresh` saves it as the new organization (ClaudeAiSync.kt:202-212, `onOrganization`). A user with a personal and a team organization can silently be moved to the other one by one bad response; the next read does not go back. Fix: only fall back when the saved organization is gone from the organization list or answers 403/404.

## Verified sound
- Sign-in storage: sessionKey sealed with AES-GCM, key in AndroidKeystore (`ClaudeAiLogin.keystoreKey`), 12-byte random IV from the cipher, DataStore file not in the backup rules; `BackupRulesTest` enforces both sections match. The cookie is only ever put in a header by `ClaudeAi.headers`, to `https://claude.ai/` + path; redirects are off, so it cannot be bounced elsewhere. The file-store call uses a separate Bearer token.
- Path building: every id is URL-encoded; the base is a constant; no user URL is ever fetched (no SSRF). Server-supplied links are only opened on tap, through `ClaudeApp.safeUrl` (https, host exactly claude.ai, no user info, no port) or `safeWebUrl` (https, no user info).
- Exported surface: only the launcher activity (navigation only), the tile and widget receivers (system-guarded). Notification and widget PendingIntents are `FLAG_IMMUTABLE` with explicit components; the open-link activity is not exported.
- WebView: JavaScript only for claude.ai's own login, no JS bridge, no file/content access, no cleartext, cookies and WebStorage removed after saving and on leaving without signing in.
- Sign-out (#106): holds the sync lock, deletes key, org, snapshot, chat watches and alert marks, clears memory state and `lastStartMillis`, cancels the job, stops the service, cancels all notifications, resets dynamic shortcuts, redraws widgets and tile. `save()` drops leftovers of an earlier account first; `editWhileSignedIn` blocks late writes after sign-out. Sign in is only offered while signed out, so there is no in-place account switch. New-note start project is limited to projects the account lists (`Notes.startProject`).
- Network hosts: only claude.ai (decision of 2026-11-22/23, `docs/decisions.md`); PRIVACY.md's permission list equals the manifest; no Firebase, analytics or crash libraries in `libs.versions.toml`/`build.gradle.kts`. No `Log.*` or `println` anywhere in main code, so no tokens in logs. Test report holds codes, counts and field names (org shown as `#n`).
- Parsing: JSON helpers use `isNull` before `optString` (no "null" strings), `snapshotFromJson` and `watchesFromJson` swallow corrupt data instead of crashing; `ProjectChat.text` strips markdown and treats card JSON as no text.
- Translations: all six locale files have the same key set; no hard-coded user text; decorative icons have null descriptions while their rows carry text; icon-only buttons (back, refresh, settings) have descriptions.
- Secrets in git history: none (only fake fixtures). Workflows use no `pull_request_target`, minimal `permissions`, secrets only in the release job.
- Time handling: `ShortTime` clamps future times, ISO instants are parsed with `Instant.parse` and failures return null; notes timestamps use the zone's rules per instant, so DST changes do not rewrite old headings.

## Could not check
Real behaviour of claude.ai (cookie lifetime, rotation, overwrite semantics of files:write, Google sign-in inside a WebView), Gradle unit tests and lint, anything needing a device (rotation, process death, Android 16 Live Update rendering, JobScheduler after reboot), and library source in `~/.gradle` (not present).

# Second audit, 2026-12-21 (head 35c0ef3)

| id | area | title | sev | evidence | file |
|---|---|---|---|---|---|
| CL-13 | Account separation | A read that ends after signing out or in shows the earlier account's threads | High | CONFIRMED (test) | claudeai/ClaudeAiSync.kt, ClauderApp.kt |
| CL-14 | Account separation | Signing in over an earlier sign-in leaves its notifications, shortcuts, widget and live connection | Medium | CONFIRMED (code path) | claudeai/ClaudeAiLogin.kt, ClauderApp.kt |
| CL-15 | Data loss | An unreadable answer with code 200 empties the thread or session list | Medium | CONFIRMED (test) | claudeai/ClaudeAiSync.kt |
| CL-16 | Sync | Resolving or reading a thread during a read is undone by that read's result | Medium | CONFIRMED (test) | claudeai/ClaudeAiSync.kt |
| CL-17 | Sync | Without a network, a plain session shows as resolved although claude.ai never heard of it | Medium | CONFIRMED (test) | claudeai/ClaudeAiSync.kt |
| CL-18 | Sync | After signing in again over an expired sign-in, nothing is read until the app is reopened | Medium | CONFIRMED (code path) | ui/ClauderRoot.kt |
| CL-19 | Stability | A damaged settings file or a failing Keystore stops the app at every start | Medium | CONFIRMED (code path) | settings/SettingsStore.kt, claudeai/ClaudeAiLogin.kt |
| CL-20 | Sync | Outputs that didn't answer once are never read again | Low | CONFIRMED (test) | claudeai/ClaudeAiExtras.kt |
| CL-21 | Sync | Setting the clock back stops reads until the old time is reached | Low | CONFIRMED (code path) | claudeai/ClaudeAiSync.kt |
| CL-22 | Sync | Two mutes at once can lose one | Low | CONFIRMED (code path) | settings/SettingsStore.kt |
| CL-23 | Sync | Live following can miss a start that comes while it stops | Low | CONFIRMED (code path) | claudeai/LiveSyncService.kt |
| CL-24 | Functional | With more than 20 active projects, the ones read are not always the newest | Low | CONFIRMED (test) | claudeai/RemoteThreads.kt |
| CL-25 | Visual | A project page opened while signed out shows a nameless project and no way to sign in | Medium | CONFIRMED (code path) | ui/projects/ProjectsScreen.kt |
| CL-26 | Accessibility | Screen readers hear "Open in Claude" on a row that opens the thread in Clauder | Low | CONFIRMED | ui/tasks/RowActionsUi.kt |
| CL-27 | Functional | A thread can be unmuted on its page but not muted | Low | CONFIRMED | ui/tasks/ThreadScreen.kt |
| CL-28 | Security | The sign-in page's cookies stay behind when Back is pressed at the moment sign-in finishes | Low | CONFIRMED (code path) | ui/claudeai/ClaudeAiLoginScreen.kt |

# Third audit, 2026-12-23 (head 61995e2)

| id | area | title | sev | evidence | file | status |
|---|---|---|---|---|---|---|
| CL-29 | Notifications | A thread that waits again after it was resolved or left the list makes no sound | Medium | CONFIRMED (test) | tasks/AlertLedger.kt, ClauderApp.kt | FIXED |
| CL-30 | Sync | Checklist, question, reply and pull request disappear once a session has 100 newer events | Medium | CONFIRMED (test) | claudeai/RemoteSessions.kt | FIXED |
| CL-31 | Sync | Live following ends after about a minute without network and does not come back by itself for up to 15 minutes | Medium | CONFIRMED (test) | claudeai/LiveFollow.kt | FIXED |
| CL-32 | Sync | With only some streams connected, changes on the others are seen after up to 3 minutes | Low | CONFIRMED (test) | claudeai/LiveStreams.kt, LiveSyncService.kt | FIXED |
| CL-33 | Stability | An unexpected error inside a read stops the app | Medium | CONFIRMED (test) | claudeai/ClaudeAiSync.kt, ClauderApp.kt | FIXED |
| CL-34 | Performance | A stream that closes right after opening causes a full read every 4 seconds | Low | SUSPECTED (test on the pause) | claudeai/LiveStreams.kt | FIXED |
| CL-35 | Notifications | The summary notification keeps counting a thread after Resolved | Medium | CONFIRMED (code path) | ClauderApp.kt, tasks/TaskNotifier.kt | FIXED |
| CL-36 | Notifications | A swiped alert never comes back after a failed Resolved, an unmute or turning alerts on | Medium | CONFIRMED (test) | tasks/Summary.kt, tasks/TaskNotifier.kt, tasks/ResolveReceiver.kt | FIXED |
| CL-37 | Widget | The widget's "x min ago" stands still while nothing changes | Low | CONFIRMED (code path) | ClauderApp.kt | FIXED |
| CL-38 | Stability | A thread listed twice by claude.ai would stop the list screen | Medium | SUSPECTED (test) | claudeai/RemoteThreads.kt | FIXED |
| CL-39 | Screens | A selection stays when switching tab on a project page | Low | CONFIRMED (code path) | ui/projects/ProjectsScreen.kt | FIXED |
| CL-40 | Screens | Going back shows "no longer there" for a moment | Low | CONFIRMED (code path) | ui/ClauderRoot.kt | FIXED |
| CL-41 | Notifications | Allowing notifications shows nothing until the next change | Low | CONFIRMED (code path) | MainActivity.kt, ui/settings/SettingsScreen.kt | FIXED |
| CL-42 | Notifications | The summary says "0/0 steps" | Low | CONFIRMED (code path) | tasks/TaskNotifier.kt | FIXED |
| CL-43 | Screens | A row that returns to the list is selected again | Low | CONFIRMED (code path) | ui/tasks/RowActionsUi.kt | FIXED |
| CL-44 | Visual | Large font: title over two lines, pull request tag and review state cut. Dutch: "Systeem" broken in two | Medium | CONFIRMED (pictures) | ui/tasks/TasksScreen.kt, ThreadRows.kt, ui/projects/ProjectsScreen.kt, ui/theme/ConnectedChoice.kt | FIXED |
| CL-45 | Security | Resolved on a notification works on a locked phone | Medium | CONFIRMED (code path) | tasks/TaskNotifier.kt | FIXED |
| CL-46 | Security | A link's title can name one site and lead to another | Medium | CONFIRMED (test) | tasks/TaskList.kt and the screens that show links | FIXED |
| CL-47 | CI | A pull request from a fork skips tests and lint when its branch is named claude/… | Medium | CONFIRMED (test) | .github/workflows/ci.yml | FIXED |
| CL-48 | CI | Actions are pinned to a tag, not a commit, also in the release job; the emulator workflow may write to the repository | Medium | CONFIRMED (zizmor) | .github/workflows/*.yml | OPEN, proposal |
| CL-49 | Security | No limit on the size of an answer or a stream line from claude.ai | Low | CONFIRMED (test) | claudeai/ClaudeAiClient.kt, BoundedText.kt | FIXED |
| CL-50 | Docs | PRIVACY.md said the Test report holds notifications; it holds tool and connector names | Low | CONFIRMED | PRIVACY.md | FIXED |
| CL-51 | Docs | PRIVACY.md did not say the sign-in page loads what claude.ai embeds | Low | CONFIRMED | PRIVACY.md | FIXED |
| CL-52 | Sync | No reads or notifications after the phone restarts or the app updates, until Clauder is opened (CL-04 again) | Medium | CONFIRMED (code path) | claudeai/ClaudeAiJob.kt | FIXED as an option (setting "Start with the phone", off by default; owner's choice 2026-12-23) |
| CL-53 | Screens | "Waiting" is counted in three ways (badge, tile, widgets, Projects tab), muted threads in some and not in others | Medium | CONFIRMED (code path) | tasks/Summary.kt, widget/, tile/ | FIXED (follow-up pull request) |
| CL-54 | Performance | The 15-minute job reads every project again each time (the 10-minute rule is shorter than the job's period) | Low | CONFIRMED (code path) | claudeai/ClaudeAiSync.kt | OPEN |
| CL-55 | Performance | A refused stream is replaced by a read every 15 seconds without a growing pause | Low | CONFIRMED (code path) | claudeai/LiveSyncService.kt | OPEN |
| CL-56 | Sync | A pull request outside claude.ai's list may keep an old state | Low | SUSPECTED | claudeai/PullRequests.kt | OPEN |
| CL-57 | Sync | With several organizations, the one followed can differ from the one last used | Low | SUSPECTED | claudeai/ClaudeAiSync.kt | OPEN |
| CL-58 | Sync | Times with an offset instead of Z may not be read on Android 12 and 13 | Low | SUSPECTED | claudeai/*.kt (Instant.parse) | OPEN |
| CL-59 | Widget | Widgets and tile have no "sign in again" state; a failed refresh is silent when rows exist; the tile's refresh does nothing | Low | CONFIRMED (code path) | widget/, tile/ | OPEN |
| CL-60 | Supply chain | Gradle does not verify dependency checksums | Low | CONFIRMED | gradle/ | OPEN |
| CL-61 | Screens | Turning the phone reloads the sign-in page and loses the Test report | Low | CONFIRMED (code path) | ui/claudeai/ClaudeAiLoginScreen.kt | FIXED (2026-12-29) |
| CL-62 | Accessibility | A stop with an error is shown by colour only | Low | CONFIRMED (code path) | ui/tasks/ThreadRows.kt | OPEN |
| CL-63 | Architecture | Unused code with its tests (SegmentBar, parts of SessionBoard, LiveFollow.shouldFollow) | Low | CONFIRMED | ui/, tasks/, claudeai/ | FIXED (follow-up pull request; `LiveFollow.shouldFollow` stays, its tests check what is followed) |
| CL-64 | Architecture | CallResult and ClaudeAiCalls live in Probe.kt; rows are sorted on the main thread; the snapshot is rewritten on every read | Low | CONFIRMED | claudeai/Probe.kt, RemoteThreads.kt | OPEN |
| CL-65 | Functional | Resolving several threads stops halfway when the screen is closed | Low | CONFIRMED (code path) | ui/tasks/RowActionsUi.kt | FIXED (2026-12-29) |
| CL-66 | Docs | Three code comments call a choice "for all Android apps", against CLAUDE.md's "Decisions stay in this repository" | Low | CONFIRMED | ui/theme/RefreshBox.kt:14, Theme.kt:36, ConnectedChoice.kt:34 | OPEN |
| CL-67 | Functional | Underscores in names are removed with the markdown | Low | CONFIRMED (code path) | claudeai/ProjectChat.kt | OPEN |
| CL-68 | Visual | Projects list: the counts line is cut; idle rows start 8dp further left; "open in Claude" is a plain icon beside a round button; wide tablets leave title and tabs unanchored | Low | CONFIRMED (pictures) | ui/projects/ProjectsScreen.kt, ui/tasks/ThreadRows.kt | OPEN |

Count: 0 Critical, 0 High, 14 Medium (12 fixed, 2 proposals), 26 Low (12 fixed, 14 open).

Found by the review of the fixes themselves and fixed in the same change: an emptied to-do list stayed on the row; an older decision card's options could stand under a newer question; a session with events too large to read was downloaded again on every read; a long stream line closed the stream; an address Java can't take apart showed no site; turning the waiting alerts off brought swiped alerts back.

Not drawn: the two widgets, dialogs and sheets, and anything under the system bars (the renderer has none). Not checked on a phone: lock screen, restart, rotation, Android's Live Updates.

## Fourth audit, 2026-12-29, round 1 (head c8fd546)

| ID | Area | Title | Severity | Evidence | Where | Status |
| --- | --- | --- | --- | --- | --- | --- |
| CL-69 | Notifications | A second question or error within 2 minutes of work gave no notification | High | CONFIRMED (test) | tasks/AlertLedger.kt, ClauderApp.kt | FIXED |
| CL-70 | Screens | A new urgent thread lands above the visible part of the list | High | CONFIRMED (picture) | ui/tasks/ThreadRows.kt | FIXED |
| CL-71 | Notifications | Notifications do not return after a restart or an update | Medium | CONFIRMED (code path) | ClauderApp.kt | FIXED |
| CL-72 | Notifications | The first read after signing in shows nothing for waiting threads without steps | Medium | CONFIRMED (code path) | ClauderApp.kt | FIXED |
| CL-73 | Notifications | Nothing outside the app says that claude.ai ended the sign-in | Medium | CONFIRMED (code path) | ClauderApp.kt, tasks/TaskNotifier.kt | FIXED |
| CL-74 | Sync | Landing ignored failed checks, and was not followed for plain sessions | Medium | CONFIRMED (test) | tasks/TaskList.kt, claudeai/ClaudeAiExtras.kt | FIXED |
| CL-75 | Sync | One failed session made a thread Failed while another worked or asked | Medium | CONFIRMED (test) | claudeai/RemoteThreads.kt | FIXED |
| CL-76 | Sync | Check off could archive the own chat of a project that isn't listed | Medium | CONFIRMED (test) | claudeai/ClaudeAiSync.kt | FIXED |
| CL-77 | Sync | A thread could keep an old status for 10 minutes when only its session changed | Medium | CONFIRMED (test) | claudeai/ClaudeAiSync.kt | FIXED |
| CL-78 | Screens | A failed refresh was silent when rows were shown (part of CL-59) | Medium | CONFIRMED (picture) | ui/tasks/TaskListScreen.kt | FIXED |
| CL-79 | Screens | Content ran under a camera cutout or side bar in landscape; empty states and the sign-in page ignored the navigation bar and keyboard | Medium | CONFIRMED (code path) | ui/theme/Sheet.kt, ui/claudeai/ClaudeAiLoginScreen.kt | FIXED |
| CL-80 | Notifications | Pull request alerts stayed after resolving elsewhere, or after the checks passed | Low | CONFIRMED (test) | ClauderApp.kt | FIXED |
| CL-81 | Sync | Put back kept an old error, and did not update widgets | Low | CONFIRMED (test) | claudeai/RemoteThreads.kt | FIXED |
| CL-82 | Sync | An answer without its list emptied what was shown; "Closed" was shown before the merge was known | Low | CONFIRMED (test) | claudeai/Probe.kt, ClaudeAiExtras.kt | FIXED |
| CL-83 | Functional | A full or broken storage could stop the app at sign-in or check off | Low | CONFIRMED (code path) | ClauderApp.kt | FIXED |
| CL-84 | Widget | The counts widget ignored the text size | Low | CONFIRMED (test) | tasks/CountsBar.kt | FIXED |
| CL-85 | Accessibility | Undo text at 4.30:1 in the dark theme; times and buttons read out unclearly; theme choices read as checkboxes | Low | CONFIRMED (measured) | ui/theme/, ui/tasks/ | FIXED |
| CL-86 | Docs | PRIVACY.md did not name Put back; words differed between screens in nl, de and fr | Low | CONFIRMED (read) | PRIVACY.md, res/values-* | FIXED |
| CL-87 | Network | No growing pause after "too many requests" | Low | CONFIRMED (code path) | claudeai/ClaudeAiSync.kt | OPEN (see CL-55) |

Count: 0 Critical, 2 High, 9 Medium, 8 Low; 18 fixed, 1 open.

## Fourth audit, 2026-12-29, round 2 (head 37f4746, new reviewers)

| ID | Area | Title | Severity | Evidence | Where | Status |
| --- | --- | --- | --- | --- | --- | --- |
| CL-88 | Notifications | "CI failed" stayed after a fix, as the checks run before they pass (CL-80 was half fixed) | Medium | CONFIRMED (test) | claudeai/PullRequests.kt | FIXED |
| CL-89 | Notifications | After a restart with an ended sign-in, "Working" came back and the sign-in notice did not | Medium | CONFIRMED (code path) | ClauderApp.kt | FIXED |
| CL-90 | Functional | Full storage could stop the app at start, and lost that read's alerts | Medium | CONFIRMED (code path) | settings/SettingsStore.kt, claudeai/ClaudeAiLogin.kt | FIXED |
| CL-91 | Sync | A waiting thread of a project that left the list came back as a loose session and alerted again | Medium | CONFIRMED (test) | claudeai/ClaudeAiSync.kt | FIXED |
| CL-92 | Notifications | A new result of a plain session could go without a notification | Medium | CONFIRMED (test) | tasks/AlertLedger.kt | FIXED |
| CL-93 | Notifications | A swiped notification of a thread with steps came back at any change | Medium | CONFIRMED (test) | tasks/Summary.kt | FIXED |
| CL-94 | Screens | Tapping the checkbox did nothing while selecting | Medium | CONFIRMED (picture) | ui/tasks/ThreadRows.kt | FIXED |
| CL-95 | Screens | A new urgent row stayed above the screen after folding details | Low | CONFIRMED (picture) | ui/tasks/ThreadRows.kt | FIXED |
| CL-96 | Sync | Check off of a plain session claimed success with an ended sign-in | Low | CONFIRMED (test) | claudeai/ClaudeAiSync.kt | FIXED |
| CL-97 | Notifications | The pull request alert of an idle thread stayed after it was resolved in the Claude app | Low | CONFIRMED (code path) | ClauderApp.kt | FIXED |
| CL-98 | Notifications | Notifications turned on again while Clauder was closed were not put back; "Following Claude live" lost its count | Low | CONFIRMED (code path) | ClauderApp.kt, claudeai/LiveSyncService.kt | FIXED |
| CL-99 | Screens | Third placeholder squeezed in landscape; a refusal in Settings opened Android's settings at once; a sign-in that could not be stored said nothing | Low | CONFIRMED (picture, code path) | ui/ | FIXED |
| CL-100 | Texts | German "Zurücksetzen" reads as reset; Spanish and Italian "Muted" had the wrong gender; the widget said there were no threads while idle ones existed | Low | CONFIRMED (read) | res/values-*, widget/TasksWidget.kt | FIXED |
| CL-101 | Screens | The sign-in page has no Retry of its own when offline | Low | CONFIRMED (code path) | ui/claudeai/ClaudeAiLoginScreen.kt | OPEN |
| CL-102 | Screens | With large text nothing shows that the project filters scroll, when their names fill the width exactly | Low | CONFIRMED (picture) | ui/tasks/TaskListScreen.kt | OPEN |
| CL-103 | Lifecycle | Signing out in the moment the live service starts could stop the app | Low | SUSPECTED | claudeai/LiveSyncService.kt | OPEN |

Count: 0 Critical, 0 High, 7 Medium, 9 Low; 13 fixed, 3 open. CL-61: the page returns to where it was after rotation; text typed on it may be gone (not tried on a phone).

## Fourth audit, 2026-12-29, round 3 (head ac4ec16, new reviewers)

| ID | Area | Title | Severity | Evidence | Where | Status |
| --- | --- | --- | --- | --- | --- | --- |
| CL-104 | Notifications | A quick follow-up result of a thread without steps gave no notification, and the earlier one was gone | High | CONFIRMED (test) | tasks/AlertLedger.kt, ClauderApp.kt | FIXED |
| CL-105 | Notifications | After a long turn that ended idle, the next question was silent | Medium | CONFIRMED (test) | tasks/AlertLedger.kt | FIXED |
| CL-106 | Notifications | "Merged" was removed as it was posted when the checks had failed before (made likelier by CL-88) | Medium | CONFIRMED (code path) | ClauderApp.kt | FIXED |
| CL-107 | Sync | Refresh could show a thread status of up to 10 minutes old | Medium | CONFIRMED (test) | claudeai/ClaudeAiSync.kt | FIXED |
| CL-108 | Screens | After checking off from open details, new urgent rows landed above the screen again (CL-70) | Medium | CONFIRMED (picture) | ui/tasks/TaskListScreen.kt | FIXED |
| CL-109 | Functional | Check off or Put back was half done when the screen closed during it (with CL-65) | Low | CONFIRMED (code path) | ui/tasks/RowActionsUi.kt | FIXED |
| CL-110 | Notifications | "Working" stayed away after a sign-in that turned out to be valid | Low | CONFIRMED (code path) | ClauderApp.kt | FIXED |
| CL-111 | Functional | With full storage, signing out failed without a word; the sign-in page blamed storage for key store errors | Low | CONFIRMED (code path) | ui/settings/ClaudeAiSection.kt, ui/claudeai/ | FIXED |
| CL-112 | Screens | A failed refresh said nothing when there were no threads; Back did nothing once after a chosen project went away | Low | CONFIRMED (code path) | ui/tasks/TaskListScreen.kt | FIXED |
| CL-113 | Screens | Rotating or opening Settings while Undo shows completes the check-off | Low | CONFIRMED (code path) | ui/tasks/RowActionsUi.kt | OPEN, on purpose |
| CL-114 | Notifications | Notifications turned off and on in Android while Clauder is closed are not put back (rest of CL-98) | Low | CONFIRMED (code path) | ClauderApp.kt | OPEN |

Count: 0 Critical, 1 High, 4 Medium, 6 Low; 9 fixed, 2 open.

## Fourth audit, 2026-12-29, round 4 (head dd0b680, new reviewers)

| ID | Area | Title | Severity | Evidence | Where | Status |
| --- | --- | --- | --- | --- | --- | --- |
| CL-115 | Notifications | A second question of a plain session, or a second permission prompt, gave no notification when Claude worked between two reads | High | CONFIRMED (test) | tasks/AlertLedger.kt | FIXED |
| CL-116 | Notifications | A question after a quick result was silent | Medium | CONFIRMED (test) | tasks/AlertLedger.kt | FIXED |
| CL-117 | Sync | After signing in again, threads of archived or quiet projects showed as loose sessions (rest of CL-91) | Medium | CONFIRMED (test) | claudeai/ClaudeAiSync.kt | FIXED |
| CL-118 | Screens | Opening the app offline showed the last list as if it were current | Medium | CONFIRMED (code path) | ui/ClauderRoot.kt, ui/tasks/TaskListScreen.kt | FIXED |
| CL-119 | Screens | After checking off from open details with "Checked off" unfolded, new urgent rows landed above the screen (rest of CL-108) | Medium | CONFIRMED (code path) | ui/tasks/TaskListScreen.kt | FIXED |
| CL-120 | Sync | With several organizations, one without projects could be chosen (part of CL-57) | Medium | CONFIRMED (test) | claudeai/ClaudeAiSync.kt | FIXED |
| CL-121 | Notifications | After a week, a swiped notification kept coming back | Low | CONFIRMED (test) | tasks/AlertLedger.kt | FIXED |
| CL-122 | Sync | A failed look-up still marked a thread as read; a new thread could alert twice when its list failed | Low | CONFIRMED (test) | claudeai/ClaudeAiSync.kt | FIXED |
| CL-123 | Widget | The widget's refresh could outlast the time Android gives it | Low | SUSPECTED | widget/RefreshAction.kt | FIXED |
| CL-124 | Screens | Details opened by themselves when the list was empty in between; ages could be a minute old after coming back; "All checked off" for a project that never had a thread | Low | CONFIRMED (code path) | ui/tasks/ | FIXED |
| CL-125 | Docs | PRIVACY.md did not name the stored code of what a notification said | Low | CONFIRMED (read) | PRIVACY.md | FIXED |
| CL-126 | Screens | The Test report is lost on rotation (part of CL-61); copying it says nothing on Android 12 | Low | CONFIRMED (code path) | ui/settings/ | OPEN |
| CL-127 | Notifications | A project chat reply already read elsewhere still gives a quiet notification | Low | SUSPECTED | claudeai/ProjectChat.kt | OPEN |

Count: 0 Critical, 1 High, 5 Medium, 7 Low; 11 fixed, 2 open.

## Fourth audit, 2026-12-29, round 5 (head d5678be, new reviewers)

| ID | Area | Title | Severity | Evidence | Where | Status |
| --- | --- | --- | --- | --- | --- | --- |
| CL-128 | Notifications | A second permission question or message of a project thread gave no notification or sound when Claude worked between two reads (CL-115 only covered plain sessions) | High | CONFIRMED (test) | claudeai/RemoteThreads.kt, claudeai/RemoteSessions.kt, tasks/AlertLedger.kt | FIXED |
| CL-129 | Sync | Clauder could stay on an organization without projects (rest of CL-120) | Medium | CONFIRMED (test) | claudeai/ClaudeAiSync.kt | FIXED |
| CL-130 | Notifications | With many threads Android can drop a question's notification | Medium | SUSPECTED | tasks/TaskNotifier.kt, ClauderApp.kt | FIXED (room kept, urgent first) |
| CL-131 | Notifications | A late event of the same question could sound or come back (from CL-115) | Low | SUSPECTED | tasks/AlertLedger.kt | FIXED |
| CL-132 | Sync | The new look-ups went on while claude.ai was busy | Low | CONFIRMED (test) | claudeai/ClaudeAiSync.kt | FIXED |
| CL-133 | Notifications | A thread checked off at the end of a read could keep a notification; "CI failed" stayed after archiving in the Claude app | Low | CONFIRMED (code path) | ClauderApp.kt | FIXED |
| CL-134 | Screens | "Couldn't reach claude.ai" could flash while the app loaded after Android had stopped it; "No threads right now" had two looks; mixed genders in Spanish and Italian | Low | CONFIRMED (code path, picture) | ui/, res/values-es, res/values-it | FIXED |
| CL-135 | Docs | PRIVACY.md did not name the look-up of a session's project while reading | Low | CONFIRMED (read) | PRIVACY.md | FIXED |
| CL-136 | Notifications | Swiped notifications come back once, silently, after a restart or an update | Low | CONFIRMED (code path) | ClauderApp.kt | OPEN |
| CL-137 | Screens | The sign-in page doesn't handle Android stopping the web page's own process | Low | SUSPECTED | ui/claudeai/ClaudeAiLoginScreen.kt | FIXED (round 7) |

Count: 0 Critical, 1 High, 2 Medium, 7 Low; 8 fixed, 2 open (CL-137 fixed in round 7).

## Fourth audit, 2026-12-29, round 6 (head 4c5734f, new reviewers)

| ID | Area | Title | Severity | Evidence | Where | Status |
| --- | --- | --- | --- | --- | --- | --- |
| CL-138 | Notifications | A thread waiting for an answer sounded again after a short wake (from CL-128) | Medium | CONFIRMED (test) | claudeai/RemoteThreads.kt, claudeai/RemoteSessions.kt | FIXED |
| CL-139 | Notifications | A second permission question within 2 minutes never sounded; a second card with the same words could go unannounced | Medium | CONFIRMED (test) | tasks/AlertLedger.kt, claudeai/RemoteThreads.kt | FIXED |
| CL-140 | Sync | A stored organization without projects was never left (rest of CL-129) | Medium | CONFIRMED (test) | claudeai/ClaudeAiSync.kt | FIXED |
| CL-141 | Account | An address blocked by Cloudflare could count as an ended sign-in | Medium | CONFIRMED (test); the trigger is SUSPECTED | claudeai/SignInCheck.kt, claudeai/Probe.kt | FIXED |
| CL-142 | Screens | "Couldn't reach claude.ai" could queue up, show after a refresh that worked and delay Undo | Medium | CONFIRMED (code path) | ui/tasks/TaskListScreen.kt | FIXED |
| CL-143 | Notifications | The same question could sound twice when its events weren't read the first time | Low | CONFIRMED (test) | claudeai/RemoteThreads.kt | FIXED |
| CL-144 | Sync | One refused look-up stopped the others; a new thread could still alert twice when claude.ai was busy; actions could go to another organization than the one shown | Low | CONFIRMED (test) | claudeai/ClaudeAiSync.kt | FIXED |
| CL-145 | Notifications | A result without room for a notification counted as shown; "Merged" went when its session was archived | Low | CONFIRMED (code path) | ClauderApp.kt, tasks/TaskNotifier.kt | FIXED |
| CL-146 | Screens | Dialog buttons at 4.22:1 in the light theme; rows jumped after checking off an open one | Low | CONFIRMED (measured, code path) | ui/settings/ClaudeAiSection.kt, ui/tasks/ThreadRows.kt | FIXED |
| CL-147 | Texts | The status widget used the singular for several waiting threads (nl, de, fr, es, it); PRIVACY.md did not name the read before marking as read | Low | CONFIRMED (read) | widget/CountsWidget.kt, PRIVACY.md | FIXED |

Count: 0 Critical, 0 High, 5 Medium, 5 Low; all fixed.

## Fourth audit, 2026-12-29, round 7 (head cd6c55c, new reviewers)

| ID | Area | Title | Severity | Evidence | Where | Status |
| --- | --- | --- | --- | --- | --- | --- |
| CL-148 | Notifications | The second of two permission questions asked together could go unannounced; one call ending by itself could sound (rest of CL-139) | Medium | CONFIRMED (test); that claude.ai asks them this way is SUSPECTED | claudeai/RemoteSessions.kt | FIXED |
| CL-149 | Notifications | In a thread with an ended or old session as well, a second question could stay silent (from CL-143) | Medium | CONFIRMED (test) | claudeai/RemoteThreads.kt | FIXED |
| CL-150 | Notifications | An earlier question could sound again once a permission prompt after it was answered (rest of CL-138) | Medium | CONFIRMED (test) | tasks/AlertLedger.kt | FIXED |
| CL-151 | Notifications | A permission prompt stayed hidden behind an open decision card | Low | CONFIRMED (code path) | claudeai/RemoteThreads.kt | FIXED (it sounds; the text stays the card's) |
| CL-152 | Notifications | A swiped question could come back silently when its events weren't read once; an update could sound once per waiting thread | Low | CONFIRMED (code path) | tasks/AlertLedger.kt | FIXED (except when they weren't read the first time) |
| CL-153 | Notifications | After a restart many notifications came back newest first, not questions first; a result without room only gets another try when its row changes | Low | CONFIRMED (code path) | tasks/TaskNotifier.kt, ClauderApp.kt | FIXED the order; the retry is OPEN |
| CL-154 | Sync | With more than 8 busy sessions a waiting one could stay unread | Low | CONFIRMED (test) | claudeai/ClaudeAiSync.kt | FIXED |
| CL-155 | Screens | "Couldn't reach claude.ai" could still delay an Undo (rest of CL-142); a long project name could push its count and the next chip out of sight | Low | CONFIRMED (code path) | ui/tasks/ | FIXED |
| CL-156 | Docs | PRIVACY.md named the organization list only under "Test" | Low | CONFIRMED (read) | PRIVACY.md | FIXED |

Count: 0 Critical, 0 High, 3 Medium, 6 Low; 8 fixed, 1 partly open. The second round in a row without Critical or High: the audit ends here.
