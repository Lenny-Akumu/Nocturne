#!/usr/bin/env python3
"""Release body from the app's own "What's new" (Changelog.kt, English): python3 release_notes.py <version> <out.md> [repo prev_tag]"""
import re, sys

version, out = sys.argv[1], sys.argv[2]
src = open('composeApp/src/commonMain/kotlin/app/nocturne/data/Changelog.kt', encoding='utf-8').read()
m = re.search(r'ChangelogEntry\(\s*"' + re.escape(version) + r'"\s*,\s*en\s*=\s*listOf\(', src)
items = []
if m:
    i, depth, buf, in_str = m.end(), 1, '', False
    while i < len(src) and depth:
        c = src[i]
        if in_str:
            if c == '\\':
                buf += src[i + 1]; i += 2; continue
            if c == '"':
                items.append(buf); buf = ''; in_str = False
            else:
                buf += c
        elif c == '"':
            in_str = True
        elif c == '(':
            depth += 1
        elif c == ')':
            depth -= 1
        i += 1
lines = [f"## What's new in {version}", ''] + [f'- {x}' for x in items]
lines += ['', '### macOS', '', "Nocturne isn't signed by Apple. If macOS says it's damaged or can't be opened, run this once in Terminal:", '', '```', 'xattr -cr /Applications/Nocturne.app', '```']
if len(sys.argv) > 4 and sys.argv[4]:
    lines += ['', f'**Full changelog**: https://github.com/{sys.argv[3]}/compare/{sys.argv[4]}...v{version}']
# packaging/min_version: builds below it must update (a popup with no Skip). Empty = a normal update.
try:
    min_version = open('packaging/min_version', encoding='utf-8').read().strip()
except FileNotFoundError:
    min_version = ''
if min_version:
    lines += ['', f'<!-- min-version: {min_version} -->']
# packaging/rollout: the share of installs (1-100) offered it at first, reaching everyone 48 hours after publishing.
# Empty = everyone at once. A manual check and a mandatory update ignore it.
try:
    rollout = open('packaging/rollout', encoding='utf-8').read().strip()
except FileNotFoundError:
    rollout = ''
if rollout:
    if not rollout.isdigit() or not 1 <= int(rollout) <= 100:
        sys.exit(f'packaging/rollout must be a number from 1 to 100, got {rollout!r}')
    if int(rollout) < 100:
        lines += ([] if min_version else ['']) + [f'<!-- rollout: {int(rollout)} -->']
open(out, 'w', encoding='utf-8').write('\n'.join(lines) + '\n')
print('\n'.join(lines))
