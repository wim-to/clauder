# Decision log

Newest first. Add an entry for every notable choice: what was decided, why, and what was rejected.

## 2027-01-02: Opening the app shows the refresh sign

Wim missed it in 0.18.2: without it nothing tells that the list is being refreshed. The same sign as after a pull now shows
until the answer is there. This replaces "No refresh sign for it" below and the choice of 2026-12-28 that it only shows after a
pull; the second spinner it then doubled, in the header's button, is gone since 0.17.0. A refresh from the widget still shows none in the app.

## 2027-01-02: The app always refreshes when it opens

Wim's choice. Opening the app or coming back to it skipped the read when one had run less than a minute before,
and kept thread lists that looked unchanged for up to 10 minutes. Now it reads everything, as pulling the list down does.
- **No refresh sign for it:** the rows stay and change when the answer is there, as decided on 2026-12-28.
- **Still no read while claude.ai doesn't accept the sign-in;** only a pull tries that.
- **Background reads keep their limits,** for the battery.

## 2026-12-30: The explanation of the switch moves to Settings

Wim didn't like the block of text above the list while Clauder is off. It is gone; the switch in the title bar speaks
for itself. Settings has a new section "Background service" with the same switch and the explanation under it.
"Allow Clauder to run in the background" and "Start with the phone" moved there from claude.ai, with the note on how
often Clauder checks: they are all about what it does while it isn't open.

## 2026-12-30: A switch to turn Clauder off, in the title bar and the Quick Settings tile

Wim wants it to save battery and to not be disturbed. This replaces the choice of 2026-12-28 against a
start/stop button.
- **Off means at rest:** no live connection, no background reads, no notifications. Opening the app or
  pulling the list down still reads claude.ai once, so the list is right when someone looks at it.
- **The tile switches instead of opening the app.** A long press opens Clauder; while signed out a tap still does.
- **Turning it on makes no sound.** Claude.ai is read at once and what waits shows quietly, as after signing in.
- **The widgets say "Clauder is off"** instead of numbers nobody keeps up to date.
- **A line above the list says what off means,** without the "Turn on" button first proposed: the switch is right above it.
- **It stays on this phone** (`device_state`), so a new phone never starts silently off.

## 2026-12-29: No refresh button in the app

Wim asked to remove it. The list is read when the app opens or comes back, and
pulling it down still reads it at once.
- **A pull on an empty list shows the refresh sign too.** Only the button showed that read before.
- **The widget keeps its button:** a widget can't be pulled down.

## 2026-12-29: Audit round 7: the second round without anything serious ends the audit

- **Only a higher number is a new question.** When a permission prompt is answered and the earlier question still stands,
  that question no longer sounds again. Of several tool calls made together the first open one counts, so the next one
  that needs a permission does sound.
- **A thread's sessions are added up,** and one that ended no longer blocks that.
- **The sign-in page starts again** when Android stops its process, instead of taking the app down; after three times it closes.
- **Left as it is:** small findings listed as OPEN in `docs/audit/findings.md`.

## 2026-12-29: Audit round 6: nothing serious, sharper rules

New reviewers found nothing serious. The choices in the fixes:
- **Only what asks counts as a new question:** a decision card, a tool call that waits for a permission, or a message
  Claude posted. Round 5 counted any act of Claude, so a waiting thread would sound after every short wake.
- **Another question sounds from half a minute after the last sound,** instead of 2 minutes. A decision card always does.
- **An address that Cloudflare blocks no longer ends the sign-in,** in whatever form it answers. Only claude.ai's own
  refusal does.
- **"Merged" stays when its session is archived;** "CI failed" goes.

## 2026-12-29: Audit round 5: what Claude did last, not when

The fix of round 4 missed project threads: a second permission question there still gave no notification.
- **The number of Claude's latest event replaces the time of the session's last event.** It works for project threads
  too, and your own answer or a late event of the same question no longer counts as a new one.
- **Room is kept for questions.** Android drops notifications above 25 per app without a word. From 18 on, results to
  review are only in the list, the widgets and the summary.
- **An organization without projects is not remembered,** and one that doesn't answer is a failed read. Clauder could
  otherwise stay on an empty one until you signed in again.
- **Left as it is:** after a restart or update of the phone, notifications you had swiped away come back once, silently.

## 2026-12-29: Audit round 4: a question between two reads

One serious problem: with the phone reading claude.ai every 15 minutes, a loose Code session could be answered, go on
and ask something else between two reads. Clauder saw the same "Needs input" twice and gave no notification.
- **The time of the session's last event now counts** (replaced in round 5) for questions without a text to compare. A later one shows
  again, and sounds when it is at least 2 minutes later. Rejected: always a sound, as late events of the same
  question would then sound too.
- **A session that fits no thread is asked once which project it belongs to,** so threads of archived or quiet
  projects don't show as loose sessions after signing in again. This costs one small extra read per session.
- **Opening the app without a connection says so,** instead of only showing the last list.
- **Left as they are:** the Test report is gone after turning the phone (run it again), and Android 12 shows nothing
  after copying it.

## 2026-12-29: Audit round 3: compared with what was shown, not with the last read

One serious problem: after a quick follow-up, a thread without steps could be Ready for review without a
notification, while the list and widgets counted it. Clauder compared with the previous read, and the reply was
already in there while the turn still ended.
- **Clauder now remembers what each thread's notification last told** and shows it again when that changed, or
  when Clauder took it away itself for a short turn. This replaces the separate rules of rounds 1 and 2.
- **A long turn that ends idle counts as a real turn:** the next question sounds.
- **Refresh reads everything.** It used to keep thread lists that looked unchanged for up to 10 minutes.
- **Rotating while Undo shows still completes the check-off.** Keeping Undo over a rotation was left out: it would
  need the pending check-offs outside the screen, for a few seconds of use.

## 2026-12-29: Audit round 2: what you swipe away stays away

New reviewers found nothing serious. The choices in the fixes:
- **A swiped notification stays away,** also one with steps. It used to return at any change, such as reading the
  thread. A new status, question or result brings it back.
- **"CI failed" goes as soon as a fix runs,** not only once it passed: by then the alert is out of date.
- **A thread whose project was archived or went quiet for a week is gone,** instead of returning as a loose
  session with a new alert.
- **A phone with full storage** no longer stops the app: Clauder goes on with what it has in memory.

## 2026-12-29: A question never stays without a notification (fourth audit, round 1)

Fresh reviewers looked at the whole app after the changes below. Two serious problems, both fixed:
- **A second question within minutes gave no notification.** The rule "one sound per hand-over" (2026-12-03)
  kept it silent, and a silent one wasn't posted again once the first had gone. Now a new question or error
  always shows, and another decision card sounds again: it is a new hand-over. The rule against needless
  sounds stays for everything else.
- **A thread that started to wait could land just above the screen.** The list held on to the row it showed first.
  At the top, it now stays at the top.

Choices that came with the smaller fixes:
- **Notifications come back after a restart or an update,** without a sound. Android removes them.
- **When claude.ai ends the sign-in, one quiet notification says so.** Until then you had to open the app to
  find out that nothing could alert any more. It has a channel of its own, "Sign in".
- **A failed refresh says so** at the bottom of the screen; the rows stay.
- **A project's own chat is never archived** by Check off, and neither is a session claude.ai says nothing
  about. It is only set aside on the phone.
- **Failed checks end Landing:** GitHub then doesn't merge by itself.

## 2026-12-29: Material 3 Expressive check: a bigger refresh animation, and unfolding moves

Wim asked whether the app uses Material 3 Expressive's elements well, with the refresh animation as an
example of one that was too small in some apps. Every screen was drawn in light, dark, Dutch with large text
and on a tablet.
- **Refresh is the morphing shape,** 40dp in the refresh button instead of a thin 20dp circle. It is
  the same shape as when you pull the list down.
- **Details unfold and arrows turn** with the theme's springs; they used to jump. Rows below follow the edge
  of what unfolds.
- **Large text:** "1 geselecteerd" shrinks to one line instead of breaking in the word, a label of two lines
  keeps its room above the row's edge, and the markers of steps sit beside their first line.
- **"Steps 2/5 steps" is "2/5 steps".**
- Not used: the wavy progress ring. At 28dp its waves blur, and the segmented ring already is this app's own sign.
- No shadows were added: the app sets things apart by tone, as Material 3 does by default.

## 2026-12-29: The groups follow the Claude app again; no "Check off all"; "Open"

