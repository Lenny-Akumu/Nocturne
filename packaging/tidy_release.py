#!/usr/bin/env python3
"""One-off for releases made before the pieces moved to branches: moves a release's f-* pieces to
the update-files-<os> branches, points its file lists there, then lets publish_files.py tidy releases.

usage: tidy_release.py <tag>
"""
import json, os, subprocess, sys, tempfile, urllib.request

tag = sys.argv[1]
repo = os.environ["GITHUB_REPOSITORY"]
here = os.path.dirname(os.path.abspath(__file__))
lists = {"linux": "Nocturne-files-linux.json", "windows": "Nocturne-patch-windows.json"}

for osname, listname in lists.items():
    work = tempfile.mkdtemp()
    pieces = os.path.join(work, "pieces")
    os.makedirs(pieces)
    if subprocess.run(["gh", "release", "download", tag, "-R", repo, "-p", listname, "-D", work]).returncode:
        print(f"{tag}: no {listname}")
        continue
    path = os.path.join(work, listname)
    data = json.load(open(path, encoding="utf-8"))
    moved = 0
    for f in data["files"]:
        u = f.get("u") or ""
        name = u.rsplit("/", 1)[-1]
        if f"/update-files-{osname}/" in u:
            continue
        if f"/releases/download/{tag}/" in u:
            urllib.request.urlretrieve(u, os.path.join(pieces, name))
            f["u"] = f"https://raw.githubusercontent.com/{repo}/update-files-{osname}/{name}"
            moved += 1
        else:
            f["u"] = None
    json.dump(data, open(path, "w", encoding="utf-8"), separators=(",", ":"))
    print(f"{tag} {osname}: {moved} pieces moved")
    # branch first, then the list that points at it, then the old assets go
    subprocess.run([sys.executable, os.path.join(here, "publish_files.py"), osname, path, pieces, "--no-tidy"], check=True)
    subprocess.run(["gh", "release", "upload", tag, path, "-R", repo, "--clobber"], check=True)
    subprocess.run([sys.executable, os.path.join(here, "publish_files.py"), osname, path, os.path.join(work, "none")], check=True)
