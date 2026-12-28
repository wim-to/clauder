# Testing

## Automatic (CI, on every pull request and push to `main`)

**Pull requests from a Claude session** (branch `claude/…` in this repository, never a fork's) skip the tests and lint and only
build, because the session ran them before opening the pull request (`CLAUDE.md`). They run on
every push to `main`, on Dependabot's and on other pull requests. The release workflow doesn't run
them again: it checks that CI passed on the commit it releases.

| Check | Command | Catches |
|---|---|---|
| Script tests | `python3 -m unittest discover -s scripts/tests` | Version maths, keystore-secret decoding, the emulator tests' screen reader, that a fork can't skip the checks |
| Unit tests | `./gradlew testDebugUnitTest` | Logic bugs in plain-Kotlin classes (`app/src/test/`) |
| Lint | `./gradlew lintDebug` | Android API misuse, missing translations, accessibility, hard-coded text, … (errors fail the build) |
| Debug build | `./gradlew assembleDebug` | Compile errors; produces the APK to test on the phone |
| Release build | `./gradlew assembleRelease` | Problems caused by R8 minification / resource shrinking |
| Emulator tests (by hand only) | `scripts/emulator-flows.sh` (own workflow, see below) | The real app on an Android emulator: it opens, checking off, filters and details with made-up threads, settings, rotation, dark mode, largest text, Dutch, no crash |

Reports (test results, lint HTML) are attached to every CI run as the `reports` artifact, also
when the run fails.

Run all of it locally before pushing:
```sh
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
python3 -m unittest discover -s scripts/tests
```

### Writing unit tests
- Every logic change gets a test. Put logic in plain Kotlin classes (no Android types) and test
  them with JUnit in `app/src/test/kotlin/`, mirroring the package. See `tasks/LiveUpdateTest`. What the list shows, its count, order and filters are covered by `tasks/OpenListTest`, the projects it reads by `claudeai/ProjectOverviewTest`. Checking off, putting back, selection and when opening a thread marks it read are covered by `tasks/RowActionsTest`, the mark-read calls and bodies by `claudeai/ReadMarksTest`. When thread lists are read again is covered by `claudeai/RemoteThreadsTest`. Which answers mean claude.ai no longer accepts the sign-in is covered by `claudeai/SignInCheckTest` and `claudeai/ClaudeAiSyncTest` (which also covers the count of failed reads), when following live stops for a board that can't be read by `claudeai/LiveFollowTest`. That a session keeps its steps when newer events no longer hold them is covered by `claudeai/RemoteSessionsTest`, the size limit on answers by `claudeai/BoundedTextTest`, when a swiped notification comes back and when a resolved thread alerts again by `tasks/ExtrasTest` and `tasks/AlertLedgerTest`, the site shown with a link by `tasks/ProjectLibraryTest`. That signing out leaves no thread list behind, and that the next sign-in's first read is not skipped, is covered there too. The sections and their order are covered by `tasks/SessionsLayoutTest`, short times by `tasks/ShortTimeTest`, placeholders versus "Couldn't reach claude.ai" versus empty by `tasks/ReadStateTest`, project icons and colours by `tasks/ProjectLookTest`, what threads delivered by `tasks/ProjectLibraryTest` and its place in the list by `tasks/OpenListTest`, which tiles of the status widget stretch by `tasks/CountsBarTest`, the status ring (segments, scaling, kinds, projects) by `tasks/StatusRingTest`. The GitHub repositories and New issue link of a project are covered by `tasks/GitHubIssuesTest`, the New issue setting by `settings/SettingsTest`, the app-icon shortcuts and what they open by `shortcuts/AppLaunchTest`. Which corners of a tile are rounded, by its place in a group, is covered by `ui/theme/TilePositionTest`.
- Test names describe behaviour in words: `` fun `tap stops at the maximum`() ``.
- No instrumented/UI tests (AndroidX Test, Compose UI tests). What needs a device goes in the
  emulator tests below.

## Emulator tests

Unit tests run on the JVM; some bugs only show on a real phone (a gesture on a slow frame, a
screen that loses its state when the phone turns). For those, `.github/workflows/emulator.yml`
("Emulator tests") starts an Android 14 emulator (Pixel 6). It runs **only when started**:
Actions → Emulator tests → Run workflow on a branch, or a Claude Code session starts it when a
change needs a device (see `CLAUDE.md`). A run takes 10 to 15 minutes. It installs the debug APK
and runs `scripts/emulator-flows.sh`, which taps through the app with `adb` and checks what is on
screen with `uiautomator` (`scripts/emulator_ui.py`, tested in `scripts/tests/`). It checks:

- the app opens and asks to sign in, with the explanation and the warning, also after the phone turned;
- the list with made-up threads: checking off with and without Undo, the count in the title, the
  details that unfold and stay open when the phone turns, Mute, a project filter and Back, Check off
  all, putting back, a selection by long press, and the message when nothing is open;
- the sign-in page opening and closing;
- the app-icon shortcut to the list, and that an old pinned New note shortcut still just opens the app;
- Settings: the sections, the "Alert when Claude waits" switch, the "Notification channels" row,
  and the theme choice being stored;
- dark mode and the largest font size (the list, a filter, details and Settings still work) and Dutch
  as the app's language;
- no crash or freeze in the log, and the app still runs at the end.

**The list with made-up threads** is `demo/DemoActivity` in `app/src/debug/`: the app's real list
composable with fake threads that only live in memory. It exists in the debug build only, has no
icon and never reaches claude.ai. To look at it yourself:
`adb shell am start -n <package>/to.wim.clauder.demo.DemoActivity`.

**Not covered:** everything that needs a claude.ai account, because the emulator has none: reading
the real threads, sending a check-off, a put-back or a read mark to claude.ai, opening a thread in
the Claude app, and live updates. Also not reachable: the Quick Settings tile,
the home screen widgets and the notifications themselves.

Every step keeps a screenshot (and what uiautomator saw), and the list flow a video. Results:
the job summary, the `emulator-results` artifact, and the branch `emulator-results/<branch>`
(README.md with every check, `shots/`, `video/`, `logcat.txt`), which can be read on GitHub without
downloading anything. These branches are overwritten on every run; delete old ones whenever you like.

When you change a screen a person can see, add a check for it to the "App flows" in
`scripts/emulator-flows.sh`. The helpers above it (`check_tap`, `check_text`, `check_gone`, `pref`
for a DataStore value, `rotate`, `scroll_down`, `rec_start`/`rec_stop`) are the building blocks.

To run them yourself, start an emulator (Android Studio → Device Manager), then from the
repository root:

```sh
./gradlew assembleDebug
bash scripts/emulator-flows.sh
```

The emulator on GitHub's runners is slow and sometimes stalls. When a check fails, look at its
screenshot first: a screen that was still loading is a timing problem in the script (give
`check_text` more seconds), not a bug in the app.

## Manual (on the phone)

What automation can't check: how it looks and feels on a real device. For each pull request (before or after it is merged: merging only waits for green CI),
install the debug APK (see README, "Testing a pull request") and follow the steps in the pull request
description. In addition, check every now and then (always before a release). The emulator
tests' screenshots already show dark mode, rotation, Dutch and the largest text on an emulator;
these checks are about how it looks on your own phone:

- [ ] The app starts, and the changed screen looks right.
- [ ] **Dark mode**: switch the phone's dark theme on/off. Text stays readable.
- [ ] **Rotation** (if auto-rotate is on): the screen still works and keeps its state.
- [ ] **Language**: Settings → System → Languages → App languages → this app → Nederlands.
      All text is translated.
- [ ] **Large text**: Settings → Display → Font size at maximum. Nothing is cut off.
- [ ] **Back** gesture/button behaves as expected.
- [ ] After a release: install the release APK over the previous release. It updates without
      losing data.
- [ ] **Backup** (once the app stores settings): change a setting, Settings → search "Backup" →
      Back up now, uninstall, install the same APK again. The setting is back.

## Reading a crash from a release build
Release builds are minified, so stack traces show short names like `a.b.c`. Download
`<app>-<version>-mapping.txt` from the matching GitHub Release and decode the trace with R8's
`retrace` (Android SDK `cmdline-tools/latest/bin/retrace`):
```sh
retrace <app>-<version>-mapping.txt stacktrace.txt
```
Or ask Claude Code to do it: give it the stack trace and the version.
