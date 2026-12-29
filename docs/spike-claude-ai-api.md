# Spike: claude.ai's private API for project threads

_2026-11-23, from Claude for Android 1.261120.19 (decompiled with jadx). Not a public API: it can change with any Claude update._

The Claude Android app reads every project thread's state, including threads without hooks and
threads resolved by hand, from private claude.ai endpoints. Clauder's Settings → claude.ai → Test
calls them and reports what comes back (`claudeai/Probe.kt`).

## Sign-in

- Base URL `https://claude.ai/` (the `v1/code/...` calls sit at the site root, not under `/api/`;
  `/api/` gave 404 on every call in the first live test, 0.3.2). Signed with the claude.ai `sessionKey` cookie (the same
  login as the website; the app also knows `sessionKeyV2`, `sessionKeyV3`, `lastActiveOrg`). The
  app gets it from a claude.ai sign-in page in a WebView and reads it with `CookieManager`.
- Every call also carries the headers the app's sessions client adds: `X-Organization-Uuid`
  (the account's organization), `Anthropic-Version: 2023-06-01` and
  `Anthropic-Beta: ccr-byoc-2025-07-29`. Clauder takes the organization from the `lastActiveOrg`
  cookie the sign-in page sets, or else the first one in `GET api/organizations` (the web app's
  own endpoint, which does sit under `/api/`). The 0.3.3 test found 2 organizations and got
  400 `invalid_request_error` on channels (sent without `scope`) and 404 on the rest, so the Test
  now sends `scope=joined` and tries each organization until channels answers.
- The cookie is a full account login. Signing out of claude.ai ends it.
- From a server (this container) every call gets Cloudflare's bot check (HTTP 403,
  `cf-mitigated: challenge`). We don't try to get past it, so the calls run on the phone.

## Endpoints

| Call | Returns |
| --- | --- |
| `GET v1/code/channels` (`scope=joined`, as the app always sends; `cursor`, `limit`, `include_members`, `include_archived`, `include_needs_attention_thread_count`, `template`) | `data[]` projects (`id`, `name`, `has_working_session`, `needs_attention_thread_count`, `last_activity_at`, `has_unread`, …), `next_cursor` |
| `GET v1/code/channels/{id}/threads` (`status`, `cursor`, `limit`) | `sections[]`: `status`, `count`, `data[]` thread roots, `next_cursor` |
| `GET v1/code/channels/{id}/timeline` (`limit`, `cursor`, `thread_roots_only`, `bound_only`, `include_thread_progress_rows`, …) | the project chat: `data[]` messages, `next_cursor`, `draft`, `linked_sessions` |
| `GET v1/code/channels/{id}/messages/stream` (SSE; `scope` = `channel`, `timeline` or `thread`; `thread_id`, `from_id`, `from=tail`, `thread_progress_rows=1`) | live events, below |
| `GET v1/code/sessions/watch` (SSE; `resume_token`, `session_ids`, `tags`, `include_trigger_sessions`) | session records (`SessionV2`) and deletes (`id`) |
| `GET v1/code/sessions` (`cursor`, `limit`, `statuses`, `tags`) | `data[]` sessions, `next_cursor`, `resume_token` |
| `GET v1/code/notifications/summary` | `unseen_count`, `newest_cursor` |
| `GET v1/code/notifications` (`cursor`, `limit`) | `data[]` (`kind`, `notif_type`, `channel_id`, `thread_id`, `session_id`, `read`, `seen`, `preview`, `digest_counts` = `waiting`, `finished`) |

**Message / thread root** (`ChannelMessageWire`): `id`, `thread_root_id`, `in_timeline`,
`author_account_id`, `author_agent_id`, `author_session_id`, `body`, `server_notice`,
`created_at`, `edited_at`, `reply_count`, `last_reply_at`, `bound_sessions[]` (`id`, `status`,
`title`, `machine_state`, `device_route`, `purpose`, `created_at`), `has_unread`,
`thread_status`, `thread_waits_on_live_prompt`, `thread_preview`, `resolved_at`, `display_name`,
`attached_outputs`, `card_state`, and more.

**Stream events** (`scope=channel`): `channel_message`, `channel_message_updated`,
`channel_message_reactions`, `thread_starting`, `thread_session_bound`, `thread_resolved`
(`thread_root_id`, `resolved_at`), `thread_deleted`, `session_activity` (`session_id`, `working`,
`ended` = `done`/`failed`, `reason`, `thread_root_id`, `turn_started_at`), `session_requires_action`
(`pending_actions`), `session_recent_tools`, `session_rate_limit`, `session_partial_reply`,
`session_model_started`, `member_presence`.

