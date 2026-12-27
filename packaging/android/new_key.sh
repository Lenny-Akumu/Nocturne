#!/usr/bin/env bash
# Makes the new Android signing key on your own computer (see docs/ANDROID_KEY.md). Never run it in CI.
#   usage: bash packaging/android/new_key.sh [folder]
set -eu
umask 077
DIR="${1:-$HOME/nocturne-android-key}"
if [ -e "$DIR/new.p12" ]; then echo "There's already a key in $DIR, leaving it alone."; exit 1; fi
mkdir -p "$DIR"
PASS=$(openssl rand -hex 24)
openssl req -x509 -newkey rsa:4096 -sha256 -nodes -days 36500 -subj "/C=UA/O=Nocturne/CN=Nocturne" \
  -keyout "$DIR/key.pem" -out "$DIR/cert.pem" 2>/dev/null
PASS="$PASS" openssl pkcs12 -export -name nocturne -inkey "$DIR/key.pem" -in "$DIR/cert.pem" -passout env:PASS -out "$DIR/new.p12"
rm "$DIR/key.pem"
printf '%s' "$PASS" > "$DIR/NOCTURNE_NEW_KEYSTORE_PASSWORD.txt"
openssl base64 -A -in "$DIR/new.p12" > "$DIR/NOCTURNE_NEW_KEYSTORE_BASE64.txt"
openssl x509 -in "$DIR/cert.pem" -outform DER | openssl dgst -sha256 | sed 's/.*= //' > "$DIR/fingerprint.txt"
echo "Done: $DIR"
echo "Fingerprint (public, fine to share): $(cat "$DIR/fingerprint.txt")"
echo "Everything else in that folder is secret."
