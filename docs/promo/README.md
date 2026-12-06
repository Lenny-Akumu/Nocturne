# Update banners

One banner + one Telegram post for every published release.

- Same style every time: dark purple gradient, icon + UPDATE pill, big "Nocturne <version>", platforms line, 5 bullets, repo link. 1280×680, rendered at 2× (`node render.js <html> <png>`).
- The right side is new for each release and shows what that release is about (phones with screenshots, a PC tray scene, etc.), never a copy of the previous banner with only the text changed.
- Post text, under 1024 characters so it fits a photo caption:
  - `🇬🇧 Nocturne <version>` heading, then short bullets (as many as the release needs).
  - Blank line, then `🇺🇦 Nocturne <version>` with the same bullets in Ukrainian. The owner puts this half in an expandable quote.
  - No download link: the GitHub, Orion Store and Reddit links are buttons under the post.

# Before a release

- Before bumping the version, show the owner a poll with every candidate "What's new" line (multi-select, plus a field for their own lines). Only the ticked and added lines go into `Changelog.kt`, the banner and the posts.
- Changelog lines, banner bullets and posts stay minimal: a few words per line, no explanations.
