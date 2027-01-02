# Privacy policy

_Last updated: 2026-12-30_

Clauder shows the task lists of your own Claude Code sessions. It talks only to claude.ai, and
only after you sign in to claude.ai in Settings. It has no server of its own.

## What the app sends and receives

- **To claude.ai, only after you sign in there in Settings:** claude.ai's own sign-in page, shown
  in the app. Clauder keeps the sign-in cookie claude.ai sets (`sessionKey`) and the id of the
  claude.ai organization you last used (`lastActiveOrg`). While you stay signed in, Clauder sends
  them to claude.ai to read your projects active in the last 7 days and each one's thread list
  (titles, status, session ids), and the project chat of a project whose chat changed (its latest
  messages, to see whether Claude answered you). It also reads your Code sessions that are
  active, paused or failed, up to 100 (title, status, a one-line status, last activity) and, for up to 8 active ones whose activity
  changed, the session's latest events (up to 100), from which it keeps only the progress checklist
  and to-do list Claude last wrote, the question and the options (with what each leads to) of Claude's latest decision card, the start of
  Claude's latest reply, the model's name and, if a rate limit paused the
  session, when that ends; the rest of the events is read but not kept. From the lists it also
  keeps claude.ai's "not read yet" flags and how many decisions in a thread are still open. For the
  threads and sessions it shows (working or waiting) it also reads what each thread delivered (its
  outputs), only to find its pull request, the project's pull request list and claude.ai's GitHub lookup of
  each pull request they link to; it keeps each pull request's number, link, state, CI result, review result and whether it merges by itself. It does that when the app opens or
  refreshes and about every 15 minutes in the background (every minute while a
  project chat waits for Claude's answer), in the background at most once a minute. The thread list is shown in the
  app, in the widget and in notifications, and the start of Claude's reply in a project
  chat in an alert. The last thread list (titles, status, session ids) and, per project, the time
  and id of the latest messages it saw are saved on this phone, next to the sign-in, never backed
  up and deleted when you sign out; message text is not saved. The sessions list and each session's
  checklist, to-dos, question and its options, reply start, model, pause and the numbers of Claude's latest events are saved there too, the same way,
  and so are the pull requests. Nothing of it is sent anywhere.
  The **New issue** button on a project only links to GitHub: it opens github.com (or the GitHub
  app) with that repository's address. Clauder sends nothing to GitHub itself.
  When you tap **Check off**, Clauder also asks claude.ai to resolve that thread (the thread's
  id and project id, nothing else), the same as Resolve in the Claude app. **Put back** asks it to open
  that thread again, with the same ids. When you open a thread or session
  that claude.ai says is unread, it asks claude.ai to mark it read (for a project thread its id, its project id and the
  id of its newest message; for a plain session its id and the id of its newest event; nothing else), the same as opening it in the Claude app. To find that
  newest id it first reads the thread's latest messages or the session's latest event, which it doesn't keep. For a session row it
  first asks claude.ai which thread that session belongs to; reading the list asks the same, once, for each session that
  fits none of your threads, to leave out those of projects that aren't listed; a Code session outside any project is
  archived on claude.ai (its id, nothing else), the same as Archive in the Claude app. A read also asks for your
  organization list when no organization is stored yet, claude.ai refuses the stored one, or that one is empty; then it asks
  the others for their projects too. When you tap **Test**, it also sends them with requests for your organization list, your projects, a project's threads and chat
  messages, a project's pull request list, one thread's outputs, your sessions, one session's
  events, claude.ai's lookup of one public Clauder pull request
  and a few seconds of the live thread and session updates.
  The test report on screen holds only HTTP codes, field names, counts, status values, times,
  model names, the names of the tools a session called (which include the names of the connectors
  you set up), yes or no for what Clauder could read, organization capabilities and claude.ai's
  own error text, no titles or message text. The sign-in is a full login to your claude.ai account; it is sent
  only to claude.ai, never to anyone else. The organization id stays on this phone, next to the
  sign-in, and is not backed up. These are private claude.ai endpoints
  that Anthropic does not offer for other apps.
- **While Clauder is turned off** (the switch in its title bar or the Quick Settings tile) it reads nothing in the
  background and sends no notifications. It then only talks to claude.ai when you open it, refresh, or act on a thread.
- The app has no analytics, advertising or crash reporting.

## Permissions

- **Internet:** to reach claude.ai, after you sign in there. The sign-in page is claude.ai's own
  and loads what claude.ai puts on it (such as Google's sign-in).
- **Notifications** and **Live Updates:** to show each session's progress.
- **Foreground service (data sync):** while signed in to claude.ai and a session is working or
  waiting for you, Clauder listens on claude.ai's live update streams for those projects and
  sessions, reads claude.ai as soon as something changes (and otherwise every 15 seconds to 3 minutes, less often while the screen is off) and shows a
  quiet "Following Claude live" notification. It stops by itself once nothing works or waits, or
  when claude.ai can't be read for a while. It
  sends nothing new: the same reads as above, only more often.
- **Run at startup:** only used when you turn on "Start with the phone" in Settings (off until you
  do). Android then wakes Clauder after the phone restarts or the app updates, so it checks
  claude.ai again without being opened. Nothing new is sent: the same reads as above.
- **Ask to ignore battery optimisations:** only so Settings can show Android's own popup to let
  Clauder run in the background, which the live following above needs. Nothing is sent.

## Stored on the phone

Your theme and other choices in Clauder's settings are included in Android's own backup (to your Google
account, if you turned that on) and in a transfer to a new phone. The sessions you muted and whether Clauder is turned off stay on
this phone only. So does the claude.ai sign-in, encrypted with a key that never leaves this
phone's Android Keystore; the sign-in page's own cookies are cleared once it is copied. When
claude.ai no longer accepts that sign-in, Clauder notes that on this phone, asks you to sign in
again and stops reading claude.ai until you do. Which
threads last made a sound, when, and a short code of what their notification last said (not the
text itself) also stay on this phone only (so a thread doesn't alert twice for the same thing);
signing out deletes them. Earlier
versions also kept a Worker address and token, a Firebase token and the sessions the Worker sent,
and notes (with which notes file each project last got); this version deletes them from the phone
the first time it starts. The `NOTES.md` files earlier versions wrote to your projects' files on
claude.ai stay there until you delete them.

## Deleting your data

In Settings, under claude.ai, tap Sign out and confirm: the app deletes the claude.ai
sign-in, everything it read with it, its notifications and the list of sessions you muted, and takes the project
names off the app icon's shortcuts. To end that sign-in on claude.ai's side too, sign out of
claude.ai in a browser or the Claude app. Uninstalling the app removes
everything it stored on the phone.

Questions: open an issue in this repository.
