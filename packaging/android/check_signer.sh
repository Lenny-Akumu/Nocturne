#!/usr/bin/env bash
# Stops a release whose APK wouldn't install over the ones people have.
#   usage: check_signer.sh app.apk [fingerprint of the new key]
set -eu
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
SIGNER="$(ls -d "$SDK"/build-tools/*/ | sort -V | tail -1)apksigner"
OLD=9ace2d90ec5d3e11408ee1e019369eb33de6ebfbf2399dc110957ab34ffc1aeb
HERE="$(cd "$(dirname "$0")" && pwd)"
NEW="${2:-$(cat "$HERE/new_signer.sha256" 2>/dev/null || true)}"

signer() { "$SIGNER" verify --print-certs --min-sdk-version "$1" --max-sdk-version "$1" "$APK" 2>/dev/null | sed -n 's/.*certificate SHA-256 digest: //p' | sort -u; }
APK="$1"
[ "$(signer 26)" = "$OLD" ] || { echo "::error::Android 8 would refuse this update: signed by '$(signer 26)'"; exit 1; }
now=$(signer 34)
if [ -z "$NEW" ]; then
  [ "$now" = "$OLD" ] || { echo "::error::Signed by an unexpected key: $now"; exit 1; }
  echo "Signed by the original key"
else
  [ "$now" = "$NEW" ] || { echo "::error::Phones already moved to the new key would refuse this: signed by '$now'"; exit 1; }
  [ "$(signer 28)" = "$NEW" ] || { echo "::error::Android 9 isn't on the new key"; exit 1; }
  # the proof that the old key hands over to the new one
  "$SIGNER" lineage --in "$APK" --print-certs 2>/dev/null | grep -q "#1 in lineage certificate SHA-256 digest: $OLD" || { echo "::error::No proof from the original key"; exit 1; }
  echo "Signed by the original key for Android 8 and the new key for Android 9+"
fi
