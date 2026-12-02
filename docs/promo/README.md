# Update banners

One banner + one Telegram post for every published release.

- Same style every time: dark purple gradient, icon + UPDATE pill, big "Nocturne <version>", platforms line, 5 bullets, repo link. 1280×680, rendered at 2× (`node render.js <html> <png>`).
- The right side is new for each release and shows what that release is about (phones with screenshots, a PC tray scene, etc.), never a copy of the previous banner with only the text changed.
- Post text: 🇬🇧 list then 🇺🇦 list, short general wording from `Changelog.kt`, under 1024 characters so it fits a photo caption.
