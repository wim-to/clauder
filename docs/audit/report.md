Full audit of Clauder, 2026-12-04. Areas: functional bugs, visual bugs, architecture, account and data security.

# Counts

| Severity | Found | Fixed | Open or proposal |
| --- | --- | --- | --- |
| Critical | 0 | 0 | 0 |
| High | 0 | 0 | 0 |
| Medium | 5 | 1 | 4 |
| Low | 7 | 1 | 6 |

# Findings

Details of each finding (what happens, how it is reached, evidence) are in `docs/audit/findings.md`.

| Id | Title | Severity | Evidence | Status | Note |
| --- | --- | --- | --- | --- | --- |
| CL-01 | A sign-in that claude.ai no longer accepts is never noticed: app stays "Connected" and shows old rows forever | Medium | CONFIRMED | **PROPOSAL** | see proposals |
| CL-02 | Live follow service polls every 15 s for hours on a stale "Working" snapshot (offline or expired sign-in) | Medium | CONFIRMED (code path) | **PROPOSAL** | see proposals |
| CL-03 | Notes upload silently overwrites a project's own `NOTES.md` | Medium | SUSPECTED | **FIXED** | Now stated in PRIVACY.md; whether to stop replacing is a proposal |
| CL-04 | Background job is not persisted: no background reads or notifications after a reboot until the app process starts again | Medium | SUSPECTED | **OPEN** | Suspected, needs a device |
| CL-05 | Note saves are unordered coroutines; an older text can be written last (and a delete can be undone) | Medium | SUSPECTED | **OPEN** | Suspected, needs a device |
| CL-06 | Pinned project shortcuts keep the previous account's project names after sign-out | Low | SUSPECTED | **OPEN** | Low: not fixed in this audit |
| CL-07 | Notification "Resolved" button does up to three 10-15 s network calls inside `goAsync` (ANR window about 10 s) | Low | SUSPECTED | **OPEN** | Low: not fixed in this audit |
| CL-08 | Notes of the old account are tried against the new account on every start; `device_state` (mute list, notes sync errors) survives sign-out | Low | CONFIRMED | **OPEN** | Low: not fixed in this audit |
| CL-09 | PRIVACY.md differs from the code on sessions read, stored decision options, and the notes file overwrite | Low | CONFIRMED | **FIXED** | PRIVACY.md corrected |
| CL-10 | Sign-in WebView restarts the login page on rotation; WebView is never destroyed; its HTTP cache is not cleared | Low | SUSPECTED | **OPEN** | Low: not fixed in this audit |
| CL-11 | An in-flight Resolve / Mark as read can save the old account's snapshot into a new sign-in | Low | SUSPECTED | **OPEN** | Low: not fixed in this audit |
| CL-12 | One failed project call can move the saved organization to another organization | Low | SUSPECTED | **OPEN** | Low: not fixed in this audit |

# Proposals

- **CL-01, a sign-in claude.ai no longer accepts is never noticed.** Settings keeps saying "Connected" and the Sessions list shows old rows. Proposed: on a 401 or 403, show "Sign in again" in Settings and on the Tasks screen, and stop the background reads.
- **CL-02, the live-follow service keeps reading every 15 seconds on a "Working" row that never changes** (offline, or the sign-in above). Proposed: stop following a row after a few failed reads in a row, or when it is older than an hour.
- **CL-03:** the notes upload replaces a project's own `NOTES.md`. Proposed: a file name of its own (for example `CLAUDER-NOTES.md`). A change to where Claude finds your notes, so yours to decide.

# Visual pass

68 emulator screenshots on `main`: light, dark, landscape, largest text, six languages. No Medium finding.

| id | what | severity | status |
| --- | --- | --- | --- |
| C1 | Delete-note dialog: the buttons' text colour on the dialog is 4.22:1, under the 4.5:1 bar (computed). | Low | OPEN |

The emulator run on `main` failed one step: at the largest text it looked for "Notifications", which now sits below the sign-in card. The screen is fine; the flow now checks the card. Not judged: signed-in lists with real threads and notes.

# Verified sound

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

# Residual risks

claude.ai's behaviour (cookie lifetime, file overwrite) and anything on a device could not be checked.

# Gates, baseline and final

| Gate | Baseline | Final |
| --- | --- | --- |
| Script tests | 36 pass | 36 pass (untouched) |
| Android tests and lint | green on main (CI) | CI on this pull request |
