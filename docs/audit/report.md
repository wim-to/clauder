Full audit of Clauder, 2026-12-23 (the third; earlier ones on 2026-12-04 and 2026-12-21). Areas: functional bugs, sync and account separation, screens and notifications, architecture, security, performance. One round, with fresh reviewers who read the code before the earlier findings.

# Counts

| Severity | Found | Fixed | Open |
| --- | --- | --- | --- |
| Critical | 0 | 0 | 0 |
| High | 0 | 0 | 0 |
| Medium | 14 | 13 | 1 (proposal) |
| Low | 26 | 12 | 14 |

The findings are CL-29 to CL-68 in `docs/audit/findings.md`, each with its status.

# Compared with the earlier audits

The fixes of the second audit held: a refused sign-in is noticed, accounts stay apart, a read that fails loses nothing. This round found nothing in those areas. What it found is mostly at the edges of notifications and live following: an alert that should sound again and didn't, a summary that kept an old count, steps that vanished in long sessions. One earlier rule was loosened on purpose: live following used to stop after 5 reads without an answer (about a minute); it now also needs the last answer to be 10 minutes old, so a tunnel or a lift no longer ends it.

# Proposals (not done, the owner decides)

- **CL-52 (was CL-04): reads after a phone restart.** Done after the audit as an option: Settings → claude.ai → "Start with the phone" (off until turned on), with the Android permission it needs (run at startup).
- **CL-48: pin the actions in the workflows to a commit** instead of a version tag, the release job first, and take the write permission from the emulator workflow if it isn't needed. Dependabot can keep the pins up to date.
- **CL-53: one way of counting "waiting".** Done in a follow-up pull request (`docs/decisions.md`, 2026-12-23).
- **CL-63: remove unused code.** Done in a follow-up pull request: the old Tasks screen layout and the segment bar, with the 13 tests that only tested them.

# Verified sound

- The sign-in: sealed with a Keystore key, in a file outside the backup, removed on sign-out; the sign-in page has no JavaScript bridge and its cookies and cache are cleared.
- Account separation: a read that ends after a sign-out or sign-in is dropped; notifications, shortcuts, widget and tile are cleared.
- Network: claude.ai only, HTTPS, redirects not followed, no other host.
- Components: receivers and services are not exported; launch intents carry ids that are looked up, not content.
- Text: every string exists in en, nl, fr, de, es and it; nothing hard-coded.
- Workflows: no `pull_request_target`; secrets only in the release job.
- Screens: 104 pictures (phone light and dark, font scale 2, Dutch, tablet) of Sessions, Projects, a project's page, a thread's page and Settings. Empty, loading, failed, signed-out and sign-in-again states, the decision card, the checklist, dark colours and contrast looked right.

# Residual risks

- Nothing was tried on a phone: the lock screen behaviour of the Resolved button, a restart, rotation, Android 16's Live Updates.
- claude.ai itself was not contacted, so what its private endpoints really send (stream replays, offsets in times, several organizations) is read from the code and the tests' samples.
- The widgets, dialogs and sheets were not drawn.
- Semgrep, gitleaks and osv-scanner did not run this round (blocked or not installed); zizmor did. The second audit's gitleaks and osv-scanner runs were clean.

# Gate

| Gate | Before | After |
| --- | --- | --- |
| Unit tests | 305, 0 failed | 321, 0 failed |
| Lint (debug) | 0 errors, 14 warnings | 0 errors, 14 warnings |
| Python script tests | 36, 0 failed | 38, 0 failed |

---

# Second audit, 2026-12-21

Full audit of Clauder, 2026-12-21 (the second; the first was on 2026-12-04). Areas: functional bugs, sync and account separation, visual and usability, architecture, security, performance.

# Counts

| Severity | Found | Fixed | Open |
| --- | --- | --- | --- |
| Critical | 0 | 0 | 0 |
| High | 1 | 1 | 0 |
| Medium | 7 | 7 | 0 |
| Low | 8 | 8 | 0 |

New findings CL-13 to CL-28 are all **FIXED**; `docs/audit/findings.md` lists them.

# The first audit's open findings

| Id | Status now |
| --- | --- |
| CL-04 No background reads after a restart of the phone until Clauder is opened | OPEN, proposal below |
| CL-05 Note saves out of order | Gone: notes were removed |
| CL-06, CL-07, CL-08, CL-11, CL-12 | FIXED |
| CL-10 Sign-in page | Mostly FIXED: the page is closed for good and its cache cleared. Turning the phone still reloads it |

# Proposals (not done)

- **CL-04:** reading in the background right after a phone restart needs one more Android permission (run at startup). Opening Clauder once does the same.
- **Several organizations:** Clauder follows the organization last used on claude.ai. A choice in Settings would be a new feature.
- **Limits:** 20 projects, 200 threads per project and 100 sessions per read. More would need paging through claude.ai's lists.

# Verified sound

- gitleaks on all 214 commits: no secrets. osv-scanner on the 135 release libraries: nothing known applies.
- The sign-in goes only to `https://claude.ai`, redirects are off, it is encrypted with a Keystore key and left out of backups. Mutes and what was read are not backed up either.
- The live connection of an earlier account closes when the account changes.
- Links from claude.ai open only as https; the open-link activity is not exported; every PendingIntent is immutable.
- All texts exist in the six languages with the same placeholders; no unused texts.
- An independent review of all changes found no High or Medium problems; its three Low points are fixed.

# Not checked

No phone or emulator was used, so the screens were checked in code, not in pictures. claude.ai itself was not called.

# Gate

| | Before | After |
| --- | --- | --- |
| Unit tests | 289 passed | 305 passed |
| Lint | 0 errors, 14 warnings | 0 errors, 14 warnings |
