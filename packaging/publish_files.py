#!/usr/bin/env python3
"""Puts patch pieces on the "update-files" release, drops pieces the newest list no longer links,
and tidies version releases: old f-* pieces and versioned copies that have a stable-named twin.

usage: publish_files.py <os> <file list json> <pieces dir>
"""
import glob, json, os, re, subprocess, sys

osname, listfile, pieces = sys.argv[1:4]
repo = os.environ["GITHUB_REPOSITORY"]


def gh(*args, check=True):
    r = subprocess.run(["gh", *args], capture_output=True, text=True)
    if check and r.returncode:
        raise SystemExit(r.stderr)
    return r.stdout


def api(path, *extra):
    return json.loads(gh("api", "--paginate", "--slurp", path, *extra) or "[]")


def flat(pages):
    return [x for p in pages for x in (p if isinstance(p, list) else [p])]


def delete(asset):
    print("delete", asset["name"])
    gh("api", "-X", "DELETE", f"repos/{repo}/releases/assets/{asset['id']}", check=False)


files = sorted(glob.glob(os.path.join(pieces, "f-*")))
if files:
    gh("release", "upload", "update-files", *files, "-R", repo, "--clobber")

keep = {f["u"].rsplit("/", 1)[1] for f in json.load(open(listfile, encoding="utf-8"))["files"] if f.get("u")}
store = json.loads(gh("api", f"repos/{repo}/releases/tags/update-files"))
for a in flat(api(f"repos/{repo}/releases/{store['id']}/assets?per_page=100")):
    if a["name"].startswith(f"f-{osname}-") and a["name"] not in keep:
        delete(a)

versioned = [
    (re.compile(r"^Nocturne-\d[\d.]*-(android\.apk|ios\.ipa|linux-x64\.tar\.gz|macos-arm64\.dmg)$"), r"Nocturne-\1"),
    (re.compile(r"^Nocturne-Setup-\d[\d.]*\.exe$"), "Nocturne-Setup.exe"),
]
for rel in flat(api(f"repos/{repo}/releases?per_page=100")):
    if not rel["tag_name"].startswith("v"):
        continue
    sizes = {a["name"]: a["size"] for a in rel["assets"]}
    for a in rel["assets"]:
        if a["name"].startswith(f"f-{osname}-"):
            delete(a)
            continue
        for rx, twin in versioned:
            if rx.match(a["name"]) and sizes.get(rx.sub(twin, a["name"])) == a["size"]:
                delete(a)
