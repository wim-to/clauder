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
