# Audit scope: Clauder (Android, `to.wim.clauder`)

## In scope
- All source under `app/src/main` (Kotlin, manifest, res), unit tests in `app/src/test`, `scripts/` (python), `.github/workflows/*`, `docs/`, `PRIVACY.md`, `CLAUDE.md`.
- Local runs: `python3 -m unittest discover -s scripts/tests` only. No Gradle, no device, no emulator.
- Test data: the fixtures inside the unit tests (fake `sk-ant-sid01-abc` strings only).
- Git history (`git log -S/-G` for key-like strings).

## Out of scope (named, not contacted)
- `https://claude.ai` (sign-in page, `/api/organizations`, `/v1/code/...` private endpoints, `/v1/code/channels/{id}/files:*`, `/v1/filestore/fs/createFile`, event streams). The only network host the app uses.
- Anthropic's Claude app (`com.anthropic.claude`, only named in `<queries>` and as an intent target).
- Any host reachable from a link Claude attaches to a thread (pull requests on github.com etc.): opened in the browser on tap, never fetched by the app.
- GitHub Actions: `ci.yml`, `emulator.yml`, `release.yml`; secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` (referenced, values never seen); commented-out Play upload job with `PLAY_SERVICE_ACCOUNT_JSON`.
- Google Play listing and Play signing (the Play job is commented out).
- Old Worker / Firebase / GitHub-App setup from 2026-11-22 (removed from the app; `docs/decisions.md` still describes it as history). No Cloudflare, Firebase or google-services config exists in the tree.
- Real claude.ai accounts, cookies and keys.

## Second audit, 2026-12-21
Same scope, plus Gradle unit tests and lint, gitleaks on the full history and osv-scanner on the release dependencies. claude.ai was not contacted. No emulator or device.

## Third audit, 2026-12-23 (head 61995e2)
Same scope. Gradle unit tests and lint ran locally (Android SDK installed in the session). The screens were drawn to pictures with Robolectric and Roborazzi in a copy of the repository outside it (nothing of that was added here); `docs/audit/screens/` holds twelve of the 104 pictures. claude.ai was not contacted. No emulator or device.

## Fourth audit, 2026-12-29 (starts at head c8fd546)
Same scope, in rounds with new reviewers each time, until two rounds in a row find nothing Critical or High. Gradle unit tests and lint ran locally; screens were drawn in a copy outside the repository. claude.ai was not contacted. No emulator or device.
