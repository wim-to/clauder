# Baseline

- CI on `main` (head `4dd0a00`, "Keep one claude.ai account's data from showing under another (#106)"): green (checked by the lead).
- Local fast gate: `python3 -m unittest discover -s scripts/tests` -> Ran 36 tests, OK, no warnings. (I removed the `__pycache__` folders it created.)
- Gradle (unit tests, lint) not run, as instructed.
- String key diff of `values/strings.xml` against nl/fr/de/es/it: identical except the 8 `translatable="false"` keys (app_name, about_version, notification_short, receipt_lines, section_claude_ai, widget_preview_count_*). No missing translations.
- Hard-coded user-visible text scan (`Text("..`, `contentDescription = ".."`, notification titles): none found; the English text inside the generated `NOTES.md` and the Test report is intentional.
- Secret scan of git history (`sk-ant`, `AIza`, `ghp_`, `BEGIN PRIVATE`): only fake fixtures in `ClaudeAiTest.kt`.

## Second audit, 2026-12-21 (head 35c0ef3)

| Gate | Before | After |
| --- | --- | --- |
| Unit tests | 289, 0 failed | 305, 0 failed |
| Lint (debug) | 0 errors, 14 warnings | 0 errors, 14 warnings |
| Python script tests | 36, 0 failed | not touched |
