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
# account), so only what a signed-out Clauder shows is covered; see docs/testing.md.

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
# Projects and Sessions show their sign-in prompt, Notes works without an account.

ACTION=to.wim.clauder.action
# Android's own permission popup would cover the first screen; the install already grants it.
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2> /dev/null

# check_tap_fab STEP: taps the floating "New note" button. Its label doesn't reach uiautomator
# (the dump shows the button without text), so it is found as the button in the right half of
# the screen whose whole area is clickable.
check_tap_fab() {
  local at
  dump
  at=$(python3 - "$OUT/ui.xml" <<'PY'
import re, sys, xml.etree.ElementTree as ET
B = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")
for n in ET.parse(sys.argv[1]).getroot().iter("node"):
    if n.get("clickable") != "true":
        continue
    for c in n:
        if c.get("class") == "android.widget.Button" and c.get("bounds") == n.get("bounds"):
            x1, y1, x2, y2 = map(int, B.match(n.get("bounds")).groups())
            if x1 > 400:
                print((x1 + x2) // 2, (y1 + y2) // 2)
                sys.exit(0)
sys.exit(1)
PY
  )
  if [ -n "$at" ]; then
    adb shell input tap $at
    sleep 1.5
    shot "$FLOW-$1"
    result OK "$1" "tapped the New note button" "$FLOW-$1.png"
  else
    shot "$FLOW-$1-missing"
    result FAIL "$1" "the New note button is not on screen" "$FLOW-$1-missing.png"
  fi
}

# open_with ACTION: starts the app from scratch the way an app-icon shortcut does.
open_with() {
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$ACT" -a "$1" > /dev/null
  sleep 3
}

# ------------------------------------------------------------------ start
# The first screen: the Projects tab asks to sign in, and says what signing in means.
FLOW=start
start_app
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null
check_text opens "Sign in to claude.ai" 30
check_text reads "Clauder reads your Claude threads"
check_text warning "full access to your claude.ai account"
check_text tabs "Notes"

# ------------------------------------------------------------------ the three tabs
FLOW=tabs
check_tap sessions "Sessions"
check_text sessions-title "Claude sessions"
check_text sessions-sign-in "Sign in to claude.ai"
check_tap notes "Notes"
check_text notes-empty "No notes yet"
check_tap projects "Projects"
check_text projects-sign-in "Sign in to claude.ai"

# ------------------------------------------------------------------ the sign-in page
# Opens claude.ai's own page in a WebView; only its help text and the way back are checked, since
# the page itself needs the internet and an account.
FLOW=sign-in
check_tap sign-in "Sign in"
check_text help "Sign in with the code sent to your email" 15
check_tap back "Back"
check_text closed "Clauder reads your Claude threads" 10

# ------------------------------------------------------------------ notes: write, keep, delete
FLOW=notes
rec_start notes
check_tap tab "Notes"
check_text empty "No notes yet"
check_tap_fab new
check_text editor "Sign in to claude.ai to pick a project" 10
sleep 1
adb shell input text "Buy%smilk"
sleep 1
check_text typed "Buy milk"
# Turning the phone keeps what was typed.
rotate 1
check_text landscape-keeps-text "Buy milk"
rotate 0
check_text portrait-keeps-text "Buy milk"
check_tap back "Back"
check_text listed "Buy milk" 10
check_gone empty-gone "No notes yet"
# The note survives closing the app.
start_app
check_tap tab-again "Notes"
check_text still-listed "Buy milk" 10
# Opening it, then Delete: Cancel keeps it, Delete removes it.
check_tap open "Buy milk" --contains
check_text opened "Sign in to claude.ai to pick a project" 10
check_tap delete "Delete"
check_text ask "Delete this note?"
check_tap cancel "Cancel"
check_gone ask-closed "Delete this note?"
check_tap delete-again "Delete"
check_text ask-again "Delete this note?"
check_tap confirm "Delete"
check_text deleted "No notes yet" 10
rec_stop notes

# ------------------------------------------------------------------ shortcuts of the app icon
FLOW=shortcuts
open_with "$ACTION.NEW_NOTE"
check_text new-note "Sign in to claude.ai to pick a project" 20
open_with "$ACTION.SESSIONS"
check_text sessions "Claude sessions" 20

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
check_tap notes "Notes"
check_text notes "No notes yet"
check_tap settings "Settings"
check_text settings "Notifications" 10
adb shell cmd uimode night no
sleep 2

# ------------------------------------------------------------------ largest text
# Nothing may fall off the screen with the biggest font size: the tabs, New note and Settings stay reachable.
FLOW=large-text
adb shell settings put system font_scale 2.0
start_app
check_text opens "Sign in to claude.ai" 20
check_tap notes "Notes"
check_text notes "No notes yet"
check_tap_fab new
check_text editor "Sign in to claude.ai to pick a project" 10
check_tap back "Back"
check_tap settings "Settings"
# At this size the sign-in card fills the screen and Notifications sits below it: check the card.
check_text settings "full access to your claude.ai account" 10
check_tap back-settings "Back"
adb shell settings put system font_scale 1.0

# ------------------------------------------------------------------ Dutch
# The app's own language setting (Settings > System > Languages > App languages).
FLOW=dutch
adb shell cmd locale set-app-locales "$PKG" --locales nl-NL
start_app
check_text opens "Meld je aan bij claude.ai" 20
check_tap sessions "Sessies"
check_text sessions "Claude-sessies"
check_tap notes "Notities"
check_text notes "Nog geen notities"
check_tap_fab new
check_text editor "Log in bij claude.ai om een project te kiezen" 10
check_tap back "Terug"
check_tap settings "Instellingen"
check_text settings "Meldingen" 10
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
