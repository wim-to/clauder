#!/bin/bash
# The emulator tests (docs/testing.md, "Emulator tests"): installs the debug APK on a running
# emulator and walks through the app the way a person does, keeping a screenshot of every step and
# a video. Run from the repository root with one emulator attached:
#
#   bash scripts/emulator-flows.sh [path/to/app-debug.apk] [out-dir]
#
# Results land in out-dir (default emulator-out): results.tsv, README.md, shots/*.png and *.xml
# (the screen as uiautomator sees it), video/*.mp4 and logcat.txt. Exits 1 when a check failed or
# the app crashed.
#
# The helpers at the top work for every app. The part under "App flows" is Clauder's own: add a
# flow for every fix a person can see. Nothing here signs in to claude.ai (the emulator has no
# account), so the app itself is checked signed out, and the list through the debug build's DemoActivity,
# which shows it with made-up threads; see docs/testing.md.

set -u
APK=${1:-$(ls app/build/outputs/apk/debug/*.apk | head -1)}
OUT=${2:-emulator-out}
# The debug build's package: appId in app/build.gradle.kts plus ".debug".
PKG="$(sed -n 's/^val appId = "\(.*\)"$/\1/p' app/build.gradle.kts).debug"
UI="python3 scripts/emulator_ui.py"

mkdir -p "$OUT/shots" "$OUT/video"
: > "$OUT/results.tsv"
FLOW=start

log() { echo "[$(date +%H:%M:%S)] $*"; }

# result STATUS STEP DETAIL [SCREENSHOT]
result() {
  printf '%s\t%s\t%s\t%s\t%s\n' "$1" "$FLOW" "$2" "$3" "${4:-}" >> "$OUT/results.tsv"
  log "$1 [$FLOW] $2: $3"
}

dump() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/ui.xml" > /dev/null 2>&1
}

# shot NAME: the screen and what uiautomator sees, as shots/NAME.png and shots/NAME.xml.
shot() {
  adb exec-out screencap -p > "$OUT/shots/$1.png"
  dump
  cp "$OUT/ui.xml" "$OUT/shots/$1.xml"
}

# tap LABEL [--contains]: taps the item with this text or description; false when it isn't there.
tap() {
  # Tries for up to 5 s: a button or menu that was just shown may still be animating in.
  local at start=$SECONDS
  until dump; at=$($UI find "$OUT/ui.xml" "$@"); do
    [ $((SECONDS - start)) -ge 5 ] && return 1
    sleep 0.5
  done
  adb shell input tap $at
  sleep 1.5
}

# check_tap STEP LABEL [--contains]
check_tap() {
  local step=$1; shift
  if tap "$@"; then
    shot "$FLOW-$step"
    result OK "$step" "tapped $1" "$FLOW-$step.png"
  else
    shot "$FLOW-$step-missing"
    result FAIL "$step" "not on screen: $1" "$FLOW-$step-missing.png"
  fi
}

# check_text STEP TEXT [SECONDS]: the text is on screen, within SECONDS (default 5); says how long it took.
check_text() {
  local start=$SECONDS limit=${3:-5}
  while :; do
    dump
    if $UI find "$OUT/ui.xml" "$2" --contains > /dev/null; then
      shot "$FLOW-$1"
      result OK "$1" "shows $2 after $((SECONDS - start)) s" "$FLOW-$1.png"
      return
    fi
    [ $((SECONDS - start)) -ge "$limit" ] && break
    sleep 0.5
  done
  shot "$FLOW-$1"
  result FAIL "$1" "doesn't show $2 within $limit s" "$FLOW-$1.png"
}

# check_gone STEP TEXT [SECONDS]: the text is no longer on screen, within SECONDS (default 5).
check_gone() {
  local start=$SECONDS limit=${3:-5}
  while :; do
    dump
    if grep -q "<hierarchy" "$OUT/ui.xml" && ! $UI find "$OUT/ui.xml" "$2" --contains > /dev/null; then
      shot "$FLOW-$1"
      result OK "$1" "no longer shows $2 after $((SECONDS - start)) s" "$FLOW-$1.png"
      return
    fi
    [ $((SECONDS - start)) -ge "$limit" ] && break
    sleep 0.5
  done
  shot "$FLOW-$1"
  result FAIL "$1" "still shows $2 after $limit s" "$FLOW-$1.png"
}

# scroll_down: swipes up once, to bring what is below the fold into view.
scroll_down() {
  adb shell input swipe 540 1900 540 700 400
  sleep 1.5
}

# pref FILE KEY: a string the app keeps in files/datastore/FILE (a Preferences DataStore).
pref() {
  adb exec-out run-as "$PKG" cat "files/datastore/$1" > "$OUT/prefs.pb" 2> /dev/null
  $UI pref "$OUT/prefs.pb" "$2"
}

back() { adb shell input keyevent KEYCODE_BACK; sleep 1.2; }

# start_app: (re)starts the app from scratch, as tapping its icon after it was closed.
start_app() {
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$ACT" > /dev/null
  sleep 3
}

# rotate 0|1: portrait (0) or landscape (1).
rotate() {
  adb shell settings put system accelerometer_rotation 0
  adb shell settings put system user_rotation "$1"
  sleep 3
}

rec_start() {
  adb shell screenrecord --bit-rate 6000000 --time-limit 170 "/sdcard/$1.mp4" &
  REC_PID=$!
  sleep 1
}

rec_stop() {
  adb shell pkill -INT screenrecord
  wait "$REC_PID" 2> /dev/null
  sleep 2
  adb pull "/sdcard/$1.mp4" "$OUT/video/" > /dev/null 2>&1
}

log "Installing $APK ($PKG)"
adb shell settings put global hide_error_dialogs 1
adb shell settings put global anr_show_background 0
adb shell settings put system screen_off_timeout 1800000
adb shell svc power stayon true
# A fixed clock in the status bar, so screenshots only differ where the app does.
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter > /dev/null
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0930 > /dev/null
adb install -r -g "$APK" || { result FAIL install "adb install failed"; exit 1; }
ACT=$(adb shell cmd package resolve-activity --brief "$PKG" | tail -1 | tr -d '\r')
adb logcat -c

# ================================================================== App flows
# Clauder's own checks. The emulator has no claude.ai account, so Clauder starts signed out:
# the list shows its sign-in prompt. DemoActivity (debug builds only) shows it with made-up threads.

ACTION=to.wim.clauder.action
# Android's own permission popup would cover the first screen; the install already grants it.
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2> /dev/null

# open_with ACTION: starts the app from scratch the way an app-icon shortcut does.
open_with() {
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$ACT" -a "$1" > /dev/null
  sleep 3
}

# open_demo: the list with made-up threads, from scratch.
open_demo() {
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$PKG/to.wim.clauder.demo.DemoActivity" > /dev/null
  sleep 3
}

# ------------------------------------------------------------------ start
# The one screen asks to sign in, and says what signing in means.
FLOW=start
start_app
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null
check_text opens "Sign in to claude.ai" 30
check_text reads "Clauder reads your Claude threads"
check_text warning "full access to your claude.ai account"
# Turning the phone keeps the screen.
rotate 1
check_text landscape "Sign in to claude.ai"
rotate 0
check_text portrait "Sign in to claude.ai"

# ------------------------------------------------------------------ the list, with made-up threads
# Checking off, its Undo, unfolding, the filters and turning the phone, as a signed-in person sees them.
FLOW=list
rec_start list
open_demo
check_text counts "6 open" 20
check_text question "Which map should the forecast screen use?"
check_text filter-counts "Weather app 3"
# Ring: the row goes, the count drops, and Undo brings it back.
# Undo shows for 10 s and every look at the screen takes a few, so nothing is checked in between.
tap "Check off Pick a map provider"
check_tap undo "Undo"
check_text back-again "6 open"
# Without Undo it stays checked off.
check_tap check-off-seeds "Check off Order the seeds"
check_gone undo-over "Undo" 25
check_text stays-off "5 open"
# The arrow unfolds the details in place.
check_tap unfold "Details of Pick a map provider"
check_text options "Free, and it needs no account."
check_text recommended "Recommended"
check_text answer "Answer in Claude"
check_tap mute "Mute"
check_text muted "Muted"
rotate 1
check_text landscape-keeps-details "The open map"
rotate 0
check_text portrait-keeps-count "5 open"
check_tap fold "Details of Pick a map provider"
check_gone folded "Free, and it needs no account."
# A filter shows one project, with its buttons; Back shows everything again.
check_tap filter "Weather app 3"
check_text filter-title "3 open"
check_gone filter-hides "Weekly menu"
check_text filter-issue "Issue"
rotate 1
rotate 0
check_text rotation-keeps-filter "3 open"
# The toolbar shows what the project delivered, and turning the phone keeps it.
check_tap project-prs "Pull requests"
check_text project-pr "PR #12"
check_tap project-library "Library"
check_text project-page "Screenshots"
check_gone library-hides-prs "PR #12"
rotate 1
rotate 0
check_text rotation-keeps-library "Screenshots"
# Back goes to the threads first, then to every project.
back
check_text back-to-threads "3 open"
back
check_text filter-off "5 open"
# Everything idle in one go, then the folded part with what was checked off.
scroll_down
check_tap check-idle "Check off all"
check_gone idle-undo-over "Undo" 25
check_text working "Claude is working" 5
check_tap open-checked "Checked off · 4"
scroll_down
check_tap put-back "Put back Order the seeds"
check_text put-back-idle "Idle · 1"
# A long press selects, and Back ends that before anything else.
open_demo
dump
# On its last line: the title is also in the name of the ring, which would check it off.
at=$($UI find "$OUT/ui.xml" "Stopped by a limit" --contains)
adb shell input swipe $at $at 900
sleep 1.5
check_text selecting "1 selected"
back
check_text selection-over "6 open"
rec_stop list

# ------------------------------------------------------------------ nothing open
FLOW=all-done
open_demo
adb shell input swipe $at $at 900
sleep 1.5
check_tap select-all "Select all"
check_tap check-all "Check off"
check_text title "Nothing open"
check_text message "All checked off"

# ------------------------------------------------------------------ the sign-in page
# Opens claude.ai's own page in a WebView; only its help text and the way back are checked, since
# the page itself needs the internet and an account.
FLOW=sign-in
start_app
check_tap sign-in "Sign in"
check_text help "Sign in with the code sent to your email" 15
check_tap back "Back"
check_text closed "Clauder reads your Claude threads" 10

# ------------------------------------------------------------------ shortcuts of the app icon
FLOW=shortcuts
# New note from an older version's pinned shortcut now just opens the app.
open_with "$ACTION.NEW_NOTE"
check_text old-new-note "Sign in to claude.ai" 20
open_with "$ACTION.SESSIONS"
check_text list "Sign in to claude.ai" 20

# ------------------------------------------------------------------ settings
FLOW=settings
start_app
check_tap open "Settings"
check_text sections "Notifications" 10
check_text sign-in "so Clauder can see the state of every thread"
scroll_down
check_text appearance "Appearance"
# The row to the notification channels (one per status) stays whether the alert is on or off.
check_text channels "Notification channels"
check_tap alerts-off "Alert when Claude waits" --contains
check_text channels-alerts-off "Notification channels"
check_tap alerts-on "Alert when Claude waits" --contains
# The theme choice is stored (docs/architecture.md, "Backup").
check_tap theme-dark "Dark" --contains
sleep 1.5
if [ "$(pref backed_up_settings.preferences_pb theme)" = "Dark" ]; then
  result OK theme-saved "the theme Dark is stored"
else
  result FAIL theme-saved "the theme Dark is not stored"
fi
check_tap theme-system "System" --contains
sleep 1.5
if [ "$(pref backed_up_settings.preferences_pb theme)" = "System" ]; then
  result OK theme-reset "the theme System is stored"
else
  result FAIL theme-reset "the theme System is not stored"
fi
check_tap back "Back"
check_text closed "Sign in to claude.ai" 10

# ------------------------------------------------------------------ dark theme
FLOW=dark
adb shell cmd uimode night yes
sleep 3
start_app
check_text opens "Sign in to claude.ai" 20
check_tap settings "Settings"
check_text settings "Notifications" 10
open_demo
check_text list "6 open" 20
check_tap unfold "Details of Pick a map provider"
adb shell cmd uimode night no
sleep 2

# ------------------------------------------------------------------ largest text
# Nothing may fall off the screen with the biggest font size: the list and Settings stay usable.
FLOW=large-text
adb shell settings put system font_scale 2.0
start_app
check_text opens "Sign in to claude.ai" 20
check_tap settings "Settings"
# At this size the sign-in card fills the screen and Notifications sits below it: check the card.
check_text settings "full access to your claude.ai account" 10
check_tap back-settings "Back"
open_demo
check_text list "6 open" 20
check_tap unfold "Details of Pick a map provider"
check_tap filter "Weather app 3"
check_text filter "Results"
adb shell settings put system font_scale 1.0

# ------------------------------------------------------------------ Dutch
# The app's own language setting (Settings > System > Languages > App languages).
FLOW=dutch
adb shell cmd locale set-app-locales "$PKG" --locales nl-NL
start_app
check_text opens "Meld je aan bij claude.ai" 20
check_tap settings "Instellingen"
check_text settings "Meldingen" 10
open_demo
check_text list "Nog 6 open" 20
check_tap check-off "Pick a map provider afvinken"
check_text undo "Ongedaan maken"
adb shell cmd locale set-app-locales "$PKG" --locales ""

# ================================================================== End of the app flows

# ------------------------------------------------------------------ crashes
FLOW=health
adb logcat -d > "$OUT/logcat.txt"
if grep -E "FATAL EXCEPTION|ANR in $PKG" "$OUT/logcat.txt" > "$OUT/crashes.txt"; then
  result FAIL crashes "the app crashed or froze: see crashes.txt"
else
  result OK crashes "no crash or freeze in logcat"
fi
if adb shell pidof "$PKG" > /dev/null; then
  result OK running "the app still runs"
else
  result FAIL running "the app is gone"
fi

$UI report "$OUT/results.tsv" > "$OUT/README.md"
rm -f "$OUT/ui.xml" "$OUT/prefs.pb"
if grep -q "^FAIL" "$OUT/results.tsv"; then
  log "Some checks failed"
  exit 1
fi
log "All checks passed"
