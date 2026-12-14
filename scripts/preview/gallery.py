"""Package captured PNGs as a script-free, offline UI preview gallery."""
import html
from pathlib import Path
import re
import sys


source, destination = (Path(value) for value in sys.argv[1:3])
capture_result = sys.argv[3]
root = source.resolve(strict=True)
# Require a new destination so old evidence cannot enter the download.
destination.mkdir(parents=True, exist_ok=False)
originals = destination / 'originals'
originals.mkdir()
groups = {}
frame_count = 0
theme_token = re.compile(r'(?<![a-z0-9])(light|dark|day|night)(?![a-z0-9])', re.I)

for frame in sorted(source.rglob('*')):
    if frame.is_symlink() or not frame.is_file() or frame.suffix.lower() != '.png':
        continue
    if not frame.resolve().is_relative_to(root):
        continue
    data = frame.read_bytes()
    if not data.startswith(b'\x89PNG\r\n\x1a\n'):
        continue
    relative = frame.relative_to(source).as_posix()
    match = theme_token.search(relative)
    theme = 'Unspecified theme'
    key = relative
    if match:
        theme = 'Light' if match[0].lower() in ('light', 'day') else 'Dark'
        key = relative[:match.start()] + '{theme}' + relative[match.end():]
    # Generated filenames keep artifact names out of URLs and retain original bytes.
    frame_count += 1
    filename = f'originals/{frame_count:04d}.png'
    (destination / filename).write_bytes(data)
    groups.setdefault(key, []).append((theme, relative, filename))

if not groups:
    raise SystemExit('No PNG frames found; no UI preview gallery was produced.')

navigation = []
sections = []
for number, (name, frames) in enumerate(sorted(groups.items()), 1):
    label = html.escape(name)
    navigation.append(f'<li><a href="#frame-{number}">{label}</a></li>')
    figures = []
    for theme, relative, filename in sorted(frames):
        caption = html.escape(f'{theme}: {relative}')
        figures.append(
            f'<figure><figcaption>{caption}</figcaption>'
            f'<a href="{filename}" title="Open full-resolution PNG">'
            f'<img src="{filename}" alt="{caption}" loading="lazy"></a></figure>'
        )
    sections.append(
        f'<section id="frame-{number}"><h2>{label}</h2>'
        f'<a href="#top">Back to overview</a><div class="comparison">'
        + ''.join(figures) + '</div></section>'
    )

page = '''<!doctype html>
<html lang="en">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src 'self' file:; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'">
<title>Aureus UI preview</title>
<style>
:root { color-scheme: light dark; font-family: system-ui, sans-serif; }
body { margin: 1.5rem auto; padding: 0 1rem; max-width: 100rem; }
a { color: LinkText; }
li { margin-block: .4rem; }
section { border-top: 1px solid GrayText; margin-top: 2rem; padding-top: 1rem; }
h2, figcaption, li { overflow-wrap: anywhere; }
.comparison { display: flex; flex-wrap: wrap; gap: 1rem; align-items: flex-start; }
figure { margin: 1rem 0; flex: 0 1 24rem; min-width: 0; max-width: 100%; }
figcaption { margin-bottom: .5rem; }
img { display: block; width: 100%; height: auto; }
a:focus-visible { outline: 3px solid Highlight; outline-offset: 3px; }
</style>
<body id="top">
<h1>Aureus UI preview</h1>
<p>Extract the entire ZIP before opening this file. Select an image to open its
full-resolution original. Light and dark frames appear together when their names match.</p>
'''
page += f'<p>Capture result: <strong>{html.escape(capture_result)}</strong>. A failed capture may leave only partial evidence.</p>'
page += '<nav aria-label="Frame overview"><h2>Overview</h2><ul>'
page += ''.join(navigation) + '</ul></nav><main>' + ''.join(sections) + '</main></body></html>\n'
(destination / 'index.html').write_text(page, encoding='utf-8')
