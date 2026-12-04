#!/usr/bin/env python3
"""Download buttons for the README (docs/readme/dl/*.svg). Icon paths: Simple Icons (CC0), Windows drawn here.
Rerun: python3 tools/readme/buttons.py"""
import os

here = os.path.dirname(os.path.abspath(__file__))
out = os.path.join(here, '..', '..', 'docs', 'readme', 'dl')
os.makedirs(out, exist_ok=True)


def icon(name):
    if name == 'windows':
        return ''.join(f'<rect x="{x}" y="{y}" width="11.2" height="11.2" rx="1"/>' for x in (0, 12.8) for y in (0, 12.8))
    return f'<path d="{open(os.path.join(here, name + ".path")).read().strip()}"/>'


# key, icon, accent, title, file type
BUTTONS = [
    ('android', 'android', '#3DDC84', 'Android', '.apk'),
    ('iphone', 'apple', '#A98BFF', 'iPhone', '.ipa'),
    ('windows', 'windows', '#3B9BFF', 'Windows', '.exe'),
    ('macos', 'apple', '#E6E6EE', 'macOS', '.dmg'),
    ('deb', 'linuxmint', '#87CF3E', 'Mint · Ubuntu', '.deb'),
    ('rpm', 'fedora', '#51A2DA', 'Fedora', '.rpm'),
    ('targz', 'archlinux', '#1793D1', 'Arch · CachyOS', '.tar.gz'),
    ('telegram', 'telegram', '#2AABEE', 'Telegram', ''),
]
SUB = {'en': 'Download', 'uk': 'Скачати'}
SUB_TG = {'en': 'Join the channel', 'uk': 'Приєднуйся до каналу'}
FONT = "-apple-system,BlinkMacSystemFont,'Segoe UI',Helvetica,Arial,sans-serif"

for key, ic, accent, title, ext in BUTTONS:
    for lang, sub in SUB.items():
        sub = SUB_TG[lang] if key == 'telegram' else sub
        w, h = (250 if key in ('deb', 'rpm', 'targz', 'telegram') else 196), 72
        cw = len(ext) * 6.5 + 12
        svg = f'''<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}">
<defs>
<linearGradient id="bg" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#1E1638"/><stop offset="1" stop-color="#110C22"/></linearGradient>
<linearGradient id="rim" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="{accent}" stop-opacity=".75"/><stop offset=".6" stop-color="{accent}" stop-opacity=".12"/><stop offset="1" stop-color="#ffffff" stop-opacity=".08"/></linearGradient>
<radialGradient id="glow" cx="0.18" cy="0.5" r="0.6"><stop offset="0" stop-color="{accent}" stop-opacity=".22"/><stop offset="1" stop-color="{accent}" stop-opacity="0"/></radialGradient>
</defs>
<rect x="1" y="1" width="{w - 2}" height="{h - 2}" rx="17" fill="url(#bg)"/>
<rect x="1" y="1" width="{w - 2}" height="{h - 2}" rx="17" fill="url(#glow)"/>
<rect x="1" y="1" width="{w - 2}" height="{h - 2}" rx="17" fill="none" stroke="url(#rim)" stroke-width="1.5"/>
<rect x="14" y="14" width="44" height="44" rx="12" fill="{accent}" fill-opacity=".16"/>
<g transform="translate(24 24) scale(1)" fill="{accent}">{icon(ic)}</g>
<text x="72" y="30" font-family="{FONT}" font-size="11.5" fill="#B9AEDB">{sub}</text>
<text x="72" y="52" font-family="{FONT}" font-size="19" font-weight="700" fill="#FFFFFF">{title}</text>
{"" if not ext else f'''<rect x="{w - 12 - cw}" y="12" width="{cw}" height="18" rx="9" fill="{accent}" fill-opacity=".18"/>
<text x="{w - 12 - cw / 2}" y="25" text-anchor="middle" font-family="{FONT}" font-size="11" font-weight="700" fill="{accent}">{ext}</text>'''}

</svg>
'''
        open(os.path.join(out, f'{key}{"" if lang == "en" else "-uk"}.svg'), 'w').write(svg)
div = """<svg xmlns="http://www.w3.org/2000/svg" width="640" height="14" viewBox="0 0 640 14">
<defs><linearGradient id="l" x1="0" x2="1"><stop offset="0" stop-color="#8B6BFF" stop-opacity="0"/><stop offset=".5" stop-color="#B9A3FF" stop-opacity=".9"/><stop offset="1" stop-color="#FF7AD9" stop-opacity="0"/></linearGradient></defs>
<rect x="0" y="6.25" width="640" height="1.5" rx=".75" fill="url(#l)"/>
<circle cx="320" cy="7" r="4" fill="#0d1117" stroke="#B9A3FF" stroke-width="1.5"/><circle cx="320" cy="7" r="1.6" fill="#FF7AD9"/>
</svg>
"""
open(os.path.join(out, '..', 'divider.svg'), 'w').write(div)
print(out)
