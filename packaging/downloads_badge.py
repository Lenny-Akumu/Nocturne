#!/usr/bin/env python3
"""Counts downloads across all releases and puts a badge (downloads.svg) on the `badges` branch.
Counts are remembered per asset, so files removed from old releases still count."""
import json, os, subprocess, tempfile

repo = os.environ["GITHUB_REPOSITORY"]
branch = "badges"


def run(*cmd, cwd=None, check=True):
    r = subprocess.run(cmd, cwd=cwd, capture_output=True, text=True)
    if check and r.returncode:
        raise SystemExit(f"{' '.join(cmd[:3])}: {r.stderr.strip()}")
    return r


work = tempfile.mkdtemp()
git = lambda *a, check=True: run("git", "-c", "user.name=github-actions[bot]",
                                 "-c", "user.email=41898282+github-actions[bot]@users.noreply.github.com", *a, cwd=work, check=check)
git("init", "-q")
git("remote", "add", "origin", f"https://x-access-token:{os.environ['GH_TOKEN']}@github.com/{repo}.git")
if git("fetch", "-q", "--depth", "1", "origin", branch, check=False).returncode == 0:
    git("checkout", "-q", "FETCH_HEAD", "--", ".", check=False)

path = os.path.join(work, "counts.json")
counts = json.load(open(path)) if os.path.exists(path) else {}
pages = json.loads(run("gh", "api", "--paginate", "--slurp", f"repos/{repo}/releases?per_page=100").stdout or "[]")
for rel in (r for p in pages for r in p):
    for a in rel["assets"]:
        if a["name"].endswith((".json", ".sig")):
            continue
        k = str(a["id"])
        counts[k] = max(counts.get(k, 0), a["download_count"])
total = sum(counts.values())


def short(n):
    if n >= 1_000_000: return f"{n / 1_000_000:.1f}M".replace(".0M", "M")
    if n >= 10_000: return f"{n // 1000}K"
    if n >= 1000: return f"{n / 1000:.1f}K".replace(".0K", "K")
    return str(n)


label, value = "DOWNLOADS", short(total)
cw = lambda s: sum(7.6 if c.isupper() or c.isdigit() else 4 for c in s) + 1.25 * len(s)
lw, vw = 36 + cw(label), 24 + cw(value)
icon = "M12 3v11.6l-4.3-4.3-1.4 1.4L12 17.4l5.7-5.7-1.4-1.4-4.3 4.3V3h-2zM5 19v2h14v-2H5z"
svg = f'''<svg xmlns="http://www.w3.org/2000/svg" width="{lw + vw:.0f}" height="28" role="img" aria-label="{label}: {value}">
<title>{label}: {value}</title>
<rect width="{lw:.0f}" height="28" fill="#7A1F63"/><rect x="{lw:.0f}" width="{vw:.0f}" height="28" fill="#FF7AD9"/>
<g transform="translate(10 7) scale(.58)" fill="#fff"><path d="{icon}"/></g>
<g fill="#fff" text-anchor="middle" font-family="Verdana,Geneva,DejaVu Sans,sans-serif" font-size="10" letter-spacing="1.25">
<text x="{20 + (lw - 20) / 2:.1f}" y="17.5">{label}</text>
<text x="{lw + vw / 2:.1f}" y="17.5" font-weight="bold">{value}</text>
</g></svg>
'''
json.dump(counts, open(path, "w"), indent=0, sort_keys=True)
open(os.path.join(work, "downloads.svg"), "w").write(svg)
open(os.path.join(work, "README.md"), "w").write("Badges for the Nocturne README, updated by the Downloads badge workflow.\n")
git("add", "-A")
git("commit", "-q", "--allow-empty", "-m", f"downloads: {total}")
git("push", "-q", "-f", "origin", f"HEAD:refs/heads/{branch}")
print("downloads", total)