**Session** (`SessionV2`): `status` (`pending`, `requires_action`, `running`, `idle`, `archived`),
`status_bucket` (`blocked`, `review_ready`, `working`, `completed`, `failed`), `worker_status`,
`connection_status`, `post_turn_summary` (`status_category`, `needs_action`, `recent_action`,
`description`), `title`, `last_event_at`, `unread`.

## States

`thread_status` is one of `working`, `needs_input`, `idle`, `resolved`, `failed`, `archived`.

| Clauder | claude.ai |
| --- | --- |
| Working | `working`, or `session_activity.working` |
| Waiting for you | `needs_input`, `thread_waits_on_live_prompt`, or `session_requires_action` |
| Done | `resolved` / `thread_resolved` (also a resolve by hand) |
| Failed (under Waiting on you) | `failed`, or `session_activity.ended = failed` |
| Inactive | `idle` |
| Gone | `thread_deleted`, `archived` |

A project chat reply from Claude: a timeline message with `author_session_id` or
`author_agent_id`, newer than the person's last message (`author_account_id`).

## Still to confirm live (the Test report)

- Whether claude.ai accepts the cookie and headers from Clauder's own client (the 0.3.2 test used
  the wrong base, `/api/`, and no headers: 404 everywhere).
- How `status` is written on the threads call; the `sessions/watch` event names.
- Whether `bound_sessions[].id` is the session id the hooks send (the key to merge both sources).
- How long a `sessionKey` lives; whether Google sign-in works in the WebView.

## Sessions, events and pull requests (December 2026)

Wim removed the hooks from his cloud environments and deleted the GitHub App, and chose claude.ai
on the phone as Clauder's only source. The Claude app 1.261120.19 also lists these paths (found as
strings; their exact queries are not known yet), and the Test in Settings now tries them:

- `v1/code/sessions?limit=` and `v1/code/sessions/{id}`: every Code session, project threads and
  plain sessions alike.
- `v1/code/sessions/{id}/events?limit=`, `v1/code/sessions/{id}/events/stream` and the older
  `v1/sessions/{id}/events`: a session's transcript. If it carries tool calls, the progress
  checklist (`update_progress_checklist`) and tasks (`TaskCreate`, `TaskUpdate`) can be read from it,
  which is what the hooks gave.
- `v1/code/github/pull-request`: claude.ai's own GitHub lookup for one pull request, which could
  replace the GitHub App for CI and review results. The Test asks for Clauder's own public PR #63.

The report shows only HTTP codes, field names, event types, tool names and status values, plus
claude.ai's own error text, which names a missing or wrong query field.

## Every stable endpoint, and which Clauder uses (2 December 2026)

Wim asked to use every stable claude.ai endpoint. The Claude app 1.261120.19 lists about 120 paths
under `v1/code/`. "Stable" here means plain JSON or event-stream REST paths the app itself calls, not
the protobuf `v1/code/rpc` service (which is where pinning lives). Wim picked:

- **Pull requests:** `v1/code/channels/{id}/pull_requests` and `v1/code/github/pull-request`, for the
  PR chip, CI and merge alerts.
- **Live streams:** `v1/code/channels/{id}/messages/stream` and `v1/code/sessions/{id}/events/stream`
  while following live, so a change shows within seconds.
- **Outputs:** `v1/code/channels/{id}/threads/{id}/outputs`, for the links a thread delivered.
- **Archive:** `POST v1/code/sessions/{id}/archive` with `{}` when a plain session (no thread) is
  marked resolved; the body is guessed, and a refusal still hides it on the phone.
- **Notifications:** `v1/code/notifications` (and `notifications/mark_seen`) only in the Test first,
  since `notifications/summary` answered 404 in November.

Already used before: channels, threads, timeline, thread PATCH (resolve), sessions, session,
session events, `mark_read` for sessions and channels. Not used, by choice: answering decision cards
(`decisions/{id}/choose`), project usage, sending messages or reactions, file writes, the password
manager and vault, browser sign-ins, triggers, GitHub write actions (auto-merge, reviews, ready for
review) and anything under `v1/code/rpc`. The pull request list's and the outputs' answer shapes are
not confirmed yet; the Test reports their field names and what Clauder reads from them.
