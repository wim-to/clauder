# Clauder

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22to.wim.clauder%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fwim-to%2Fclauder%22%2C%22author%22%3A%22wim-to%22%2C%22name%22%3A%22Clauder%22%7D"><img src="docs/images/badge_obtainium.png" alt="Get it on Obtainium" height="48"></a>

An Android companion for Claude. Clauder shows the task list of every running Claude Code
session as a Live Update notification: the session's title, "6/8 tasks", a progress bar with one
segment per task, and the task Claude is on now. When Claude stops and waits for you, the
notification says so; when every task is done it shows "Done" and goes away a few minutes later.
Tap it to open the session on claude.ai.

- Built on Android 12+, Kotlin, Jetpack Compose and Material 3, in Claude-like warm colours.
- The phone reads everything from claude.ai itself, after you sign in there in the app. There is
  no server of its own and nothing to install in your cloud environments.
- CI on every pull request, one-click signed releases on GitHub. Rules for Claude Code sessions
  are in [`CLAUDE.md`](CLAUDE.md).
- Free and open source under the [MIT licence](LICENSE). See [Licence](#licence).

## Setting up on your phone

1. Install the APK (see below) and open Clauder.
2. **Settings → claude.ai:** tap **Connect to claude.ai** and sign in on claude.ai's own page.
3. **Notifications:** tap **Allow**.

Your project threads and Code sessions that are working or waiting for you then show up in
Clauder's list, in the widget and as notifications.

To save battery or not be disturbed, turn Clauder off with the switch in its title bar or with its Quick
Settings tile. It then stops checking in the background and sends no notifications until you turn it on again.

---

## Installing the app on your phone

### From a GitHub Release (the normal way)
1. On your phone, open the repository on GitHub and tap **Releases** (or go to `…/releases/latest`).
2. Under **Assets**, tap `<app>-<version>.apk` to download it.
3. Open the downloaded file. The first time, Android asks you to allow installing apps from your
   browser ("Install unknown apps"). Allow it, go back, and tap **Install**.
4. Updates: install the newer APK the same way. Your data is kept.

### Testing a pull request
Every pull request builds a **debug APK**:
1. Open the pull request → **Checks** → **CI** → scroll to **Artifacts**.
2. Download `<app>-<version>-debug.apk` and install it like above.

For a change that is hard to judge from unit tests (a gesture, a screen that must survive
turning the phone), the **Emulator tests** run the app on an Android emulator and keep a
screenshot of every step. They only run when started: **Actions → Emulator tests → Run
workflow**, pick the pull request's branch (or ask Claude to start them). The screenshots are on
the branch `emulator-results/<branch>`, linked as "Results" in the run's summary.

The debug app installs **next to** the released app (it has its own ID ending in `.debug` and
its own data), so you will see two icons with the same name. Uninstall the debug one when you're
done testing.

---

## Using this template

Work through this list once for every new app. You can ask Claude Code to do steps 2–4
(for example: *"Rename this app to Plant Diary with package com.yourname.plantdiary and replace
the icon with a green leaf"*). Steps 5–7 involve secrets and must be done by you.

- [ ] **1. Create the repository.** On GitHub, open this template → **Use this template** →
      **Create a new repository**.
- [ ] **2. Rename the package / application ID.** Choose a unique ID you will never change
      again, e.g. `com.yourname.plantdiary` (lowercase letters, digits, dots).
  - In `app/build.gradle.kts`, change `val appId = "com.example.template"`.
  - Move the folders `app/src/main/kotlin/com/example/template` and
    `app/src/test/kotlin/com/example/template` to match the new ID, and update the `package`
    and `import com.example.template…` lines in the `.kt` files.
  - In `settings.gradle.kts`, change `rootProject.name` (used in the APK file name).
  - In `.github/workflows/release.yml`, change `PACKAGE_NAME` in the (commented-out) Play job.
- [ ] **3. Rename the app.** Change `app_name` in `app/src/main/res/values/strings.xml` and in
      every `values-xx/strings.xml`. Update the title of this README.
- [ ] **4. Replace the icon.** The icon is a vector in
      `app/src/main/res/drawable/ic_launcher_foreground.xml` with a plain white background in
      `res/drawable/ic_launcher_background.xml`. Follow the icon rules in `docs/design.md`. In Android Studio: right-click `res` →
      **New → Image Asset**. Keep the important part inside the centre 66 dp of the 108 dp canvas.
- [ ] **5. Create a signing key and add the four secrets.** See [Signing key](#signing-key) below.
- [ ] **6. Apply the GitHub settings.** See [GitHub settings](#github-settings).
- [ ] **7. Make the first release.** See [Making a release](#making-a-release).
- [ ] **8. Back up the keystore and passwords.** See [Backing up the key](#backing-up-the-key).
      **If you lose them, the app can never be updated again**: phones only accept updates
      signed with the same key.
- [ ] **9. Update `PRIVACY.md`, `docs/architecture.md`** and the top of this README for your app.
- [x] **10. Choose a licence.** See [Licence](#licence): MIT.

### Signing key

Releases are signed with your own key, stored as four **secrets** on GitHub. You need a
computer with Java once (any JDK, or Android Studio, which includes one).

**Create the keystore.** Pick a strong password and use it for both prompts (with a PKCS12
keystore, the key password *is* the keystore password).

macOS / Linux (Terminal):
```sh
keytool -genkeypair -v -keystore upload.jks -storetype PKCS12 \
  -alias upload -keyalg RSA -keysize 4096 -validity 10000
```
Windows (PowerShell). If `keytool` is not found, use Android Studio's copy:
`& "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe"` instead of `keytool`.
```powershell
keytool -genkeypair -v -keystore upload.jks -storetype PKCS12 `
  -alias upload -keyalg RSA -keysize 4096 -validity 10000
```
It asks for your name etc. Any values are fine; they are visible in the APK's certificate.

**Encode it as base64** (this copies it to the clipboard):

| System | Command |
|---|---|
| Windows (PowerShell) | `[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\upload.jks")) \| Set-Clipboard` |
| macOS | `base64 -i upload.jks \| pbcopy` |
| Linux | `base64 -w 0 upload.jks \| xclip -selection clipboard` (or `base64 -w 0 upload.jks > upload.b64` and copy the file's content) |

**Limit the key to `main`.** In the repository: **Settings → Environments → New environment**, named
`release`. Under **Deployment branches and tags** choose **Selected branches and tags** and add the
branch `main`, nothing else. Do this before adding the key.

**Add the secrets.** The key itself goes in that environment: **Settings → Environments → release →
Add environment secret**. Never add it as a repository secret, because every branch can read those.
The other three go in **Settings → Secrets and variables → Actions → New repository secret**; they
are useless without the key.

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` (environment) | the base64 text from the clipboard |
| `ANDROID_KEYSTORE_PASSWORD` | the keystore password |
| `ANDROID_KEY_ALIAS` | `upload` (the `-alias` you used) |
| `ANDROID_KEY_PASSWORD` | the key password (same as the keystore password for PKCS12) |

Or with the GitHub CLI: `gh secret set ANDROID_KEYSTORE_BASE64 --env release < upload.b64`, and
`gh secret set ANDROID_KEYSTORE_PASSWORD` (it prompts for the value), and so on.

The release workflow is forgiving about copy/paste mistakes in the base64 secret (line breaks,
quotes, missing `=` and so on). If something is still wrong, the run explains what without showing
the secret. It also checks the passwords and alias before building.

### Backing up the key

Store **`upload.jks` and both passwords** in at least two safe places, e.g. a password manager
(as an attachment) and an encrypted USB stick. Do **not** put them in the repository, email or
chat. GitHub secrets cannot be read back, so they are not a backup. Then delete `upload.b64` and
any other copies on your computer that aren't backups.

### Making a release

1. Make sure `main` contains what you want to release and CI is green. The release checks this once and
   stops within a minute if CI on that commit is still running or failed: run it again once CI is green.
2. **Actions → Release → Run workflow**, branch `main`, choose:
   - `patch` (1.2.**3**): fixes, small changes
   - `minor` (1.**3**.0): new features
   - `major` (**2**.0.0): big changes
   - `none`: only build a downloadable APK (no version, no release)
3. When it finishes, the new release (with the APK) is on the **Releases** page.

The first `patch`/`minor`/`major` release becomes `0.0.1` / `0.1.0` / `1.0.0`.
GitHub refuses a run on any other branch than `main`, also with `none`, and pushing a tag does nothing.

The workflow **refuses** to publish when you're not on `main`, when the tag already exists, when the
version would not be higher than the last one, or when nothing changed since the last release.

Each release also includes `<app>-<version>-mapping.txt`. You need it to read crash stack traces
from release builds (see [`docs/testing.md`](docs/testing.md)).

**Version numbers:** a release `X.Y.Z` gets `versionCode = X*10000 + Y*100 + Z` (so `Y` and `Z`
must stay below 100). All other builds are named after `git describe`, e.g. `1.2.0-3-gabc1234`
(3 commits after 1.2.0), or `0.0.0-dev` without tags, so they never look like a release.

### Google Play (optional)

`release.yml` contains a commented-out `play-internal` job that builds an AAB and uploads it to the
**internal testing** track. To use it:
1. Create the app in the [Play Console](https://play.google.com/console) with the same
   application ID, and upload the first AAB by hand (`./gradlew bundleRelease` with the signing
   setup), as Play requires. Opt in to Play App Signing, using your key as the *upload key*.
2. In Google Cloud, create a service account, create a JSON key for it, and in the Play Console
   (**Users and permissions**) invite its e-mail with the "Release to testing tracks" permission.
3. Add the JSON as the repository secret `PLAY_SERVICE_ACCOUNT_JSON`.
4. Set `PACKAGE_NAME` in the job and uncomment it. It runs after every published release.

### Licence

Clauder is free and open-source software under the [MIT licence](LICENSE): anyone may use, copy,
change and share the code, also commercially, as long as they keep the copyright notice and the
licence text. It comes without any warranty.

The app uses AndroidX, Jetpack Compose, Glance and DataStore (Apache-2.0) and icons drawn after
Google's Material Symbols (Apache-2.0); those keep their own licences. Clauder is an unofficial
app and is not made or endorsed by Anthropic; "Claude" is Anthropic's trademark.

### GitHub settings

Apply these once per repository (**Settings**):

1. **General → Template repository**: tick it, but only for the template itself, not for apps made from it.
2. **General → Pull Requests**: allow **squash merging** (you may untick merge commits and
   rebase merging) and tick **Automatically delete head branches**.
3. **Branches → Add branch ruleset** (or classic *branch protection rule*) for `main`:
   - Require a pull request before merging.
   - Require status checks to pass → add **`Test, lint and build`** (the CI job; it appears in the
     list after CI has run once).
   - Block force pushes.

   Don't add **Android emulator** as a required check: it only runs when started by hand, so
   every other pull request would wait for it forever.

   ⚠️ Branch protection/rulesets on **private** repositories need **GitHub Pro** (or Team).
   On a free account they work only for **public** repositories. Without it, CI still runs and
   shows ✅/❌ on every pull request, but GitHub won't *stop* you merging a red one, so only
   merge when the checks are green.

4. **Rules → Rulesets → New tag ruleset** for `v*`: restrict updates and deletions and block force
   pushes, so a released version can never be moved to other code. Don't restrict creations: the
   Release workflow makes the tag itself.
5. **Environments → `release`**, limited to `main`: see [Signing key](#signing-key).

The first three settings with the [GitHub CLI](https://cli.github.com/) (replace `OWNER/REPO`):
```sh
gh repo edit OWNER/REPO --template            # template repository only
gh repo edit OWNER/REPO --enable-squash-merge --delete-branch-on-merge
gh api -X PUT repos/OWNER/REPO/branches/main/protection --input - <<'JSON'
{
  "required_status_checks": { "strict": true, "contexts": ["Test, lint and build"] },
  "enforce_admins": false,
  "required_pull_request_reviews": { "required_approving_review_count": 0 },
  "restrictions": null,
  "allow_force_pushes": false,
  "allow_deletions": false
}
JSON
```

---

## For developers

Requirements: JDK 21 and the Android SDK (or Android Studio). Common commands:

```sh
./gradlew testDebugUnitTest lintDebug                 # what every change must pass (CI builds the APKs)
./gradlew assembleRelease                              # minified release build (unsigned without keystore.properties)
python3 -m unittest discover -s scripts/tests          # tests for the scripts
bash scripts/emulator-flows.sh                         # emulator tests, with one emulator running (docs/testing.md)
./gradlew installDebug                                 # install on a connected phone/emulator
```

Docs: [`docs/architecture.md`](docs/architecture.md) · [`docs/testing.md`](docs/testing.md) ·
[`docs/decisions.md`](docs/decisions.md) · [`PRIVACY.md`](PRIVACY.md)
