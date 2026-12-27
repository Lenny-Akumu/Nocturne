#!/usr/bin/env bash
# Re-signs an APK with the new key while old installs keep updating: Android 9+ moves to the new key
# through a proof signed by the old one, Android 8 goes on checking the old key.
#   usage: sign_rotated.sh in.apk out.apk
#   env: OLD_KS OLD_KS_PASS OLD_ALIAS NEW_KS NEW_KS_PASS
set -eu
export OLD_KS_PASS NEW_KS_PASS
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
SIGNER="$(ls -d "$SDK"/build-tools/*/ | sort -V | tail -1)apksigner"
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
"$SIGNER" rotate --out "$T/lineage" \
  --old-signer --ks "$OLD_KS" --ks-pass env:OLD_KS_PASS --ks-key-alias "$OLD_ALIAS" \
  --new-signer --ks "$NEW_KS" --ks-pass env:NEW_KS_PASS --ks-key-alias nocturne
"$SIGNER" sign --lineage "$T/lineage" --rotation-min-sdk-version 28 --v4-signing-enabled false \
  --ks "$OLD_KS" --ks-pass env:OLD_KS_PASS --ks-key-alias "$OLD_ALIAS" \
  --next-signer --ks "$NEW_KS" --ks-pass env:NEW_KS_PASS --ks-key-alias nocturne \
  --out "$2" "$1"
