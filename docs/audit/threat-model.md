# Threat model: Clauder (2026-12-23)

## Worth attacking
- The claude.ai sign-in (`sessionKey` cookie): whoever has it has the whole claude.ai account. Kept sealed with a key in the Android Keystore, in a file that is never backed up.
- What the account's projects, threads and sessions say (titles, replies, questions), kept in a snapshot on the phone and shown in notifications, widgets and a tile.
- The actions the phone can take on claude.ai: resolve a thread, mark as read.
- The release signing key (GitHub secrets) and what the workflows publish.

## Who could attack
- Someone holding the locked phone: sees notifications, could press their buttons.
- Content inside the account: a title, reply or link that Claude wrote from something it read (a web page, an issue), or that another member of a shared project wrote.
- Another app on the phone: intents to exported parts, reading files.
- The network between phone and claude.ai, or an answer of unusual size or shape.
- Someone opening a pull request from a fork, or a changed third-party action.

## Boundaries and what was found
| Boundary | Result |
| --- | --- |
| Sign-in stored on the phone | Sound: sealed, own file, not in backup, cleared on sign-out |
| WebView sign-in page | Sound: only claude.ai's cookie is read, page and cache cleared after; no JavaScript bridge. The page loads what claude.ai embeds (now said in PRIVACY.md, CL-51) |
| Answers from claude.ai | CL-33 (an exception in a read stopped the app), CL-49 (no size limit): fixed |
| Links Claude attaches | CL-46 (a title could name one site and lead to another): fixed, the site is shown |
| Notification buttons on a locked phone | CL-45 (Resolved worked without unlocking): fixed |
| Exported components, intents | Sound: receivers not exported, launch intents carry only ids that are looked up |
| Other apps reading files | Sound: app-private storage, no content provider |
| Pull requests from forks | CL-47 (a fork could skip tests with a branch name): fixed. No `pull_request_target` |
| Third-party actions, release job | CL-48: pinned to tags, not commits. Open, proposal |
| Dependencies | Not scanned this round (no osv-scanner); the second audit's scan was clean. No Gradle dependency verification (CL-60, open) |
