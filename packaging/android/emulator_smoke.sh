#!/usr/bin/env bash
# Emulator smoke test for the debug APK: cold starts of PlaybackService the way the system does them.
# Needs no streams or network: nothing gets queued, it only checks the service keeps its foreground
# promise and goes away again afterwards.
#   usage: emulator_smoke.sh path/to/app-debug.apk [log dir]
set -u

APK="$1"
OUT="${2:-smoke-logs}"
PKG=app.nocturne.debug
SVC="$PKG/app.nocturne.player.PlaybackService"
WAIT=${SMOKE_WAIT:-15}
mkdir -p "$OUT"
failures=0

fail() { echo "FAIL: $*"; failures=$((failures + 1)); }

alive() { adb shell pidof "$PKG" >/dev/null 2>&1; }

kill_app() {
    adb shell am force-stop "$PKG"
    # force-stop isn't instant on an emulator
    for _ in 1 2 3 4 5 6 7 8 9 10; do alive || return 0; sleep 1; done
    echo "WARN: process still running 10 s after force-stop"
}

# crash / FGS timeout / ANR since the last logcat -c
check() {
    local step="$1"
    adb logcat -d -v threadtime > "$OUT/$step.log"
    adb logcat -d -b crash > "$OUT/$step-crash.log" 2>/dev/null || true
    if grep -qE 'ForegroundServiceDidNotStartInTimeException|did not then call Service\.startForeground' "$OUT/$step.log" "$OUT/$step-crash.log"; then
        fail "$step: service missed the startForeground deadline"
        grep -hE -B2 -A12 'ForegroundServiceDidNotStart|did not then call' "$OUT/$step.log" | head -60
    fi
    if grep -q "Process: $PKG, PID" "$OUT/$step.log" "$OUT/$step-crash.log"; then
        fail "$step: app crashed"
        grep -hE -A25 'FATAL EXCEPTION' "$OUT/$step.log" "$OUT/$step-crash.log" | head -80
    fi
    if grep -qE "ANR in $PKG" "$OUT/$step.log"; then
        fail "$step: ANR"
        grep -hE -A15 "ANR in $PKG" "$OUT/$step.log" | head -40
    fi
    adb logcat -c
}

# the placeholder goes after 10 s when nothing plays, and an empty service stops itself
check_not_lingering() {
    local step="$1"
    adb shell dumpsys activity services "$PKG" > "$OUT/$step-services.txt"
    if grep -q "isForeground=true" "$OUT/$step-services.txt"; then
        fail "$step: still a foreground service with nothing to play"
        grep -E "ServiceRecord|isForeground|foregroundId" "$OUT/$step-services.txt"
    fi
}

adb install -r -g "$APK" || { echo "install failed"; exit 1; }
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2>/dev/null || true
adb logcat -c

echo "== 1. cold launch"
adb shell am start -W -n "$PKG/app.nocturne.MainActivity"
sleep 10
alive || fail "launch: process died"
check launch
adb shell input keyevent KEYCODE_HOME

echo "== 2. media button to the service, process dead"
# exactly what Media3's PendingIntent.getForegroundService sends (Bluetooth, car, lock screen)
kill_app
adb shell am start-foreground-service -n "$SVC" -a android.intent.action.MEDIA_BUTTON
sleep "$WAIT"
check media-button
sleep 5
check_not_lingering media-button

echo "== 3. Media3 start-self intent (no action), process dead"
kill_app
adb shell am start-foreground-service -n "$SVC"
sleep "$WAIT"
check start-self
sleep 5
check_not_lingering start-self

echo "== 4. system media key with the app in the background"
# reaches us only if the system picked our session as the media button session; either way nothing may crash
adb shell am start -W -n "$PKG/app.nocturne.MainActivity"
sleep 5
adb shell input keyevent KEYCODE_HOME
sleep 2
adb shell am kill "$PKG"
adb shell cmd media_session dispatch play || adb shell input keyevent KEYCODE_MEDIA_PLAY
sleep "$WAIT"
check media-key
adb shell cmd media_session dispatch pause || true

echo "== services at the end"
adb shell dumpsys activity services "$PKG" | grep -E "ServiceRecord|isForeground|startRequested" || echo "(none running)"

if [ "$failures" -gt 0 ]; then
    echo "$failures check(s) failed; logs in $OUT"
    exit 1
fi
echo "SMOKE OK"
