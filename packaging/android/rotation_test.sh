#!/usr/bin/env bash
# On an emulator: the re-signed APK updates a real release in place, and one signed only by the old key can't replace it after.
#   usage: rotation_test.sh release.apk rotated.apk
set -u
PKG=app.nocturne
API=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
bad() { echo "FAIL (API $API): $*"; exit 1; }
first() { adb shell dumpsys package $PKG | sed -n 's/.*firstInstallTime=//p' | head -1 | tr -d '\r'; }

adb install "$1" || bad "the release doesn't install"
adb shell am start -W -n $PKG/.MainActivity; sleep 8
born=$(first)
adb install -r "$2" || bad "the re-signed APK doesn't install over the release"
[ "$(first)" = "$born" ] || bad "it was reinstalled, not updated"
adb logcat -c; adb shell am start -W -n $PKG/.MainActivity; sleep 8
adb shell pidof $PKG >/dev/null || bad "doesn't start after the update"
adb install -r "$2" || bad "the next update signed the same way doesn't install"
if out=$(adb install -r "$1" 2>&1); then old=yes; else old=no; fi
echo "$out" | tail -2
if [ "$API" -ge 28 ]; then [ $old = no ] || bad "an APK signed only by the old key still replaces the app"
else [ $old = yes ] || bad "Android 8 should still take the old key"; fi
[ "$(first)" = "$born" ] || bad "the app was lost along the way"
echo "ROTATION OK (API $API, old key alone accepted: $old)"
