# Releasing

1. Before each drop, run a poll with two questions:
   - what goes in "What's new";
   - is this a mandatory update?
2. Mandatory: write the new version into `packaging/min_version`. Builds below it get a centered popup with no Skip or Later (2.1.1+ only; older builds just see the usual banner). Not mandatory: leave the file empty.
3. Bump `BuildInfo.VERSION`, add the en + uk entry to `data/Changelog.kt`.
4. Banner `docs/promo/<ver>.html`: left side as before, right side new. Render it with `node render.js <abs html> <abs png>` and commit the `<ver>-1..3.jpg` screenshots.
5. `docs/promo/<ver>-posts.md`: "🇬🇧 Nocturne <ver>" + bullets, blank line, "🇺🇦 …". No link, under 1024 characters.
6. Dispatch `build.yml` with `inputs[release]=true`.
