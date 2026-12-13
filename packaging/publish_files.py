#!/usr/bin/env python3
"""Keeps patch pieces and the file list on the update-files-<os> branch (one commit, only what the newest
list links), so Releases only show the downloads. The list goes up as <name>.json and <name>-<version>.json;
the app asks for the versioned one, so a list for another version is never used. Also tidies version releases: old f-* assets and versioned
copies that have a stable-named twin.

usage: publish_files.py <os> <file list json> <pieces dir> [--no-tidy]
"""
import glob, json, os, re, shutil, subprocess, sys, tempfile

osname, listfile, pieces = sys.argv[1:4]
tidy = "--no-tidy" not in sys.argv[4:]
repo = os.environ["GITHUB_REPOSITORY"]
branch = f"update-files-{osname}"


def run(*cmd, cwd=None, check=True):
    r = subprocess.run(cmd, cwd=cwd, capture_output=True, text=True)
    if check and r.returncode:
        raise SystemExit(f"{' '.join(cmd[:3])}: {r.stderr.strip()}")
    return r


keep = {f["u"].rsplit("/", 1)[1] for f in json.load(open(listfile, encoding="utf-8"))["files"] if f.get("u")}

work = tempfile.mkdtemp()
remote = f"https://x-access-token:{os.environ['GH_TOKEN']}@github.com/{repo}.git"
git = lambda *a, check=True: run("git", "-c", "user.name=github-actions[bot]",
                                 "-c", "user.email=41898282+github-actions[bot]@users.noreply.github.com", *a, cwd=work, check=check)
git("init", "-q")
git("remote", "add", "origin", remote)
if git("fetch", "-q", "--depth", "1", "origin", branch, check=False).returncode == 0:
    git("checkout", "-q", "FETCH_HEAD", "--", ".", check=False)
for f in os.listdir(work):
    if f.startswith("f-") and f not in keep:
        os.remove(os.path.join(work, f))
for f in glob.glob(os.path.join(pieces, "f-*")):
    shutil.copyfile(f, os.path.join(work, os.path.basename(f)))
for f in os.listdir(work):
    # the signature for the new list is added by the workflow's sign job
    if f.endswith((".json", ".json.sig")):
        os.remove(os.path.join(work, f))
base = os.path.basename(listfile)[:-5]
version = json.load(open(listfile, encoding="utf-8"))["version"]
shutil.copyfile(listfile, os.path.join(work, f"{base}.json"))
shutil.copyfile(listfile, os.path.join(work, f"{base}-{version}.json"))
with open(os.path.join(work, "README.md"), "w") as fh:
    fh.write("Pieces for Nocturne's in-app updates. Nothing to download here: grab Nocturne from the latest release.\n")
git("add", "-A")
git("commit", "-q", "--allow-empty", "-m", f"{osname} update pieces")
git("push", "-q", "-f", "origin", f"HEAD:refs/heads/{branch}")
missing = sorted(keep - set(os.listdir(work)))
print(f"{branch}: {len(keep)} pieces" + (f", MISSING {missing}" if missing else ""))


def gh(*args, check=True):
    return run("gh", *args, check=check).stdout


def flat(path):
    pages = json.loads(gh("api", "--paginate", "--slurp", path) or "[]")
    return [x for p in pages for x in (p if isinstance(p, list) else [p])]


if not tidy:
    sys.exit(0)

versioned = [
    (re.compile(r"^Nocturne-\d[\d.]*-(android\.apk|ios\.ipa|linux-x64\.tar\.gz|macos-arm64\.dmg)$"), r"Nocturne-\1"),
    (re.compile(r"^Nocturne-Setup-\d[\d.]*\.exe$"), "Nocturne-Setup.exe"),
]
for rel in flat(f"repos/{repo}/releases?per_page=100"):
    if not rel["tag_name"].startswith("v"):
        continue
    sizes = {a["name"]: a["size"] for a in rel["assets"]}
    for a in rel["assets"]:
        n = a["name"]
        if n.startswith(f"f-{osname}-") or n in (f"Nocturne-files-{osname}.json", f"Nocturne-patch-{osname}.json") or any(rx.match(n) and sizes.get(rx.sub(twin, n)) == a["size"] for rx, twin in versioned):
            print("delete", rel["tag_name"], n)
            gh("api", "-X", "DELETE", f"repos/{repo}/releases/assets/{a['id']}", check=False)
