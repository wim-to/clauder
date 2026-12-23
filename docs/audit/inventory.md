# Inventory

## Screens (Compose, single `MainActivity`, `ui/ClauderRoot.kt`)
Sessions (`TasksScreen`), Thread details (`ThreadScreen`), Projects (`ProjectsScreen`, project page with Library / Pull requests), Notes (`NotesScreen`), Note editor (`NoteScreen`), Settings (`SettingsScreen`, `ClaudeAiSection`), claude.ai sign-in (`ClaudeAiLoginScreen`, a WebView).

## Android components (manifest)
| Component | Exported | Guard |
|---|---|---|
| `MainActivity` (launcher, `singleTop`) | yes | none. Accepts actions `SESSIONS`, `ISSUES`, `PROJECT` (+ `project_id` string) from any app; only navigates |
| `links.OpenLinkActivity` | no | opens https claude.ai links in the Claude app, other https links via ACTION_VIEW; only reachable through Clauder's own immutable PendingIntents |
| `claudeai.ClaudeAiJob` (JobService) | no | `BIND_JOB_SERVICE`; periodic 15 min, not persisted |
| `claudeai.LiveSyncService` (FGS dataSync) | no | `startForegroundService` from the app only |
| `tasks.MuteReceiver`, `tasks.ResolveReceiver` | no | only via immutable PendingIntents with a `key` extra |
| `tile.ClauderTileService` | yes | `BIND_QUICK_SETTINGS_TILE` |
| `widget.TasksWidgetReceiver`, `widget.CountsWidgetReceiver` | yes | standard `APPWIDGET_UPDATE` (Glance) |
Permissions: INTERNET, POST_NOTIFICATIONS, POST_PROMOTED_NOTIFICATIONS, FOREGROUND_SERVICE, FOREGROUND_SERVICE_DATA_SYNC, REQUEST_IGNORE_BATTERY_OPTIMIZATIONS. This equals the PRIVACY.md list. `allowBackup=true` with `dataExtractionRules` (cloud and device transfer both include only `datastore/backed_up_settings.preferences_pb`). No network security config; cleartext is off by default at targetSdk 37. No `usesCleartextTraffic`.
PendingIntents: all `FLAG_IMMUTABLE`.

## Outbound requests (all in `claudeai/ClaudeAiClient.kt`, `HttpURLConnection`, redirects off, UA `Clauder/<ver> (Android)`)
Only host: `claude.ai`. Cookie `sessionKey=<key>` plus `Anthropic-*` headers and `X-Organization-Uuid`.
GET `api/organizations`; `v1/code/channels?scope=joined...`; `v1/code/channels/{id}/timeline` (roots and chat); `.../threads?limit` (Test only); `.../threads/{tid}` (GET messages, PATCH resolve); `.../threads/{tid}/outputs`; `.../pull_requests`; `.../messages/stream?from=tail` (SSE); `v1/code/sessions`; `.../sessions/{id}`; `.../events`; `.../events/stream` (SSE); `v1/code/github/pull-request?repo=&number=`.
POST `.../channels/{id}/mark_read`; `.../sessions/{id}/mark_read`; `.../sessions/{id}/archive`; `.../channels/{id}/files:beginUpload`; `.../files:write`; `v1/filestore/fs/createFile` (Bearer upload token instead of the cookie, multipart with `NOTES.md`).
All ids are `URLEncoder`-encoded before they enter a path.

## Stored data
| Store | Content | Backed up | Read/write |
|---|---|---|---|
| DataStore `claude_ai_login` | AES-GCM sealed `sessionKey` (Keystore key `claude_ai_login`, no auth required), org uuid, last thread snapshot (titles, statuses, steps, decision options, reply starts, PR info, output links), chat watches (marks only), alert marks | no | `ClaudeAiLogin` only; wiped on sign-out |
| DataStore `device_state` | muted keys, `notes_sync` (fingerprints and last error text per project) | no | `SettingsStore`; NOT wiped on sign-out |
| DataStore `backed_up_settings` | theme, dynamic color, summary notification, waiting alerts, **notes** (text, project id, project name) | yes (Google backup and device transfer) | `SettingsStore`; NOT wiped on sign-out (by decision #106) |
| WebView data dir `app_webview` | cookies/localStorage of the sign-in page | no (not in rules) | cleared by `forgetWebLogin()` (cookies + WebStorage; HTTP cache not cleared) |
| In memory | `ClaudeAiSync` snapshot, `LiveSyncService` client holding the key | n/a | |
| Launcher | dynamic + user-pinned shortcuts with project names | n/a | `AppShortcuts` |

## Env vars / secrets
None read by the app. Build: `keystore.properties` (release signing, written by the release workflow), `-PappVersionName/-PappVersionCode`. CI: the four `ANDROID_KEY*` secrets.

## Third audit, 2026-12-23
Unchanged since the second audit except: `claudeai/BoundedText.kt` (new, caps what is read from claude.ai), `scripts/tests/test_workflows.py` (new, checks on the workflow files). Screens: Sessions, Projects, a project's page (Threads, Library, PRs), a thread's page, Settings, the claude.ai sign-in page (WebView). Other surfaces: two Glance widgets, a Quick Settings tile, notifications with Mute and Resolved buttons, pinned shortcuts. Outbound: claude.ai only (HTTPS, redirects off). Untrusted input: everything claude.ai answers (titles, replies, links, decision cards, event streams), the WebView's page, notification button intents (not exported), `clauder://` launch intents from shortcuts, pull requests to the workflows.
