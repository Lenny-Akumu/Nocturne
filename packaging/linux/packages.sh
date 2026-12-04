#!/usr/bin/env bash
# .deb (Mint, Ubuntu, Debian, Pop!_OS, Zorin) and .rpm (Fedora, openSUSE, Nobara) from the app image
# usage: packages.sh <app image dir> <version> <out dir>
set -euo pipefail
app=$1 ver=$2 out=$3
here=$(cd "$(dirname "$0")" && pwd)
root=$(mktemp -d)
mkdir -p "$root/opt" "$root/usr/bin" "$root/usr/share/applications" "$root/usr/share/icons/hicolor/512x512/apps"
cp -a "$app" "$root/opt/nocturne"
ln -s /opt/nocturne/bin/Nocturne "$root/usr/bin/nocturne"
install -m644 "$here/nocturne.desktop" "$root/usr/share/applications/nocturne.desktop"
install -m644 "$app/lib/Nocturne.png" "$root/usr/share/icons/hicolor/512x512/apps/nocturne.png"
mkdir -p "$out"
common=(-s dir -C "$root" -n nocturne -v "$ver" --iteration 1 -f
  --description "YouTube Music, Spotify and SoundCloud in one player"
  --url "https://github.com/Lenny-Akumu/Nocturne" --maintainer "Nocturne" --vendor "Nocturne" --license "Proprietary"
  --category sound --after-install "$here/after-install.sh" --after-remove "$here/after-install.sh")
fpm "${common[@]}" -t deb -a amd64 -d "libvlc5" -d "vlc-plugin-base | vlc" -p "$out/Nocturne-linux-x64.deb" opt/nocturne usr
fpm "${common[@]}" -t rpm -a x86_64 -d vlc --rpm-rpmbuild-define "_build_id_links none" \
  -p "$out/Nocturne-linux-x64.rpm" opt/nocturne usr/bin/nocturne usr/share/applications/nocturne.desktop usr/share/icons/hicolor/512x512/apps/nocturne.png
rm -rf "$root"