Wim asked whether the categories and notifications still mean what Claude means by them. Checked against
[Claude's own documentation](https://code.claude.com/docs/en/claude-projects) and a project's Overview.
- **A thread that failed is Waiting on you.** Claude files it there and sends a notification for it.
  Clauder kept it apart, last in the open threads, and out of the widgets, the tile and the notifications.
  It now has a channel of its own, "Failed", with a sound: Claude can't go on without you. Its
  notification has an Open button, as there is no question to answer.
- **Landing is new:** a pull request that merges by itself. It gets a quiet part under what Claude works on,
  isn't counted and notifies nobody. The names of the fields it needs are GitHub's; whether claude.ai
  sends them is only known once such a pull request shows up in the Test report.
- **"Check off all" on Idle is gone** (Wim's choice). A long press and Select all still do it.
- **"Open in Claude" is "Open" and "Answer in Claude" is "Answer"** (Wim's choice for the first; the
  second follows, and is the word on the notification).
- Kept, though Claude's Overview differs: waiting comes before Ready for review, and "Checked off" instead
  of "Resolved" (both Wim's choices of 2026-12-28).

## 2026-12-28: The title is the app's name; a number shows once

Wim didn't like the title counting what is open ("7 open"), as the filters already do, and asked for a
review of the whole app with the visual UX and Material 3 skills.
- **The title is "Clauder" on one line,** instead of a large title that shrinks. Without a count a large
  title is only empty space: a phone now shows about one thread more, and starting a selection no
  longer makes the list jump. The filters write the count as the parts do ("All · 7", like "Idle · 2").
- **The Sessions widget lost its line of counts** for the same reason: each section has its count.
- **A working thread without known steps shows a turning ring.** It was a whole ring, the same as the
  one that checks a thread off, but it did nothing.
- **"Project" and "Issue" became "Open project" and "New issue",** at their own width instead of across
  the screen: they are not what the page is about.
- **Labels on coloured rows have an outline;** an orange project almost vanished on a waiting row.
- **Text and labels on a row run on under the arrow,** and the list uses the 16dp margin of the title,
  filters and Settings (it had 12dp). The loading placeholders have the shape of the list.
- **The large refresh sign only shows after a pull.** A read that starts by itself showed it over the
  first row on top of the spinner in the button.
- Kept: the dark chosen filter, the order of the parts and the strong colour of waiting rows.

## 2026-12-28: Three notification settings gone, 10 seconds with the screen off

- **"One notification for all sessions", "Alert when Claude waits" and the "Quick Settings tile" row are
  gone** (Wim's choice). Every session has its own notification, and a waiting one always alerts: the
  channel per status in Android's settings already turns that off or changes its sound. A phone that
  had the alerts off gets them again. The tile itself stays; Android adds it from Quick Settings.
- **The "All sessions" channel is gone too.** Next to the one notification it only held the shade's
  bundles of idle and finished sessions, which no longer get a notification.
- **With the screen off reads come at most every 10 seconds,** not 30 (below): Wim wants alerts sooner.
  It costs more battery than 30 and less than the 4 seconds before; not measured.
- **The help text in Settings no longer says "every 15 seconds".** That is only the fallback without a
  live connection; normally a change starts a read at once.
- **"All checked off" no longer shows above threads that still run.** It read as if all was done. It
  stays only for a list with nothing open and nothing running, which would be blank otherwise.
- Rejected: a start/stop button for the live following. It already starts and stops by itself.

## 2026-12-28: Fewer reads while the screen is off

Wim asked for a check on battery drain. Read from the code, not measured on a phone.
- **The live following was the one real cost.** A working thread sends events all the time, and each one
  could start a full read (several calls) after 4 seconds, for as long as Claude worked, also with the
  phone in a pocket. With the screen off reads now come at most every 30 seconds, and every minute
  instead of every 15 seconds when a live stream is missing. The price: a question right after another
  change can alert up to about 30 seconds later, or longer when Android puts the phone to sleep.
- **The glow on working rows** kept asking for new frames while no such row was in view. It stops then.
- **Left as they are:** the 15-minute read, the minute reads while a project chat waits for a reply (30
  minutes at most), and following a waiting thread for 2 hours: they already end by themselves.
  Rejected: no live following with the screen off, as that is when an alert matters.

## 2026-12-28: No PRs or Library view, the same actions everywhere, sound only for a question

Wim, after trying the toolbar (below): the GitHub and Claude apps already show these.
- **The floating toolbar, the PRs view and everything Clauder did with delivered pages and files are
  gone,** also the page buttons in the details and on notifications. A thread keeps its pull request as
  a label on its row, now also when it is unfolded or checked off. Clauder still reads a thread's
  outputs, as that is how it finds the pull request, but keeps nothing else of them.
- **One rule for actions.** Mute was missing on idle and failed threads and in a selection, Check off
  was missing on the notification of a working thread and, in the details, on every thread but a working
  one. Now every open thread has Check off and Mute, in that order, wherever actions show.
- **"Checked off" is also the status.** The status said "Resolved", claude.ai's word, while the button said
  "Check off": two names for one thing. This replaces the choice of earlier this day.
- **Only Needs you and Needs input make a sound.** Pull requests did too, for a merge or a failed CI:
  a merge is news, and Claude works on a failed CI itself and asks when it can't. Rejected: a channel of
  its own for failed CI, as it would sound for things Claude is already fixing.

## 2026-12-28: Pull requests and Library in a floating toolbar, projects to tap on a row

Wim found that the separate results page of a project made no sense any more next to the one list.
- **The results page is gone.** A floating toolbar at the bottom (Wim's idea) switches between
  Threads, PRs and Library, for all projects at once or for the chosen one: the project stays chosen
  while switching. Open pull requests come first. Rejected: both as folded parts under the threads,
  as built first, because one had to scroll past everything to reach them.
- **The toolbar stays in view while scrolling,** as it is the only way between the three, and makes
  room for a selection. It is drawn by the app: Material's own component can fold and offers
  screen readers a "Collapse" that would do nothing here.
- **A thread that is still open has its pull request and pages on its own row,** so they open in one
  tap. A checked-off thread doesn't: its things are under PRs and Library.
- **The project on a row is a label in its claude.ai colour with its icon, and a tap filters on it.** It
  stays in Clauder: the filter has the Project button for claude.ai. Rows are a little taller for it.
- **Found while going over every screen:** the details of a thread that is ready for review said "Answer
  in Claude" with nothing to answer (now "Open in Claude"); going back from a project lost the place in
  the list; the first read showed three loading signs at once; and the status widget cut "Waiting on
  you" off although it fitted.

## 2026-12-28: One screen with what is still open

Wim's choice, from three directions shown as mockups (a task list, cards per project, a deck to
swipe through).
- **One list instead of the Sessions and Projects tabs.** Everything still open is on it, most
  urgent first; projects became filters. The title counts what is open.
- **Checking off is one tap** on the ring at the start of a row, with Undo; opening the thread in the
  Claude app is a tap on the row. The details page made way for details that unfold in the row.
- **"Check off" is what the app calls resolving a thread,** also on notifications. The status itself
  is still named with claude.ai's own word.
- **Idle threads count as open,** as they stay until someone resolves them, and can be checked off
  all at once. Working threads don't count: there is nothing to do for them yet.
- **A checked-off thread can be put back.** The call for it is a guess after the one that resolves
  and has not been tried on claude.ai; a refusal shows a message.
- **Gone:** the Start screen setting, the number on the Sessions tab, folding the other sections and
  selecting a whole section by its header.
- **A debug-only screen with made-up threads** lets the emulator tests use the list, which needs an
  account otherwise. The release build doesn't have it.

## 2026-12-23: Only main can be signed with the real key

- **The signing key belongs in a GitHub environment, `release`, that only `main` can use.** As a
  repository secret, any branch could be signed with it, by starting the release with `none` or by
  changing the workflow on that branch. The passwords and alias stay repository secrets: without
  the key file they are useless.
- **No approval per release,** so a release can still be made without the owner.
- **A pushed tag no longer starts a release.** A tag is not `main`, so the environment refuses it.
- **Rules on GitHub:** `main` changes only through a pull request (no approval needed) and can't be
  force-pushed or deleted; `v*` tags can't be moved or deleted.
- `none` now also works on `main` only. To try a branch, use the debug APK of its pull request.

## 2026-12-23: "Waiting on you" means the same everywhere

Audit finding CL-53. "Waiting on you" is the Sessions screen's section (Needs you, Needs input),
never Ready for review, which is counted on its own.
- The Projects list counted Ready for review as waiting on you. It now shows "1 waiting on you ·
  1 ready for review · …" and its counts line may take two lines.
- Numbers that call for attention leave muted sessions out: the badge, the tile, the summary
  notification and now also the counts widget. Lists (Sessions, a project's page, the sessions
  widget, the Projects rows that lead to them) keep showing muted ones, with their mark.
- Projects with something waiting or ready for review still come first.

## 2026-12-23: Third audit: Resolved needs an unlocked phone, links name their site, a tunnel doesn't end live following

From the third full audit (`docs/audit/report.md`).
- The **Resolved** button on a notification asks to unlock a locked phone first
  (`setAuthenticationRequired`): it changes the thread on claude.ai, or archives a plain session.
  Mute stays as it was, it only changes this phone.
- A page Claude attached that is **not on claude.ai** shows its site: under the title on the thread
  and Library pages, and on the notification's button ("Open example.com" instead of the title).
  The title is text Claude or a project member wrote, so it could name one site and lead to another.
- **Following live** used to stop after 5 failed reads, which without a stream is about a minute
  (a tunnel, a lift), and Android doesn't let the 15-minute read start it again. It now also needs
  the last answer to be more than 10 minutes old. Rejected: no limit at all (the earlier audit's
  problem: reading every 15 seconds for hours on a board that can't be checked).
- A session's checklist, question, reply and pull request **stay** when its newest 100 events no
  longer hold them (a long run of tool calls). Rejected: reading more events (larger downloads on
  every change).
- A **fork's pull request always runs tests and lint**, also from a branch named `claude/…`: only
  this repository's own Claude branches skip them (`scripts/tests/test_workflows.py`).
- An answer from claude.ai larger than 8 million characters counts as a failed call instead of
  being held in memory. A session's events that are too large are not asked for again until the
  session has a newer event.
- Options of a decision card are shown only under the question they were read with, so an older
  card's options never stand under a newer question.
- A link whose address Java can't take apart still shows what stands in the site's place: only an
  address that is exactly claude.ai shows no site.
- Changing a notification setting brings back alerts that were swiped away only when the change
  makes them due (waiting alerts turned on, summary turned off).
- A read that changes nothing still redraws the sessions widget once a minute at most, so its
  "x min. ago" doesn't stand still.

## 2026-12-21: Signing in or out stops a running read; a passing failure never replaces data

From the full audit (`docs/audit/report.md`). Sign-out used to wait for a running read, and work
that finished after a switch could still show the earlier account. Now a switch cancels the read, and
late results are dropped by a sign-in number and by a check on every write. Sign-out also clears the
muted sessions and takes project names off pinned shortcuts. Signing in again keeps the mutes, since it is
usually the same account.
- A server error or an unreadable answer keeps what was read before. Before, one failed call
  could move Clauder to another claude.ai organization, or empty the list.
- A thread can also be muted on its details page, not only from its notification.
- Rejected: one lock around whole reads (signing out would wait for the network), and a separate
  store per account (Clauder has one account at a time).

## 2026-12-21: A release checks CI once, and CI on main tests only the newest commit

Three changes merged one after another made a release give up: CI ran on `main` for each of them,
and the release waited (up to 20 minutes) on a runner for the run on its own commit. That waiting
cost Actions minutes, and so did testing commits that were replaced minutes later. Now:
- CI on `main` cancels an older run as soon as a newer commit arrives, as on pull requests, so a
  burst of merges only tests the newest commit.
- The release checks CI on its commit once. Green: it builds. Still running, or stopped because
  newer changes arrived: it stops within a minute and asks to run the release again once CI on the
  newest commit of `main` is green. Failed: it refuses, as before.

Wim's goal: no test runs twice and no runner sits waiting. Rejected: a longer wait (still billed
while waiting) and starting the release from CI's completion (a release needs its patch/minor/major
choice, which a CI run can't pass on).

## 2026-12-21: Tests and lint run once on GitHub, not at every step

A Claude session runs the tests and lint before it opens a pull request, and CI used to run them
again on that pull request, again on `main` after the merge and once more in the release workflow.
Now:
- A pull request from a Claude session (branch `claude/…`) only builds: the debug APK to try on the phone and the release build that catches R8 problems.
- Tests and lint still run on every push to `main` (the check after a merge, which also catches two
  pull requests that only break together), on Dependabot's pull requests and on anyone else's.
- The release workflow no longer runs them. It refuses to publish unless CI passed on that commit
  of `main`, and waits up to 20 minutes while that run is still busy.

Wim's choice, to save Actions minutes and waiting time. Rejected: dropping the check on `main` too
(nothing would then test Dependabot updates, or pull requests that only break together).

## 2026-12-15: Badge on Sessions for threads waiting on you

Wim's request. The Sessions item in the navigation bar shows Material's `Badge` with the number of
threads in Waiting on you, counted like the summary notification (`Summary.waitingBadge`, muted
threads left out). Ready for review and working threads don't count: the badge is for what needs
you.

## 2026-12-15: Material 3 parts instead of hand-built ones

- Settings rows that open a page or hold a switch (without a warning line) use Material's
  `SegmentedListItem` (`TileButton` in `ui/theme/Tiles.kt`), so they get its pressed shape. Switch
  rows keep switch semantics for screen readers.
- Icon-only buttons (back, settings, open in Claude, new issue, row actions, select all) show their
  label in a tooltip on long press (`IconTooltip` in `ui/theme/TopBars.kt`) and use
  `IconButtonDefaults.shapes()`; text buttons use `ButtonDefaults.shapes()`.

## 2026-12-05: Material 3 Expressive, experimental APIs included

- The owner's choice, for all of the owner's Android apps: use the newest Material 3 Expressive components,
  experimental ones included. This replaces the kit's earlier rule of stable Compose Material 3 APIs
  only.
- Compose BOM 2026.09.00 → 2026.12.00 (Material3 1.4.0 → 1.5.0, the first stable release with the
  Expressive components, behind `@ExperimentalMaterial3ExpressiveApi`), and compileSdk 37 → 37.2,
  which the new Compose needs (targetSdk and minSdk stay).
- The theme is `MaterialExpressiveTheme` with `MotionScheme.expressive()`.
- Every one-of-a-few choice is the connected button group (`ui/theme/ConnectedChoice.kt`,
  `ToggleButton` with the connected shapes) instead of the segmented button.
  The unchosen buttons sit on `secondaryContainer` (owner's request, same day): Material's default
  for them, `surfaceContainer`, is the settings tiles' own tone, so on a tile they read as plain text.
- Pull to refresh (Tasks and Projects) shows the Expressive loading indicator (`ui/theme/RefreshBox.kt`). Small spinners inside buttons stay.- Risk accepted: experimental APIs may change name in a later Compose update; CI catches that at the
  update.

## 2026-12-05: Clauder becomes open source under MIT

Wim asked for a FOSS licence before sharing the app publicly. `LICENSE` changes from "all rights
reserved" to MIT. Checked first: every dependency is Apache-2.0 (AndroidX, Compose, Glance,
DataStore; JUnit and org.json are test-only), the serif font is the phone's own, the icons are
vector drawables after Material Symbols (Apache-2.0) and the launcher icon is our own, and no code
was copied from Claude Code Notifier (PolyForm Shield, ideas only). Nothing requires a copyleft
licence. Rejected: Apache-2.0 (adds a patent grant and NOTICE rules that a one-person app doesn't
need) and GPL-3.0 (would stop others from reusing the code in closed apps, which Wim didn't ask
for).

## 2026-12-05: Subtext under settings rows follows one rule

Wim's choice, after Android's settings guidelines ("if the label is sufficient on its own, don't
add secondary text; show the setting status instead of describing the setting"). A row shows its
value or state, or nothing; a switch or action row only a short consequence; longer explanations
sit in footer text below the group (`SettingsHelp`). Changed: "Signed in to claude.ai" lost its
paragraph (now footer text under the section), "Quick Settings tile" and "Connection test" lost
their subtext, "Notification channels" and "Alert when Claude waits" got one short line each.

## 2026-12-05: The Issues tab goes; New issue on projects becomes a setting

Wim didn't like the Issues tab, so it is gone, with a project's Issues tab, the Issues choice under
Start screen (a saved Issues falls back to Projects) and the `to.wim.clauder.action.ISSUES` launch
added the same morning (it now just opens the app). The New issue button on each Projects row
stays, behind a new switch under Settings > Appearance (on at first, backed up). Without the
button the open-in-Claude button moves to the row's end instead of leaving a gap, so on a mixed
list those buttons no longer line up; Wim asked for that.

## 2026-12-04: Notes make way for GitHub issues; a start screen setting

Wim's request: notes go, and Clauder links to GitHub issues instead. The Notes tab became an
Issues tab, a project's Notes tab became its Issues tab, and the add-note button on each Projects
row became New issue. Things to follow up on now live where Claude already works, so the
`NOTES.md` upload to project files (and the private file-upload calls it needed) is gone. The
repositories come from the pull requests a project's threads opened, which Clauder already reads,
so no new endpoint or permission is needed. Considered: reading a project's configured
repositories from claude.ai's channel `config` endpoint, which would also cover projects without a
pull request, but its answer is unverified and can only be checked from the phone; left for later.
Also removed: the New note app-icon shortcut (a pinned one is greyed out) and the New note buttons
on both widgets; the freed shortcut slot goes to a third project. Stored notes are deleted on
start. Notes' tests went with the code they tested.

New setting, Settings > Appearance > Start screen (Projects, Sessions or Issues; Projects at first),
backed up with the other settings. Back on another tab returns to the start screen.

## 2026-12-04: A refused sign-in asks to sign in again; live following gives up on a board it can't read

From the full audit (CL-01, CL-02), approved by Wim. Until now nothing looked at a 401 or 403:
Settings kept saying "Signed in to claude.ai" and Sessions kept its old rows. Now a read whose
organization list (`api/organizations`) is answered with 401 or 403 marks the sign-in as refused
(`SignInCheck`, a flag in the never-backed-up `claude_ai_login` store). That call is the one that
decides, because a 403 on one organization's projects can also mean the account left that
organization, and Cloudflare's bot check (403 with an HTML page) says nothing about the sign-in. A
stored sign-in the phone's Keystore can no longer open counts too. While the flag is set, Settings
and Sessions show "claude.ai signed you out" with Sign in again, the 15-minute job is cancelled and
the live service stops. The rows last read, the notifications, the widget and the tile stay as they
are: they are the person's last known state, and signing in again replaces them. A Refresh the
person taps still reads once, so a wrong mark (claude.ai answering 403 for another reason) corrects
itself. Not built: reading a rotated `sessionKey` from `Set-Cookie` (not known whether claude.ai
sends one; it was not part of the proposal).

Following live: a "Working" row kept the foreground service reading every 15 seconds for as long
as claude.ai could not be read (offline, or the sign-in above), until Android's daily limit. It now
stops after 5 reads in a row without an answer (about two minutes, so a tunnel or a lift doesn't end
it) or when the last answer is more than an hour old (`LiveFollow.trusted`), and starts again after
the first read that answers. "Older than an hour" is measured on the last answer from claude.ai, not
on the row's own time: a thread's time is its last reply, and a session that really works for hours
without one must still be followed (decision of 2 December).

## 2026-12-04: Nothing of one claude.ai account under another

Wim asked for a check that data on the phone cannot end up under another account. Sign-out
already dropped the sign-in, the thread list, the notifications, the widgets and the tile, and
waited for a running read. Four gaps are closed. The app icon's shortcuts kept the names of the
last account's two latest projects: sign-out now resets them. A Mark as read or Resolved that was
still on its way could save the thread list again just after the wipe: what is read from claude.ai
is now only saved while a sign-in is stored, and a new sign-in first drops whatever is left. The
first read after signing in again within a minute was skipped as "read a moment ago": sign-out now
forgets that too. And a new note started in the project of the newest note, which could be a
project of the account before: it now starts in a project the signed-in account lists. Not
changed, because the sign-out dialog promises it: notes stay on the phone, with the project they
were written for. Rejected: deleting notes or muted sessions on sign-out (they are the person's
own, and the same account usually signs in again), and uploading notes only to projects in the
last read (it reads at most 20 projects, so notes in older projects would stop reaching Claude).

## 2026-12-04: Widgets get the grouped look and the wallpaper's colours

Wim asked whether the widgets were part of the grouped look. They were not. Both now use it:
groups of tiles with 20dp outer and 4dp inner corners and 2dp gaps, bold serif titles (Glance has
normal, medium and bold, no semi-bold), round header buttons, 8dp padding inside the system's
widget corners, tap targets of at least 48dp. The working threads were one panel and are now a
tile each. Glance can only round all four corners of a view alike, so a group is a column that
clips its outer corners, and each section of the Sessions widget is one list item.

Colours: Wim wants them like his Assistant widget, tinted by the wallpaper, not Clauder's cream
and terracotta. Background `system_accent2_50` (dark `system_accent2_800`), tiles
`system_accent2_100` (dark `_700`), text `system_neutral1_900` (dark `_100`), secondary text
`system_neutral2_700` (dark `_200`), accent `system_accent1_600` (dark `_100`). The tile of what
waits on you is `system_accent1_100` (dark `_700`) and the round button `system_accent2_200`
(dark `_600`), picked from the same palette; a failed thread's ring keeps Clauder's red. This
replaces the earlier rule that the widgets follow the app's Dynamic color setting: that setting
now only changes the app. The values sit in `values/` and `values-night/`, not `values-v31`,
because the app only runs on Android 12 and later (minSdk 31), where these colours always exist;
there is no older phone to fall back for. Text on tiles is the text colour, never the accent.

The widget picker now shows a preview that looks like the widget (`previewLayout`) instead of a
loading spinner, and the status widget resizes sideways only (it is one row).

Found and fixed on the way: rings kept the colours of the moment they were drawn (wrong after a
switch to dark until claude.ai changed something), so a ring is now white pictures that the
launcher tints; the status widget showed more counts and words than fit; and a widget column
drops everything after its tenth child, so an eleventh working thread was missing.
Rejected: shape drawables per tile position (the clipping column does the same with less), and a
generated preview (Android 15 and later only, and it has to be refreshed by the app).

## 2026-12-04: Grouped look for Settings and boxed rows

Wim liked the look of another app of his (grouped rounded tiles, bold titles) and asked for it
here, with Clauder keeping its own colours, serif titles and icon. Settings rows now sit on tiles
in `surfaceContainer` with 20dp outer and 4dp inner corners and 2dp gaps, under labels in the
primary colour; the Settings title is large and semi-bold, its Back arrow sits in a round container
and switches show a check when on. Screen titles elsewhere (top bars, empty states) are semi-bold
too. Settings stays one page: three short sections don't need a list of sub-pages, which would
only add taps. No setting was added, removed or renamed. Outside Settings only the cheap matches
were made: the Working panel on Sessions, the loading placeholders and the boxes on a thread's
page went from 24dp to 20dp corners, the first two also from `surfaceContainerLow` to
`surfaceContainer`, and the rows under "From this thread" on a thread's page became a group of tiles. The Claude-style
header and sheet of Sessions, Projects and Notes stay as they are. The widgets were
left for the entry above. Terracotta text has a contrast of 4.49:1 on `surfaceContainer`, just
under the 4.5:1 it needs. In the app no terracotta text sits on a tile, only icons (which need
3:1); outlined buttons on a tile have a dark label for the same reason. No new library, only stable Material 3 components. Details are in `docs/design.md`.
Rejected: a settings home page with sub-pages (too few settings), and the experimental Material 3
Expressive list components (the same look is possible with stable ones).

## 2026-12-04: No shared DESIGN.md; this app's decisions stay in this app

`DESIGN.md` was a copy of design rules shared with the sibling apps, and choices made while
working on one app ended up as rules for all of them without the owner noticing. It is removed.
This app's own design choices are in `docs/design.md`; everything else follows Material 3 (the
`material-design-3-ui` skill). `CLAUDE.md` gained "Decisions stay in this repository": a choice
made for this app is never copied into the template or another app, or written down as a rule
for all apps, unless the owner asks for exactly that. The shared wording table moved into
`CLAUDE.md`. Rejected: keeping a shared design file (it turned one app's choices into rules for
every app).

## 2026-12-03: Assistant integration removed again

Wim decided to take out the status sharing with the Assistant app (PR #97, 0.4.13) and the
per-project marks that followed it (PR #99, 0.4.14). The `share/` content provider, its
permission and manifest entries, the tests, `docs/shared-status.md` and the PRIVACY.md wording
are gone, so no other app can read Clauder's counts or marks any more.

## 2026-12-03: Emulator tests, started by hand when a change needs them

Planner's swipe fixes passed every unit test and still failed on the phone; an emulator in CI
reproduced the bug at once. Clauder now has the same check (`.github/workflows/emulator.yml`,
`docs/testing.md`, "Emulator tests"): the debug APK on an Android 14 emulator (Pixel 6), walked
through with `adb` and `uiautomator` taps from a shell script, with a small, tested Python helper
(both copied from the android-app template). It also covers part of the manual checklist: rotation,
dark mode, the largest text and Dutch. Every step keeps a screenshot, and the results are pushed to
a branch `emulator-results/<branch>` so they can be read on GitHub without downloading anything.
Wim chose to run it only by hand (Actions → Run workflow, or a session starts it), not on every
pull request: a run takes 10 to 15 minutes and most changes don't need a device, so it is not a
required status check. No new dependency: instrumented or Compose UI tests were rejected because
they need AndroidX Test and Compose test libraries and are harder for Wim to read than a page of
screenshots. Rejected too: Firebase Test Lab (an account, a service key and costs) and running it
on every pull request that changes the app (slower pull requests for changes that don't need it).
The emulator has no claude.ai account, so the flows cover what a signed-out Clauder does (sign-in
prompts, Notes, Settings, shortcuts). Screens that need a sign-in (Projects, Sessions, threads)
would need a debug-only demo mode with made-up data; that is a possible later step.

## 2026-12-03: Notes match the updated mockup (0.4.12)

0.4.11 was built from the first version of the mockup, before Wim's four comments on it. Now as
agreed there: an add-note button on every Projects row instead of a FAB there; the note's project
is a field that opens a bottom sheet (chips got cut off with more than four projects); the file is
one `NOTES.md` per project with a dated heading per note, newest first. Wim chose that the app stays
the source: hand edits to `NOTES.md` are overwritten, not read back (reading back would need a new
claude.ai read and a merge when both sides change). The old `clauder-notes.md` is no longer written.
The status widget's pills get their status ring, as in the mockup; the Ready for review pill stays,
since that state now alerts on its own channel.

## 2026-12-03: Notes in projects, Projects first, shortcuts back, slim status widget

Wim approved a mockup after asking for: the Notes tab in the same style as the rest, a FAB and a
quick project picker, no note titles, no loose notes, Projects as the main tab, notes inside each
project page, long-press shortcuts (including New note) and widget shortcuts, and a smaller counts
widget. Built as asked. Notes are plain text and always in a project (old ones are merged into one
text, and old loose ones wait under "Pick a project"); Projects opens first; a project's page gets a
Notes tab (tabs shortened to "PRs" so four fit). App shortcuts return, unlike the 2026-11-22
decision below, because they now open Clauder's own screens (New note, Sessions, a project's page)
instead of trying to open the Claude app. The 2×2 counts widget becomes a 4×1 status bar whose
pills tell what needs you (primary container) from what is for your information (card colour),
with a New note button; it keeps its receiver, so placed widgets switch over. Rejected: a fourth
"New note" tab, and a separate quick-capture sheet (the note page with chips is just as quick).

## 2026-12-03: Screens restyled after the new Claude app

Wim shared screenshots of the new Claude Android app as inspiration and approved the mockup. Sessions,
Projects and a project's page now use its layout: a large serif title over a rounded sheet with round
icon buttons, sections "Working · 2" that all fold, Resolved showing its newest five with "Show N
more", rows with a short time ("4m"), a preview line and tags (pull request coloured by its checks,
outputs). Projects show the icon and colour picked in claude.ai, read from the channel's `icon` and
`color` and mapped to built-in shapes and tints, because claude.ai names its own icon set and Clauder
can't load it. A project's page gets the app's tabs (Threads, Library, Pull requests), and a thread
opened there returns to it. The details page shows a decision card with its options, read from the
`request_decision` call in the session's events; answering stays in the Claude app because Clauder
only reads. The Dutch label for resolved is now "Opgelost", the app's own word. Rejected: the app's
drawer (the bottom bar stays), its spinner and check glyphs (the segmented ring stays), the artifact
carousel, and Pinned/All for projects (pinning lives in claude.ai's protobuf API, not the JSON one).

## 2026-12-03: Statuses, sections and labels follow claude.ai and the Claude app literally

Wim asked for Clauder's wording to match the endpoints: "Earlier today", "Older", "Your turn" and the
"waiting over a day" fold had no counterpart in claude.ai. Every row now carries one `ThreadStatus`
read from the API values (`thread_status`, `status_bucket`, session `status`, `worker_status`), named
with the Claude app's own labels (taken from its APK): Needs you, Requires action, Ready for review,
Working, Idle, Paused, Failed, Resolved, Completed, Archived. The Sessions screen uses the Claude
app's sections in its order (Waiting on you, Working, Ready for review, Failed, Idle, Resolved),
and the widgets, status bar chip, summary and notifications use the same status, so they never
disagree. Notifications that wait on the person are titled "Claude needs your input" or "Claude
needs your permission", as the Claude app's are. The phone's own guesses (silent for 12 hours shown
as Idle, an idle thread with a step in progress shown as Running) are gone: what claude.ai reports
is shown. Archived threads are left out. Rejected: keeping time-based sections, because they mix
two meanings in one list.

## 2026-12-02: Unread dots and Mark as read removed; open threads stay on Sessions

The unread dots still stuck after 0.4.1, and Wim asked to remove them: they served nothing. Mark as
read went with them (it only existed to clear a dot), including its guessed claude.ai calls and the
local read marks. Open threads between turns (claude.ai "idle", not resolved) now show on the Sessions
screen under Earlier today or Older, so a thread that isn't closed never disappears; notifications and
widgets still only cover threads that wait or work.

## 2026-12-02: Re-read thread lists while something is unread

Unread dots on project threads didn't go away after Wim read the thread in the Claude app. Clauder
kept a project's thread list while its activity mark and unread flag stayed the same, "for up to 10
minutes", but measured that from the previous sync instead of from when the list was read, so with
a sync every minute it never read the list again. Reading a thread changes no activity mark, and the
project's flag can stay true (another thread or the project chat still unread), so the thread's
stale flag stayed. Now each project's list read time is kept, and a project with an unread thread
has its list read on every sync. The same stale list hid new threads from Running until something
posted in them, so a working session that no known thread has now triggers one read of every list.
Removing the dot was considered and kept as the fallback if
claude.ai's own flag proves unreliable.

## 2026-12-02: Swipe and long-press actions; mark as read on claude.ai, no pin

Wim asked for swipe or long-press actions on session rows: mark as read, close and maybe pin.
claude.ai has mark-read endpoints for sessions and projects (`v1/code/sessions/{id}/mark_read`,
`v1/code/channels/{id}/mark_read`, found as strings in the Claude app), so Wim chose mark as read
through claude.ai, which keeps the Claude app in sync, plus Close (the existing resolve). Pinning
was dropped: the Claude app pins through a separate protobuf service (`RecentsService/SetCodeThreadPinned`)
whose format would have to be guessed, and a pin kept only in Clauder wasn't wanted. Close offers
Undo by waiting for the snackbar before calling claude.ai, instead of guessing an unresolve call.
The dot also goes away locally at once, so a mark-read body claude.ai rejects still works in
Clauder (and says so).

## 2026-11-23: Mark resolved also resolves the thread on claude.ai

A thread without hooks that waited for Wim couldn't be cleared from Clauder: Mark resolved only told
the Worker, which doesn't know such threads, and a resolve on the Worker never reached the Claude
app either. Wim asked for a real resolve, for hook threads too. Mark resolved now sends the Claude
app's own call (`PATCH v1/code/channels/{channel}/threads/{thread}`, body `{"resolved":true}`,
found in Claude for Android 1.261120.19) from the phone, and still tells the Worker for hook
sessions. Rejected: hiding the row in Clauder only, which would have left the thread open in the
Claude app.

## 2026-11-23: claude.ai's thread list on the Tasks screen, laid over the hooks

The live test (0.3.4) answered for projects, threads, project chat and the live stream. The Tasks
screen now reads each recent project's thread list and lays it over the Worker's sessions: a
thread's status (resolved, needs input, working, idle) wins over the hooks unless a hook reported
after the read, and threads without hooks are added while they wait or work. The hooks stay the
main source: they know steps, tasks, CI and summaries, and push instantly. Reads happen when the
screen opens or refreshes and after each push, at most once a minute, with no background job.
Rejected for now: the live stream (needs the app open, or a foreground service), and using
claude.ai for the widget and alerts (next, once this proves stable).

## 2026-11-23: Read thread state from claude.ai's private API, on the phone only

Hooks can't see threads without hooks, threads Wim resolves by hand or project chat replies, but
the Claude Android app reads all of them from private claude.ai endpoints (`v1/code/channels/…`,
found by decompiling Claude for Android 1.261120.19; see `docs/spike-claude-ai-api.md`). Wim chose
to use them, knowing the risks: the sign-in (`sessionKey` cookie) is a full claude.ai login, using
these endpoints goes against Anthropic's terms, and any Claude update can break them. The calls
run **on the phone**: claude.ai answers server traffic (this container, and most likely the
Worker) with a Cloudflare bot check, and we don't try to get past it. Keeping the login on the
phone also means it never reaches the Worker. It is stored AES-GCM encrypted with an Android
Keystore key in its own DataStore file (`claude_ai_login`), not backed up; no new library. The
sign-in is claude.ai's own page in a WebView; the app copies the cookie and clears the WebView.
This first step only adds the sign-in and a test that reports field names and counts, to confirm
the shapes live before the Tasks screen uses them. Rejected: the Worker calling claude.ai (bot
check, and a full login on a server); pasting the cookie by hand (hard on a phone); a foreground
service for instant background updates (an always-on notification and a new permission).

## 2026-11-23: CI results from GitHub webhooks, through a GitHub App made with the manifest flow

The hook events and PR subscription wakes carry no CI result, so Clauder guessed "running" after a
push and learned the outcome only when Claude read its notifications. GitHub now sends webhooks
straight to the Worker. They come from a private, read-only GitHub App that the owner creates from
a one-time Clauder link (GitHub's app manifest flow), so the webhook secret is never copied by hand
and one installation covers every repository, including new ones. Rejected: a webhook per
repository (the owner would paste the URL and a secret into each repository's settings) and a
GitHub token in the Worker to ask the Checks API (more access than webhooks need). GitHub Actions
results come from `workflow_run`, not from Actions' own check runs, so a job that starts after
others doesn't make CI look passed in between.

## 2026-11-22: Icons: same padding in every app, white background, white details; colour scheme follows the icon

_Replaced on 2026-12-04: the shared DESIGN.md was removed; see that entry. Kept for history, not as a rule._

All ten apps get one icon family. For Clauder the ring already sat at the shared padding (its
furthest point is 26.3 from the middle of the 108 canvas), so the shape keeps its size (scale
1.0) but is now wrapped in the same `<group>` as every other app. The adaptive-icon background
changes from the soft terracotta plate to plain white (`ic_launcher_background`). The check stays
in the gradient (a white check would vanish on white) and the two open segments keep their pale
tint `#F0C9BC` (not light enough to count as a plate-coloured detail). The app has no in-app logo
or icon-on-a-plate: the status bar and Quick Settings icon already showed the bare shape, and the
empty-state circles hold generic Material icons, so nothing else changed there. Colour scheme: the
scheme is already built around the icon's terracotta; the icon gradient's middle stop is `#DA6440`
and the primaries `#B0502C` (light) and `#F0A487` (dark) are its darker and lighter shades. They
stay, because `#DA6440` itself gives only about 3.6:1 with white text and about 4:1 on dark
containers (WCAG AA needs 4.5:1). Dynamic colour is unchanged.

## 2026-11-22: Status bar and Quick Settings tile show the ring too

The owner asked for every icon to follow the new design. The status bar icon, the Quick Settings
tile and the "add tile" prompt still showed the old speech bubble; they now use the themed icon's
ring and check, cropped so it fills the 24dp icon. The two open segments stay half transparent.

## 2026-11-22: The app icon is a segmented progress ring on a soft terracotta plate

Part of making all of the owner's app icons one family. The speech bubble with a check said
"chat" more than what Clauder does: show a session's task progress. The new icon is a ring of
six segments, four done and two to go, around a check, like the notification's segmented
progress bar. The owner asked for clearly separate segments and a stronger gradient (amber,
terracotta, rose). The white background becomes a soft plate in the app's terracotta. Rejected
(mockup rounds 13–16): a task-list card, a bubble with a progress bar, and rings of eight or
twelve segments (the gaps close up at small sizes).

## 2026-11-22: The Android app: Firebase without google-services.json, a warm Claude-like theme

The app receives the Worker's pushes through Firebase Cloud Messaging (`firebase-messaging`,
through the Firebase BoM). Firebase is started by hand in `ClauderApp` from `BuildConfig` fields
instead of the Google Services Gradle plugin and a `google-services.json` file: the project id,
sender id and app ids are in `app/build.gradle.kts`, and the API key comes from the
`FIREBASE_API_KEY` GitHub secret, so no Firebase file sits in the repository and no extra Gradle
plugin is needed. `org.json` is a test-only dependency, because Android's own copy is a stub in
JVM unit tests. The permissions INTERNET, POST_NOTIFICATIONS and POST_PROMOTED_NOTIFICATIONS
come from the briefing (Worker, notifications, Live Updates on Android 16). The theme uses a full
Material 3 scheme built around a terracotta primary on cream (Claude's own feel, not its logo),
checked for WCAG AA contrast, with the system serif for display, headline and Title Large text.
Dynamic color stays available as a switch, off by default. Rejected: the Google Services plugin
(a JSON file with keys in the repository), and a bundled serif font (an extra asset for little
gain over the system serif).

## 2026-11-22: Backend is a Cloudflare Worker fed by Claude Code HTTP hooks

The live task list comes from Claude Code hooks (`hooks/settings.json`) that POST each task event
to a Cloudflare Worker in `worker/` (TypeScript, Durable Objects for per-session state, deployed
by the `Worker` workflow with Wrangler). Dev dependencies are only `wrangler`, `typescript` and
`@cloudflare/workers-types`; tests use Node's built-in test runner, so no test framework is added.
The milestone 1 spike (`docs/spike-hooks.md`) showed the hooks carry task text, ids and status but
no list title. The Android app stays in `app/` at the repository root, where the template and its
CI expect it, instead of moving to `android/` as the briefing sketched. Rejected: polling the
Claude API (the app must never talk to Claude directly), and a third-party request bin for the
spike (session data would leave our own accounts).

## 2026-11-01: Claude Code sessions don't build the APK before pushing

Sessions ran `./gradlew testDebugUnitTest lintDebug assembleDebug` before every push, and CI then
runs the same and more. The APK built in the session was never used: the owner installs the one
from CI. Sessions now run only the unit tests and lint, which catch nearly every problem and
compile the app's code and resources. CI still builds the debug and release APKs, so a packaging
problem still turns the pull request red. Rejected: no local checks at all (every test or lint
failure would then cost a CI round trip).

## 2026-10-17: Design review across the apps: one way to reorder, readable widths, shared wording

_Replaced on 2026-12-04: the shared DESIGN.md was removed; see that entry. Kept for history, not as a rule._

A Material 3 review of every app built from this template found the same things done in different ways. Lists in the user's own order used four controls (drag handles, a long press, chevrons and arrows), even within one app; navigation bars mixed filled and outlined icons differently; most lists stretched across tablets although `DESIGN.md` asked for about 640dp; English said "Log out" next to "Sign in" and "Dismiss" where other apps said "Close"; and one app removed a workspace (with its presets) without asking. New shared rules in `DESIGN.md`: "Reordering" (a drag handle at the end of the row, `Reorder.kt`; a long press only for grids of cards), filled selected and outlined unselected navigation icons, `Modifier.readableWidth()` (`Layout.kt`), and wording for Close, Done, Sign out, Reorder and Move up / Move down. The two new kit files are copied into every app (Snoozer, without lists, takes only `Layout.kt`). The template now ships the same six languages as the apps. Rejected: up and down arrows for short lists (easier to build, but a second way to do the same thing) and a long press on list rows (hidden: nothing on screen says the row can move).

## 2026-10-17: Help text only where the screen doesn't speak for itself

_Replaced on 2026-12-04: the shared DESIGN.md was removed; see that entry. Kept for history, not as a rule._

The owner found the apps over-explanatory. A scan of every hint, summary and help paragraph removed text that restated a label, described standard controls (drag handles, tapping a row) or explained the app's design, and shortened the rest to what the screen can't show: consequences, where data goes, unfamiliar terms. `DESIGN.md` ("Wording") now says so, and the Dynamic color supporting text is one shared phrase without the app's colour name. Rejected: removing all help text (consequences and privacy notes are information, not decoration) and tooltips or info buttons instead (hidden text people rarely open, and more to translate).

## 2026-10-16: One empty state for every app, setup as a full-screen state

_Replaced on 2026-12-04: the shared DESIGN.md was removed; see that entry. Kept for history, not as a rule._

A second Material 3 audit found empty screens drawn three different ways: an icon in a tinted circle with a title (Tracker for Simkl), a title and text whose icon didn't show (RSS Reader), and a grey icon with one line of text (Noter for Notion). Apps that can't work until something is set up showed it differently too: Time Tracker for Notion put a small banner above a disabled timer, Noter filled the screen, Snoozer did both. Material 3 asks an empty state to say what it means and offer the next useful step, so the shared kit gained `ui/theme/EmptyState.kt` and `DESIGN.md` a section "Empty and setup states": one centred layout for empty, no-result, failed and setup-needed screens, with setup-needed replacing the screen's content. The same audit added two smaller rules: button labels name the action in as few words as possible ("Gezien", not "Markeren als gezien"), and rows that scroll sideways keep one height. Rejected: illustrations per screen (more to draw and translate for each app, and Material 3 warns against decoration that hides the next step) and keeping the banner for setup (easy to miss, and it leaves a screen full of controls that do nothing).

## 2026-10-16: Settings are one list; top-level navigation is a docked bar

_Replaced on 2026-12-04: the shared DESIGN.md was removed; see that entry. Kept for history, not as a rule._

An audit of the apps against Material 3 found two structural problems. Settings were a stack of collapsed cards, so even a single switch took two taps to find and every section was boxed in a card, which Material 3 lists as an anti-pattern. Settings are now one list grouped by section headers, with `ListItem` rows (switches apply at once) and only setup instructions folded away (`SettingsKit.kt`: `SettingsSection`, `SwitchSetting`, `SettingItem`, `ExpandableSetting`, `SettingsBlock`). Some apps put their top-level sections in a floating pill bar; Material 3 Expressive reserves floating toolbars for actions on the current screen, and keeps the navigation bar docked for destinations, so the shared rules now require the docked `NavigationBar`. `DESIGN.md` gained a "Navigation and structure" section. Rejected: a settings home page that links to sub-pages (more taps for apps with a handful of settings) and keeping the collapsible cards with everything expanded (still a card per section).

## 2026-10-15: Android's backup copies settings only, from an allow list

Users expect their settings back after a reset or on a new phone, and Android does that for free with its own backup (Google account) and phone-to-phone transfer. The template now lists exactly one file, the DataStore `backed_up_settings`, in `data_extraction_rules.xml`; everything else stays on the phone. An allow list means a file added later (a sign-in token, device state) is never backed up by accident, and `BackupRulesTest` fails if the rules drift. Rules for what goes where are in `docs/architecture.md`, "Backup". Rejected: backing up everything with exclusions (one forgotten exclusion leaks a token into the backup), switching backup off (users lose their settings) and our own backup to Google Drive (needs network access, sign-in and more code for what Android already does).

## 2026-10-15: Phone testing doesn't block merging

The owner can't review code and can't always test a pull request on the device right away, so pull requests waited for a manual test that adds little over CI. Green CI (unit tests, lint, builds) is now enough to merge; the owner tests afterwards with the steps from the pull request and always before a release, and problems are fixed in a new pull request. Merging to `main` does not reach users: releases stay manual. Rejected: keeping the phone test as a merge gate (pull requests pile up and go stale).

## 2026-10-15: Code is "all rights reserved" by default

Without a `LICENSE` file the legal default is already all rights reserved, but that isn't visible and is easy to misread for a public repository. The template now ships an explicit all-rights-reserved `LICENSE`, so every app starts strict and the owner opts in to sharing. Switching to a permissive licence (MIT or Apache-2.0) is a one-file swap, described in the README. Rejected: a commented-out alternative inside `LICENSE` (GitHub and licence scanners read the whole file, so it would be misdetected) and starting with MIT (opening up later is easy, taking it back for code already shared is not).

## 2026-10-14: Shared design rules have their master copy in the template

_Replaced on 2026-12-04: the shared DESIGN.md was removed; see that entry. Kept for history, not as a rule._

`DESIGN.md` was kept identical in the three sibling apps by hand, with no single place to start a change, and the copies had drifted (Snoozer was missing the Loading section; the Tracker for Simkl icon row was out of date in two apps). The android-app template (`wimvdon/android-app`) now holds the master copy; each app keeps a full copy so Claude sessions can read the rules without opening another repository, and only its "This app" section is its own. Rejected: keeping the file only in the template (sessions in an app would have to fetch it every time) and a shared library for the design kit (a new dependency and more setup than three small apps need). The design kit files (`ui/theme/`) stay in the apps.

## 2026-10-13: Template baseline

- **Language/UI:** Kotlin + Jetpack Compose + Material 3, single `app` module. This is Google's
  recommended, mainstream stack with the most documentation and examples.
- **Tool versions (latest stable on this date):** Gradle 9.8.1, Android Gradle Plugin 9.4.1
  (uses its built-in Kotlin support, so no separate `kotlin-android` plugin), Kotlin 2.4.21
  (Compose compiler plugin), Compose BOM 2026.09.00. Dependabot keeps these current.
- **minSdk 31 (Android 12).** The owner installs apps on their own, recent phone, so older
  Android versions aren't worth the extra code and testing. Android 12 brings Material You dynamic
  colour (no fallback code path), the modern splash screen and per-app language settings. It still
  covers the large majority of active devices. Lower it only if someone with an older phone needs
  the app.
- **compileSdk / targetSdk 37 (Android 17)**, the latest stable API level. The minor SDK release
  37.2 exists but isn't needed by anything yet.
- **Java 17 bytecode, JDK 21 to build.** JDK 21 is what Claude Code cloud sessions provide, so local
  checks match CI exactly.
- **Version numbers:** release `X.Y.Z` → `versionCode = X*10000 + Y*100 + Z`, passed in by the release
  workflow. All other builds use `git describe --tags --long` (e.g. `1.2.0-3-gabc1234`), falling back to
  `0.0.0-dev`, so a dev build can never be mistaken for a release. Version logic lives in
  `scripts/release_version.py` (unit tested) and `app/build.gradle.kts`.
- **Debug builds use `applicationIdSuffix = ".debug"`** so a pull request's APK installs next to the
  released app instead of conflicting with it.
- **Releases are GitHub Releases with a signed APK**, published by `gh release create` (preinstalled
  on runners) instead of a third-party action, which means one fewer dependency with write access.
  The R8 mapping file is attached to each release.
- **Signing secrets** are base64 and decoded by a tolerant, tested script (`scripts/decode_keystore.py`)
  that never prints the secret. The key password is checked with a small Java program
  (`scripts/VerifySigningKey.java`), because `keytool` ignores the key password of PKCS12 keystores and
  the build would otherwise fail later with an unclear error.
- **Caching:** `gradle/actions/setup-gradle` with `cache-provider: basic` (MIT licensed). The default
  "enhanced" provider is closed source under separate terms of use.
- **CI artifacts:** the debug APK is uploaded unzipped (`archive: false`) so it can be installed on a
  phone straight from the download.
- **Languages:** English (default), Dutch, French, German, Spanish and Italian, the languages every app built from this template ships. `generateLocaleConfig`
  makes the app appear under Android's per-app language settings.
- **Persistence:** DataStore when needed (version in the catalog, not added as a dependency yet). No
  network, analytics or crash-reporting libraries.
- **No instrumented/UI tests** yet (see 2026-12-03, emulator tests, for what runs on a device). Logic is kept in plain
  Kotlin and unit tested instead. Manual device checks are listed in `docs/testing.md`.
- **No lint baseline:** the template has zero lint issues.
- **Play Store upload** is prepared but commented out in `release.yml` until a Play Console app and
  service account exist.

## 2026-11-22: steps and tasks
- Project threads track their plan with a progress checklist, not with Claude Code's task tools.
  Wim follows that checklist, so it is the main list ("steps"), and its heading names the session.
  Claude Code's tasks and to-dos stay visible as folded detail. The hooks match the checklist tool
  (`mcp__hearthbot__update_progress_checklist`) and `TodoWrite` in addition to the task tools.

## 2026-11-22: widgets with Glance
- Home screen widgets use Jetpack Glance (`glance-appwidget`, `glance-material3` 1.2.0), the
  AndroidX library for Compose-style widgets, asked for by Wim. The widgets take Clauder's own
  colours, or the wallpaper's when Dynamic color is on.

## 2026-11-22: "Waiting for you" only when Claude asks, project names from the transcript
- Stop ends every turn, so it now means Idle, not Waiting. Waiting comes from a decision card
  (`request_decision`, until the next prompt or `close_decision`) or a permission prompt.
- Hooks don't carry the project, so a small command hook on UserPromptSubmit reads the project
  and thread names from the session's transcript (the session-context block) and adds them to the
  event. Rejected: asking claude.ai for them (the Worker has no sign-in there, and the app must
  never talk to Claude directly).

## 2026-11-22: The Worker serves the hook installer
Each cloud environment's setup script used to hold the whole installer, so every hook change meant
pasting a new block into every environment. The Worker now serves `hooks/install-user-hooks.sh`
at `GET /install.sh` (no token: the script holds no secret, the token comes from the
environment's variable), and the setup script needs one `curl … | bash` line that never changes.
The trade-off: whoever controls the Worker controls what the environments run, which was already
true of where the hooks send their data.

## 2026-11-22: No shortcuts, no link tester
The Claude app opens its Projects and Artifacts tabs only from its own widget (through an activity
other apps can't start), so Clauder's shortcuts for them could only open the app's home screen.
Wim chose to drop shortcuts altogether: the app shortcuts, pinned links, the share target, the
Shortcuts tab and widget, and the test build's link tester that was used to look into this.
Clauder is now the Tasks screen, the Tasks widget and the notifications.


## 2026-11-22: Keep WorkManager's constructors in the release build
Release 0.1.0 crashed on start. Glance brings WorkManager 2.7.1 and Room 2.2.5, which WorkManager
starts with the app and which create their database and input mergers by class name. Their
shrinking rules keep those classes but not their constructors, and R8's full mode (the default
since AGP 8) then removes the constructors. `app/proguard-rules.pro` now keeps them. Rejected for
now: adding a newer WorkManager to override Glance's, since that is a new dependency.

## 2026-11-22: The checklist decides whether a session is working

A project thread's turn ends many times before its work is done: while it waits on CI, a pull
request event or a reminder. Marking every Stop as Idle showed working threads as "Inactive" and
hid them under a folded "N inactive sessions" row. Now a step (or task) marked in progress keeps a
session Running across turns, in the Worker and on the phone; Idle means nothing is in progress.
The phone treats 12 hours of silence as Idle, so abandoned sessions still move aside. The Tasks
screen no longer hides inactive sessions behind a toggle: they show as one-line rows under the
active cards. A session that closed with open steps reads "Ended early" instead of "Ended".
Rejected: a shorter silence timeout (a slow CI run or an evening reminder would flip a thread to
Idle) and guessing from the time alone without the checklist.

## 2026-11-22: A question in Claude's last reply means "Waiting for you"
A project thread asked "Which do you like?" in a plain reply and waited for approval of a mockup,
but Clauder showed it as idle: only decision cards and permission prompts counted. The hooks now
also send the reply tool (`post_message`), and the Worker looks for a question put to the user in
the turn's last reply. To avoid false alarms it needs words that address the user ("you", "should
I", "want me", "je", "zal ik"), skips headings, quotes and code, and ignores "let me know if…".
A pending step that starts with "After approval" (or "Na goedkeuring") also counts once nothing is
in progress. Rejected: treating every turn that ends with pending steps as waiting, because
threads often stop between steps without needing anything.

## 2026-11-22: Pull requests, reminders and cost; a summary notification and a tile
Wim asked to close the gaps where a thread read as idle while it waited on CI or a reminder, and
to show more of what Claude does. The hooks now also match the GitHub pull request tools,
`ReadNotifications`, `send_later`, `subscribe_pr_activity`, `set_thread_resolved` and the reply's
attachments. Stop moved from an HTTP hook to the existing command script, so it can total the
session's tokens from the transcript; the Worker turns them into an API-price estimate.
On the phone: buttons for the PR and the attached page, a silent Done, an optional single summary
notification (a session that waits for you still alerts on its own) and a Quick Settings tile.
Earlier Wim said no to a tile; he asked for it now, to show the summary. No new permissions or
dependencies: `BIND_QUICK_SETTINGS_TILE` only guards the tile service.


## 2026-11-22: Project threads pause instead of ending, and hooks update themselves
A project thread's session gets `SessionEnd` (reason "other") between wakes and resumes on the
next message. Clauder read that as Ended, so a thread that had just asked Wim something lost its
"Waiting for you" and dropped into the inactive group. For a project thread, reason "other" now
pauses: a question stays open, anything else becomes Idle. The Worker also reads Claude's own
turn summary ("waiting for their answer", "for Wim to approve").
Cloud environments keep the result of their setup script, so sessions kept starting with the
hooks from before the reply tool was matched. The prompt hook now sends its installer version,
and when the Worker answers that it is out of date, the hook runs `/install.sh` again; the new
hooks apply from the next session start. Sessions with the old hook script can't update this way
and only catch up when the environment rebuilds.

## 2026-11-22: A visual summary notification
Wim asked for a visual summary within what Live Updates allow. Of two mockups (one block per
session, or every step in one bar) he chose one block per session: each block is coloured by
state and carries a dot at the session's progress, so the one that needs him stands out. The bar
stays full (`setStyledByProgress(false)`), so every block keeps its colour. Android may still
adjust the colours for contrast.

## 2026-11-22: States come only from raw hook data
Wim asked for no workarounds: every state must come from real hook data, not from reading text.
The question check on the turn's last reply (`worker/src/ask.ts`) and the "After approval" step
check are removed, and so is the fallback that read "permission" in a notification without a
`notification_type`. Waiting for you now means exactly a decision card (`request_decision`) or
a `permission_prompt` or `elicitation_dialog` notification. A question in a plain reply has no
hook signal (the thread's "blocked" state lives on claude.ai and hooks can't read it), so it
shows as Idle. A `pull_request.closed` event with `outcome` "merged" now counts as merged
(it read as closed before). Replaces the
entry "A question in Claude's last reply means Waiting for you" above.

## 2026-11-22: Waiting for you means nothing Claude set up will wake the thread
Wim wanted a reliable way to tell "waiting for CI" from "waiting on the user", without asking
threads to use decision cards. A thread that ends its turn is only woken by something it set up
(a reminder, an in-session cron, a PR subscription while CI runs, a watched URL, running helpers)
or by the user. The Worker now tracks those wake sources from hook data, and a turn that ends
with none armed means Waiting for you. A step marked in progress no longer keeps a thread
Running on its own, because nothing wakes it. Rejected: reading the reply's text (see the entry
above) and requiring decision cards for every question.

## 2026-11-22: Fold inactive sessions; plain alerts beside the summary; segmented bars
Wim asked to collapse inactive sessions. Earlier he disliked folding everything by default, so
only idle and finished sessions fold, under one "N inactive sessions" row per project; projects
and working or waiting sessions stay open. The widget shows the same count as one line.
With the summary notification on, the summary is the only Live Update: a session that waits for
you gets a plain notification that alerts and can be swiped away, not a second promoted one.
The progress bars in the app and the widget now have one segment per step, like the
notification. In dark mode the old track almost matched the card (1.02:1). The app now uses
outlineVariant for empty segments (1.67:1 against the card, filled primary 4.49:1 against them),
the widget a surface-coloured groove (1.76:1 against the card, primary 8.22:1 against it).
Also added "Alert when Claude waits" (on by default). The Claude app already notifies Wim when a
project thread needs him, so with it off Clauder keeps showing progress and the waiting state but
no longer makes its own sound or pop-up.

## 2026-11-22: Sessions on older hook settings show Idle, not Waiting for you
Right after the wake-source rule shipped, a thread waiting on CI showed "Waiting for you". Its
session had loaded the hook settings from before PR #27 at its start, so its PR subscription
never reached the Worker; the installer had already replaced the script file, which is why the
script's own version looked current. The hooks now say which settings the session loaded (the
version is part of the hook command and the HTTP hooks' headers), and a session on older
settings with nothing known armed shows Idle: the Worker can't tell whether it waits on CI or on
the user.

## 2026-11-22: Only a person or the coordinator reopens a resolved thread
A resolved thread went back to "Waiting for you" after a PR-merged event woke it: every prompt
cleared the resolved flag. On claude.ai only a member's message or tap, or a coordinator message,
reopens a thread. The prompt hook now sends the kind of envelope the platform put around the
prompt (its tag and wake reason, not the text), and the Worker reopens only for those. Hook
scripts that don't send it yet keep the old behaviour.

## 2026-11-22: One "Inactive" list instead of one per project
Wim asked to put all inactive sessions under one group that names each session's project or
repository instead of grouping them by it. The Tasks screen now groups only working and waiting
sessions by project; every idle and finished session sits in one "Inactive" list at the bottom,
folded by default, with the project or repository as a small label above each title. A project
with only inactive sessions no longer gets a header. The widget no longer shows inactive sessions
at all (Wim: "they don't need to be shown at all").

## 2026-11-22: Settings as a page behind a gear icon
Wim asked for settings on their own page, opened from an icon at the top right. With only two
destinations, a bottom navigation bar took space on every screen for a page that is rarely
opened. The bottom bar is gone: the main screen's top app bar shows a gear icon that opens
Settings as a child page with a back arrow (the system back gesture also returns), as
`DESIGN.md` describes for child pages. The main screen's title is now "Claude sessions", the
same as the widget. The app's name and launcher label stay "Clauder".

## 2026-11-22: A language model checks unclear turn endings for a question
A thread asked Wim to pick between three mockups while CI ran on another of its PRs, so Clauder
kept it Working: hook data can't tell "waiting on CI" from "waiting on CI and on you". Wim asked
for a reliable middle ground. Hook data still decides first (decision card, permission prompt,
nothing armed). Only when a turn ends with a wake source armed, or on older hooks, the Worker asks
a small model on Cloudflare Workers AI (`@cf/meta/llama-3.3-70b-instruct-fp8-fast`) whether the
turn's last reply waits on the user. Wim chose Workers AI over Claude Haiku (needs an API key and
a new library) and over the old keyword list (missed "Pick one: …"). It runs in Wim's Cloudflare
account on the free tier and needs no new dependency.

## 2026-11-22: A Mark resolved button, and plain "Waiting for you" alerts in summary mode

Wim resolved a thread by hand in the Claude app and its "Waiting for you" alert stayed. The hook
log shows why: resolving by hand sends no hook event at all (the session got the same SessionEnd
"other" as any pause between wakes), and the session record the Worker could read has no resolved
field either. Rather than guessing, the alert now has a Mark resolved button that tells the Worker;
the thread is then Done until the person writes again, like `set_thread_resolved`. In summary mode
the alert also drops its segmented progress bar and status bar chip: it was already not ongoing or
promoted, but on Android 16 it still looked like a Live Update.


## 2026-11-22: An open question survives background wakes

The review of the hook handling found that any prompt set a thread to Working, so a CI event that
arrived seconds after a decision card (the PR subscription's own event comes within a second) hid
the card until the person answered. An open decision card, and a question the reply check found,
now stay Waiting for you until the person answers (a message, a decision tap or a coordinator
message, read from `clauder.source`) or Claude closes the card. A permission prompt still ends with
the next prompt, because it is answered within its turn.

## 2026-11-22: Fixes from the hook handling review

Wim chose to fix everything the review found (one pull request). Besides the open question above:
the summary survives background wakes; a finished checklist doesn't mean Done right after the
person writes; the model's answer survives other events until the next prompt; `seq` is based on
the time so it never goes back; a failed push stays due; FCM messages keep a day with a collapse key
per session; the phone alerts once per wait. The hooks gain a `git push` hook (the `if` filter keeps
other shell commands out), one retry, and a level instead of the installer's hash, so an installer
edit no longer makes every live session Idle. Threads on hooks from before the self-update show a
message to paste into the thread; the Worker doesn't inject instructions into Claude's context
itself.

## 2026-11-22: The reply check also marks finished threads Done

Wim asked whether the Workers AI call could close finished threads. It can't resolve them in the
Claude app (the Worker has no access there), but it can mark them Done in Clauder. The same model
call that writes the summary line now also answers whether the reply says the work is finished
with nothing left for the user. Only then, and only when nothing will wake the thread but the
person (no CI, reminder, watched URL or helpers, no open card or question, current hooks), is the
session marked resolved, like the Mark resolved button. The prompt tells the model to answer false
when unsure or when the user still has something to review, approve or pick, so a wrong fold is
rarer than a missed one; the person's next message reopens it either way. Still one call per turn,
within the free tier; when the model fails, nothing changes.

## 2026-11-22: The status bar chip says what is going on

Wim's Pixel Watch showed the summary Live Update as "Clauder" with just "1". Wear OS 7 shows a
bridged Live Update in its tray as the app name plus the status bar chip, and the phone and watch
share that one text, so the chip now uses words: "1 waiting" when any session waits for you, else
"2 working" (it was "3 · 1?"). A session's own chip stays "3/5" while working and says "Waiting"
when it waits. With one active session, the summary's line says what that session is doing
instead of only its project, which is also what the watch shows when the Live Update is opened.

## 2026-11-23: A decision card stays open until it is picked or closed

A Noter thread put up a card, then the person asked a side question. That message set the thread
to Working, and while Claude answered, asked about the card again and kept building, Clauder showed
1 working instead of Waiting for you. Now only a decision tap (`wake:decision-chosen`) or Claude's
`close_decision` ends a card's wait; a person's other message or a coordinator message doesn't.
Older hook scripts that don't send the source still end it on any prompt. The same log showed a
background notification injected into the running turn wiping the reply Claude had just sent, so
the check at the turn's end had nothing to read: a background wake now keeps the reply and the
pending check, and only the person's message clears them.

## 2026-11-23: The reply check must name the question

The thread that built the status sections showed Waiting for you while it waited on CI for PR 49.
Its last reply said it would merge once CI passed and that the PR lists the steps to try it on the
phone. The model read that as waiting on the user but couldn't say what the question was, so the
phone showed "Claude asks you something". Now a "waiting" answer only counts when the model names
the question, and the prompt says that test steps for later and a next step Claude takes itself
(such as merging once CI passes) aren't requests.

## 2026-11-23: The Tasks screen and widget are split by status

Wim asked for sections instead of one list of projects with an Inactive list below: Needs input
(waiting for you), then Running (working, CI waits included), then Inactive. Inside each section,
sessions are grouped by project under a plain header that doesn't fold, so a project with a
waiting and a working thread shows up in both sections. Only Inactive folds (it starts folded),
and the widget shows the same two active sections without it. Project folding is gone: with the
status split, a long project no longer pushes waiting threads out of view. Inactive rows lost the
project line above their title, since the project header now says it.

## 2026-11-23: Ideas taken from Claude Code Notifier, without its code

Wim asked what Clauder could take from Claude Code Notifier (`touch-tap/ccn`). Its licence
(PolyForm Shield 1.0.0) forbids using the code for a competing product, free ones included, so
only ideas were taken and written from scratch. Taken: a receipt when the work ends (time, files,
lines), a setup check that shows hook events reach the Worker, a shared "Worker is down" note so
hooks don't wait on each call, a settings backup, and the tool Claude runs while it works. Not
taken: answering Claude from the phone, which depends on holding a local terminal's hooks open.
The receipt counts from the transcript's own edit results (raw data, no guessing), on the
session's machine, so only counts leave it. The tool hook is a command hook rather than an HTTP
hook, so it can skip calls (at most one per 10 seconds) and send only a short detail instead of
the whole tool input.

## 2026-11-23: API errors and the hook events Clauder missed

The audit of data sources found that an API error ends a turn with `StopFailure` instead of
`Stop`, so such threads stayed "Working". Wim asked to use every relevant source, so the hooks now
also send `StopFailure`, `PermissionDenied`, `SubagentStart`/`Stop`, `PreCompact`/`PostCompact`,
`PostModelSwitch`, `SessionStart` (command hooks only, run in the background) and a failed
`git push`, and the Worker acts on more notification types. An error is a kind of "waiting"
(`needKind: "error"`) rather than a sixth state, because like every other wait only the person can
move the thread on; the phone gives it its own label. Events whose payload holds text (a helper's
reply, the compaction summary, the command auto mode refused) go through the hook script, which
leaves that text out. `duration_ms` is not used: it is one tool call's run time, which the phone has
no use for. Hooks level L4.

## 2026-11-23: Workers AI stays inside its free daily allocation

Wim asked whether Workers AI could take on a larger role without risking wrong states or leaving
the free tier (10,000 neurons a day). The Worker log showed about 30 neurons a read and up to
about 20 reads an hour on a busy evening, so a long busy day could run out, and then every read
failed without notice. The Worker now counts the neurons of every call per UTC day and stops the
reads that only write a line first (from 7,000), so the reads that decide a state run longest.
Reads that can't change the state only ask for the summary, of Llama 3.1 8B, which costs about a
seventh of the 70B model; the reads that decide Waiting for you and Done stay on the 70B model. Wim
picked this together with a "Working on" line from the person's message (a separate change).
Ideas left out: an AI that decides Running or Done on its own, reads CI results or judges how
urgent an alert is, because hook data decides those exactly or a wrong guess would hide an alert.

## 2026-11-23: A "Working on" line from the person's message

Wim picked this with the AI budget. Until now the phone showed nothing new between the person's
message and the first checklist, and a session outside a project was titled after its folder.
The prompt hook now sends the person's own message (never a coordinator note or a CI event), and
the small model writes one line about what Claude now works on, plus a title for sessions outside
a project. It is display only: no state depends on it. The message is dropped once read and never
logged, so the hooks' rule "the prompt's text stays in the session" now has this one exception,
which PRIVACY.md describes. No new hook events, so the hook level stays the same.

## 2026-11-23: Follow the runs a session starts itself

Wim expected a notification when Clauder 0.3.4's release finished. The Release run had no pull
request, so the Worker dropped its webhooks, and the app only alerts when Claude waits. The tool
hook now always sends `actions_run_trigger` calls with the repository and workflow, the Worker ties
the run GitHub then creates to that session by workflow and time, and the app shows the run and
alerts once when it passes or fails, on its own channel so it can be silenced apart from "Waiting
for you". Matching by time is a small guess, so it only counts `workflow_dispatch` runs of the
named workflow that start within 5 minutes. No new hook events, so the hook level stays L4.

## 2026-11-23: claude.ai state everywhere, and alerts for project chat replies

Wim asked for the rest of the claude.ai list. The project chat's Claude sends no hook events, so a
reply there can only be seen in claude.ai's own project chat, which only the phone may read. To see
it without the app open, Clauder now reads claude.ai in the background with Android's own
JobScheduler: every 15 minutes (the shortest period Android allows) and again a minute later while
a project chat waits for Claude's answer. JobScheduler instead of WorkManager, because WorkManager
would be a new library (it only comes in through Glance now), and without a network condition,
because that needs a new permission; a read without network just fails. Keeping a live connection
open would need a foreground service, which Wim hasn't asked for. The same reads now also feed the
widget, the tile and the notifications, not only the Tasks screen. For hook sessions claude.ai only
decides Done and Ended (a thread resolved or archived by hand): the hooks know CI waits and
questions better, so a working or waiting thread keeps the hook's state. Two hook sessions bound to
the same thread show once, the newest.

## 2026-12-02: claude.ai on the phone becomes the only source

Wim removed the Clauder hooks from all his cloud environments (26 Nov) and deleted the GitHub App,
and wants Clauder to work with every project without a setup script. Hooks can't be loaded for a
whole account, so each environment would need the script again. claude.ai's own API, read on the
phone with Wim's sign-in, already gives thread state and project chat replies with no setup. The
Claude app also uses a session list, each session's event feed and a pull request lookup; if those
answer, they replace the hooks (steps, tasks, questions) and the GitHub App (CI, reviews). First
step: the Test in Settings tries them, so Wim's report shows which ones work before anything is
built on them. Trade-off: the API is unofficial and can change with any Claude app update.

## 2026-12-02: Steps and to-dos from claude.ai's session events

Wim's Test report showed claude.ai's session list, session events and event stream all answer with
his sign-in. Clauder now reads the 30 newest sessions and, for the active ones that changed, their
newest events, and takes steps and to-dos from the last checklist and TodoWrite call in them. Plain
Code sessions get rows too. To keep the background read light: at most 8 event reads per round,
and none for a session whose last event didn't change. That claude.ai lists the newest events first is still an assumption; the Test now shows the
sequence range it got, so the next report confirms it.

## 2026-12-02: The Worker becomes optional in the app

Signed in to claude.ai is now enough for the Tasks screen and the widget; they no longer ask for
the Worker's token. Settings puts claude.ai first and shows the Worker as optional at the end, with
the hook setup only once a Worker is connected.

## 2026-12-02: Follow claude.ai live while a session works or waits

Every 15 minutes was too slow for Wim. The Worker can't follow claude.ai for the phone (Cloudflare
blocks server traffic, and the sign-in stays on the phone), so the phone does it. Wim chose "live
only while something runs": a foreground service of the data sync type (new permissions
FOREGROUND_SERVICE and FOREGROUND_SERVICE_DATA_SYNC) that reads every 15 seconds while a session
works or waits, and stops when none does. It polls rather than keeping the event stream open: one
read already covers every project and session, and polling is easier to stop cleanly. Trade-offs:
it shows its own quiet notification while it runs, Android only lets it start from the background
when the app's battery use is Unrestricted, and Android 15 limits this service type to about
6 hours a day.

## 2026-12-02: Fold sessions that have waited over a day

Wim asked to collapse Needs input sessions older than 24 hours so fresh ones stand out. They go
into a "Waiting over a day" fold at the end of Needs input, by last activity from claude.ai, and
stay counted in the section title so nothing waiting is hidden from the count. The widget can't
fold, so it keeps listing them after the fresh ones.

## 2026-12-02: Ask for permissions up front

Wim asked for the notification permission to be asked as soon as the app opens, and for the
battery hint to show Android's own popup instead of linking to the app's settings page. The popup
needs the REQUEST_IGNORE_BATTERY_OPTIMIZATIONS permission. Google Play only allows it for a few
kinds of apps, but Clauder is Wim's own sideloaded app, and following claude.ai live does not work
from the background without it. Phones without the popup still get the settings page.

## 2026-12-02: The Cloudflare Worker is removed

With claude.ai on the phone as the only source, nothing sent the Worker anything any more: the
hooks were gone from every cloud environment and the GitHub App was deleted. Wim asked to remove
everything Cloudflare. Removed: the Worker (`worker/`), its deploy workflow, the hook settings and
installer (`hooks/`, `.claude/settings.json`), and in the app the Worker connection, the cloud
environment setup, the setup check, the GitHub section, the test notification and Firebase Cloud
Messaging (the `firebase-messaging` dependency, its service and the `FIREBASE_API_KEY` secret),
which only carried the Worker's pushes. The app now builds its list from claude.ai alone and, once,
deletes the Worker address, token, push token and cached sessions that earlier versions saved.
Trade-off: no more workflow-run alerts, AI summary lines or CI and review states until claude.ai
provides them (the pull request lookup is the candidate for CI).

## 2026-12-02: UI clean-up, Projects tab and refresh buttons

Wim asked for an audit of the whole UI against the antislop and Material 3 guidelines. The app now
has two destinations in a bottom navigation bar, Sessions and Projects, instead of tabs: Material
keeps tabs for peer views of the same content, and a list of projects is a different destination.
Session cards are flat (no shadow), Settings uses list rows, a failed action shows a snackbar,
loading shows placeholder rows, and pages slide with the shared-axis transition. The widget now
uses the app's card colour (`surfaceContainerLow`), since the terracotta state text failed WCAG AA
on `surfaceVariant`. The app bars and the widget have a refresh button that reads claude.ai at once.

## 2026-12-02: More claude.ai endpoints: pull requests, live streams, outputs, archive

Wim asked to use every stable claude.ai endpoint and picked four from the list in
`docs/spike-claude-ai-api.md`: pull requests (claude.ai's own PR list and lookup, replacing the
GitHub App for CI), the live event streams (instead of only reading every 15 seconds), each thread's
outputs, and archiving a plain session on claude.ai when it is marked resolved. claude.ai's own
notifications are only probed in the Test first. Not used: answering decisions and project usage
(Wim's choice), and the protobuf RPC service (too fragile). The PR list's and outputs' answers are
undocumented, so their parsers are tolerant and the Test shows what was read; a new "Pull requests"
notification channel carries CI-failed and merged alerts.

## 2026-12-02: Redesign, part 1: status ring, Sessions sections and Thread details

Wim found the clean-up not enough and asked to rebuild the whole UI. He approved a mockup
("Clauder redesign" design canvas) and chose that a tap on a thread opens a new details page, with
an open-in-Claude button at the end of every row. Every thread now shows the app icon's segmented
ring as its status glyph (at most eight segments; longer lists scale down, rounded down so the ring
never runs ahead), always beside the state in words. The Sessions screen has four sections: Your
turn, Working (one glowing panel), Earlier today and a folded Older section, which takes both the
threads that waited over a day and the older finished ones (Wim's suggestion, instead of a separate
"Waiting over a day" fold). Project headers inside sections are gone: each row names its project.
The cards with steps and buttons moved to the details page, so the list stays scannable. Wim asked
for everything in one pull request, so it also brings the ring to Projects (a segment per open
thread), the widget (drawn as a bitmap, since Glance can't draw arcs) and notifications (large icon
on alerts and pre-Android 16 progress; Live Updates keep their bar), a new 2×2 counts widget, an
Answer button first on waiting notifications, and a Sign in button straight on Sessions and
Projects. The widget now leaves out threads that waited over a day, like the app's fold.


## 2026-12-02: A thread with background work running counts as working

Wim saw a thread that was running a test sit under Earlier today. Its turn had ended while the test
ran in the background, so claude.ai called the thread and its session idle. Claude Code records
every change to its background tasks as a `background_tasks_changed` system event with the list of
tasks still running (an empty list once they finish). Clauder now reads the latest such event with
the steps and shows the session, and its thread, as Working while that list isn't empty. Raw data
only: no guessing from the text of replies. A session whose connection closed doesn't count, and
the 12-hour silence rule still turns a forgotten one idle.

## 2026-12-03: Use claude.ai's endpoints as Wim's endpoint map describes them

Wim mapped every `/v1/code` endpoint by following claude.ai's own traffic and a live dummy thread,
and asked Clauder to use them as literally as possible. So: the `anthropic-client-feature: ccr`
header; thread roots from the project timeline (`thread_roots_only=true`) instead of the older
sectioned thread list, with each bound session's `status_bucket`; the thread state from
`thread_status` first, by the map's table, so the session list no longer overrules it (only a worker
that requires action and background tasks still add to it); and the query strings the web app
itself sends. The live connection keeps the project streams open with `from=tail` instead of
reopening them every 15 seconds and skipping their first second, starts a read only on the five
status events (plus new messages, for project chat alerts), reconnects with backoff, and checks
with a full read every 3 minutes. The Test no longer tries `sessions/watch`, `notifications` and the
older `v1/sessions` events, which the map lists as not usable. The unread dot comes back, now straight
from `has_unread` and with no `mark_read` (Wim's choice on 3 Dec). Background tasks (2 Dec) stay:
the map doesn't cover a test run that outlives the turn.

## 2026-12-03: One sound per hand-over, remembered per thread

After 0.4.7 Wim got many needless alerts. Three causes: Ready for review now counts as waiting, and a
busy thread goes Working and back to Ready for review on every wake (a pull request event, a helper
that finished, a message from the coordinator), and each return sounded; every new reply in a
waiting thread changed its text and sounded again; and a notification that was posted anew (after a
working spell, or after it was swiped away) used the alerting channel without being marked silent.
The Claude app's own notifications are pushed by Anthropic's servers (FCM), so there is no
on-phone logic to copy, and the inbox endpoints it reads (`v1/code/notifications`, `/summary`,
`/mark_seen`) answer 404 for this account. So Clauder now keeps a small ledger per thread
(`AlertLedger`): a thread sounds when it first hands over to the person and again only after a real
new turn (2 minutes of work in one go), a new permission request, being resolved, or 6 hours. All
other posts are silent.

## 2026-12-03: Buttons and multi-select instead of swipes; Mark as read is back

Wim asked for Mark as read and Resolve as buttons on each row and on the Thread details page, with
a selection (Select all, and per section) to act on many threads at once. Swipes are gone: they were
hidden and did one thing. A long press now starts a selection, the usual Android pattern.
The endpoint map (3 Dec) said never to call `mark_read`. That rule is about Clauder calling it on
its own while it reads claude.ai, which would mark everything read. A button the person taps does
what opening the thread in the Claude app does, so `has_unread` stays honest. The Claude app's code
gives the real bodies: `thread_id` plus `last_read_message_id` for a thread ("thread read ack"),
`event_id` for a session. PR #79 had guessed them without the message id, which is likely why it
never seemed to work. Resolve already matched the app (`PATCH threads/{t}` with `resolved`). There
is no bulk endpoint, so a selection sends one call per thread.

## 2026-12-03: Notes tab, read by Claude through a project file

Wim asked for a third tab with notes to follow up on later, loose and per project, and for Claude
to read them if possible. The Claude app has three ways to hand text to Claude: post to the project
chat, a composer draft, and the project's files. Wim chose only the file, kept up to date by
Clauder on its own, without a tap. So each project with notes gets `clauder-notes.md` in its project
files, which every thread can read. Notes are stored in the backed-up DataStore; which file went up
last stays on the phone. Writing to claude.ai without a tap is fine here because it only ever
rewrites this one file, with the person's own notes, after they change them. Project memory was
ruled out: the phone can't reach it.

## 2026-12-03: Two alert channels, needs-action and FYI

Wim asked for a channel for replies that don't need him right away. Android channels live in the
app, so no endpoint is needed; the split follows claude.ai's own statuses. Needs you
(`thread_status` needs_input, an open decision) and Requires action (`worker_status`
requires_action) stay on "Waiting on you" with a sound. Ready for review (`status_bucket`
review_ready) and project chat replies go on a new low-importance "Updates" channel, which replaced
the project chat replies channel (Wim's choice, so there are two: urgent and FYI). Wim also wanted
the difference visible in the notification itself, so FYI ones keep the thread's title with "Ready
for review" in the header, a grey tint and no Answer button. Because a result now alerts quietly,
`AlertLedger` lets a wait that gets more urgent (a question after a result) sound again; before,
only a new permission did. A new reply while a thread is Ready for review shows up again on Updates,
decided by `last_reply_at`, the thread's own reply time.

## 2026-12-03: Statuses read literally, one notification channel per status

Wim found the app still mixed its own logic into the states and asked to use the endpoints
literally: the word Claude shows is the word Clauder shows, and each status gets its own
notification channel. So a status now comes from one field: a project thread from `thread_status`
plus its bound sessions' `status_bucket` on the thread root (for blocked, review_ready and failed,
which the thread status has no value for), a plain session from its `status_bucket` alone. Dropped:
Requires action (from `worker_status`), Paused (session `status`), Working from background tasks
(`background_tasks_changed`, added on 2 Dec in PR #84; claude.ai calls such a session idle, and so
does Clauder now), Working from a running worker or `thread_any_session_working`, and Needs you from
an open decision or `thread_waits_on_live_prompt`. A plain session that waits is "Needs input", the
Claude app's word in its session filter; a thread that waits is "Needs you", its thread chip.
The two alert channels of the entry above ("Waiting on you" and "Updates") and the progress channel
are replaced by Needs you, Needs input, Ready for review and Working, plus All sessions (summary),
Project chat, Pull requests and Live connection. Needs-action still looks different from FYI (tint,
title, Answer button).

## 2026-12-04: No unread state in Clauder; opening a thread marks it read

Wim asked to remove unread statuses from everything. The unread dot (thread rows, the details page,
project rows), the bold title of unread rows, the dot in the Tasks widget and the Mark as read
buttons (row, selection bar, details page) are gone. Instead, opening a thread's details page marks
it read on claude.ai with the same `mark_read` calls the Claude app sends when a thread is opened,
so nothing stays unread there either. `has_unread` is still read: it decides whether that call is
needed, keeps the thread list fresh when a thread is read in the Claude app, and still lets a
project chat alert go away once the chat is read.

## 2026-12-23: Starting with the phone is an option

After a phone restart (or an app update) Android drops Clauder's background reads, so nothing was
read or notified until the app was opened once (audit findings CL-04 and CL-52). Fixing that needs
the RECEIVE_BOOT_COMPLETED permission. Asked whether Clauder should start with the phone, Wim said:
make it an option. So Settings has a switch "Start with the phone" under claude.ai, off until turned
on. The permission is in the manifest either way (Android has no way to ask for it later); the
receiver that uses it is disabled in the manifest and only enabled while the switch is on. The
setting is backed up, so `ClauderApp` applies it to the receiver at every start. Starting the live
following straight from the restart is not attempted: Android 15 and later forbid starting a data
sync foreground service from there, so the first read comes from the normal background job.
